"""Instala o verifica el esquema privado de MediShift con psql y TLS verificado."""

import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess

from administrar_migracion_mensual import RAIZ, exigir, literal


BASE = RAIZ / "db/medishift_postgresql.sql"
MIGRACIONES = RAIZ / "db/migraciones"
SUPABASE = RAIZ / "db/supabase"
PERMISOS = SUPABASE / "privilegios.sql"
PERMISOS_GENERADOR = SUPABASE / "privilegios_generador.sql"
VERSIONES_ACTUALIZABLES = ("010", "011", "012", "supabase-002")
PATRON_MIGRACION = re.compile(r"V([0-9]{3})__[a-z0-9_]+\.sql")
PATRON_PROYECTO = re.compile(r"[a-z0-9]{20}")
PATRON_POOLER = re.compile(r"[a-z0-9-]+\.pooler\.supabase\.com")

REGISTRO = """
CREATE TABLE medishift.schema_migration (
    version varchar(32) PRIMARY KEY,
    name varchar(255) NOT NULL,
    checksum_sha256 varchar(64) NOT NULL CHECK (checksum_sha256 ~ '^[0-9a-f]{64}$'),
    applied_at timestamptz NOT NULL DEFAULT now()
);
"""


def leer_sql(ruta):
    # read_text conserva el mismo SQL y checksum con finales de línea LF o CRLF.
    return ruta.read_text(encoding="utf-8")


def leer_migraciones():
    cambios = []
    for ruta in sorted(MIGRACIONES.glob("V*.sql")):
        nombre = PATRON_MIGRACION.fullmatch(ruta.name)
        exigir(nombre is not None, f"Nombre de migración inválido: {ruta.name}.")
        version = nombre.group(1)
        exigir(int(version) == len(cambios) + 1, f"Secuencia de migraciones inválida en {ruta.name}.")
        cambios.append((version, ruta.name, leer_sql(ruta)))
    exigir(len(cambios) >= 12, "La instalación requiere las migraciones desde V001 hasta V012.")
    return cambios


def generar_sql(solo_verificar=False, para_editor=False, actualizar=False):
    base = leer_sql(BASE)
    # Ambos instaladores comparten la transacción y el esquema de extensiones.
    cuerpo_base, retiradas = re.subn(r"(?m)^(BEGIN;|COMMIT;|CREATE EXTENSION IF NOT EXISTS btree_gist;)$", "", base)
    exigir(retiradas == 3, "Cambió la estructura de la línea base. Revisa el instalador antes de continuar.")
    cambios = leer_migraciones()
    permisos = leer_sql(PERMISOS)
    permisos_generador = leer_sql(PERMISOS_GENERADOR)
    archivos = [("000", BASE.name, base), *cambios, ("supabase-001", PERMISOS.name, permisos),
                ("supabase-002", PERMISOS_GENERADOR.name, permisos_generador)]
    firmas = {
        version: f"({literal(version)}, {literal(nombre)}, {literal(hashlib.sha256(sql.encode('utf-8')).hexdigest())})"
        for version, nombre, sql in archivos
    }
    filas = ",\n".join(firmas.values())
    sentencia_verificacion = f"""
DO $instalacion$
BEGIN
    IF to_regnamespace('medishift') IS NULL THEN
        RAISE EXCEPTION 'MediShift todavía no está instalado en este proyecto';
    END IF;
END;
$instalacion$;

SET LOCAL ROLE medishift_propietario;

DO $registro$
BEGIN
    IF EXISTS (
        SELECT 1 FROM (VALUES {filas}) AS esperado(version, nombre, huella)
        FULL JOIN medishift.schema_migration aplicado USING (version)
        WHERE aplicado.name IS DISTINCT FROM esperado.nombre
            OR aplicado.checksum_sha256 IS DISTINCT FROM esperado.huella
    ) THEN
        RAISE EXCEPTION 'El registro de migraciones no coincide con esta versión de MediShift';
    END IF;
END;
$registro$;
"""
    entrada = [leer_sql(SUPABASE / "preparar.sql")]
    if actualizar:
        permitidas = ", ".join(literal(version) for version in VERSIONES_ACTUALIZABLES)
        actualizaciones = "\n".join(f"""
    IF NOT EXISTS (SELECT 1 FROM medishift.schema_migration WHERE version={literal(version)}) THEN
        {sql}
        INSERT INTO medishift.schema_migration (version, name, checksum_sha256) VALUES {firmas[version]};
    END IF;""" for version, _, sql in archivos if version in VERSIONES_ACTUALIZABLES)
        entrada.append(f"""
SET LOCAL ROLE medishift_propietario;
SET LOCAL search_path TO medishift, pg_temp;
DO $actualizar$
BEGIN
    IF EXISTS (
        SELECT 1 FROM (VALUES {filas}) AS esperado(version, nombre, huella)
        FULL JOIN medishift.schema_migration aplicado USING (version)
        WHERE (aplicado.name IS DISTINCT FROM esperado.nombre
            OR aplicado.checksum_sha256 IS DISTINCT FROM esperado.huella)
          AND NOT (coalesce(esperado.version, '') IN ({permitidas}) AND aplicado.version IS NULL)
    ) THEN
        RAISE EXCEPTION 'La actualización del generador requiere el registro íntegro de la instalación anterior';
    END IF;

    {actualizaciones}
END;
$actualizar$;
""")
    elif solo_verificar:
        entrada.insert(0, "SET TRANSACTION READ ONLY;")
    else:
        instalacion = [
            leer_sql(SUPABASE / "crear_esquema.sql"),
            cuerpo_base,
            *(sql for _, _, sql in cambios),
            REGISTRO,
            f"INSERT INTO medishift.schema_migration (version, name, checksum_sha256) VALUES\n{filas};",
            permisos,
            permisos_generador,
        ]
        if not para_editor:
            # Permite repetir la comprobación mediante psql sin volver a crear tablas.
            instalacion = [
                r"SELECT to_regnamespace('medishift') IS NULL AS instalacion_nueva \gset",
                r"\if :instalacion_nueva",
                *instalacion,
                r"\endif",
            ]
        entrada.extend(instalacion)
    entrada.extend((sentencia_verificacion, leer_sql(SUPABASE / "verificar.sql")))
    if para_editor:
        entrada.insert(0, "-- SQL generado por scripts/preparar_sql_editor_supabase.py.\nBEGIN;")
        entrada.append("COMMIT;\nSELECT 'Esquema y permisos de MediShift verificados' AS resultado;")
    return "\n".join(entrada) + "\n"


