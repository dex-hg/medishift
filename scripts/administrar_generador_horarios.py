"""Ensaya y aplica V011 en PostgreSQL local conservando los datos existentes."""

import argparse
import json

from administrar_migracion_mensual import RAIZ, exigir
from administrar_pacientes_citas import AdministradorPacientesCitas
from administrar_tutorial_cuentas import AdministradorTutorialCuentas


class AdministradorGeneradorHorarios(AdministradorPacientesCitas):
    archivo_migracion = RAIZ / "db/migraciones/V011__generador_horarios.sql"
    version_migracion = "011"

    def estado(self, base):
        anterior = AdministradorTutorialCuentas().estado(base)
        exigir(anterior["estado"] == "aplicada", "V011 requiere V010 aplicada y verificada.")
        registro, disponibilidad, propuesta, claves = json.loads(self.consultar(base, """
            SELECT json_build_array(
                (SELECT row_to_json(m) FROM public.schema_migration m WHERE version='011'),
                to_regclass('public.disponibilidad_generador') IS NOT NULL,
                to_regclass('public.propuesta_generador') IS NOT NULL,
                (SELECT count(*) FROM pg_constraint
                 WHERE conname IN ('disponibilidad_generador_profesional', 'propuesta_generador_plan',
                                   'propuesta_generador_actor') AND contype='f' AND convalidated
                   AND conrelid IN (to_regclass('public.disponibilidad_generador'),
                                    to_regclass('public.propuesta_generador')))
            )
            """))
        exigir(disponibilidad == propuesta == bool(registro),
               "Las tablas y el registro de V011 no coinciden.")
        if registro:
            exigir(registro["name"] == self.archivo_migracion.name and registro["checksum_sha256"] == self.checksum,
                   "V011 figura aplicada con otro archivo o checksum.")
            exigir(claves == 3, "Faltan las claves que aíslan la disponibilidad y las propuestas por institución.")
        return {**anterior, "version": self.version_migracion, "archivo": self.archivo_migracion.name,
                "checksum_sha256": self.checksum, "estado": "aplicada" if registro else "pendiente"}


def principal():
    argumentos = argparse.ArgumentParser(description=__doc__)
    argumentos.add_argument("comando", choices=("estado", "ensayar", "aplicar"))
    opciones = argumentos.parse_args()
    try:
        administrador = AdministradorGeneradorHorarios()
        if opciones.comando == "estado":
            resultado = administrador.estado(administrador.base)
        else:
            resultado = administrador.ensayar(aplicar=opciones.comando == "aplicar")
        if resultado.get("resultado") == "sin cambios; V001 ya aplicada":
            resultado["resultado"] = "sin cambios; V011 ya aplicada"
        print(json.dumps({clave: valor for clave, valor in resultado.items() if clave != "huellas_originales"},
                         ensure_ascii=False, indent=2))
    except (OSError, ValueError) as error:
        argumentos.exit(1, f"{error}\n")


if __name__ == "__main__":
    principal()