def localizar_psql():
    encontrado = shutil.which("psql")
    if encontrado is not None:
        return encontrado
    instalado = Path(os.environ.get("ProgramFiles", "C:/Program Files")) / "PostgreSQL/18/bin/psql.exe"
    exigir(instalado.is_file(), "Instala psql y añádelo a PATH.")
    return str(instalado)


def ejecutar(opciones):
    servidor = opciones.servidor.lower()
    exigir(PATRON_POOLER.fullmatch(servidor), "Copia solo el host del Session pooler de Supabase.")
    exigir(PATRON_PROYECTO.fullmatch(opciones.proyecto), "La referencia de proyecto de Supabase debe tener 20 caracteres.")
    certificado = opciones.ca.resolve(strict=True)
    exigir(certificado.is_file(), "Indica el archivo de certificado CA que descargaste de Supabase.")
    sql = generar_sql(solo_verificar=opciones.accion == "verificar", actualizar=opciones.accion == "actualizar")

    # Evita que libpq herede credenciales u opciones de otra base.
    entorno = {clave: valor for clave, valor in os.environ.items() if not clave.upper().startswith("PG")}
    entorno.update(PGSSLMODE="verify-full", PGSSLROOTCERT=str(certificado), PGGSSENCMODE="disable",
                   PGCONNECT_TIMEOUT="10", PGCLIENTENCODING="UTF8", PGAPPNAME="medishift_migraciones")
    comando = [localizar_psql(), "-X", "-W", "--quiet", "--host", servidor, "--port", "5432",
               "--username", f"postgres.{opciones.proyecto}", "--dbname", "postgres", "--set", "ON_ERROR_STOP=1",
               "--single-transaction", "--file", "-"]
    resultado = subprocess.run(comando, input=sql.encode("utf-8"), env=entorno, check=False)
    exigir(resultado.returncode == 0, "psql no pudo completar la operación. Revisa el mensaje anterior.")


def principal():
    argumentos = argparse.ArgumentParser(description=__doc__)
    argumentos.add_argument("accion", choices=("instalar", "actualizar", "verificar"))
    argumentos.add_argument("--servidor", required=True, help="Host del Session pooler, sin puerto ni URL")
    argumentos.add_argument("--proyecto", required=True, help="Referencia del proyecto de MediShift")
    argumentos.add_argument("--ca", type=Path, required=True, help="Certificado CA del proyecto")
    try:
        ejecutar(argumentos.parse_args())
    except (OSError, ValueError) as error:
        argumentos.exit(1, f"{error}\n")
    print("Esquema y permisos de MediShift verificados.")
    return 0


if __name__ == "__main__":
    raise SystemExit(principal())
