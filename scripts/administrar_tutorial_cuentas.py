"""Ensaya y aplica V010 en PostgreSQL local."""

import argparse
import json

from administrar_etiquetas_institucionales import AdministradorEtiquetasInstitucionales
from administrar_migracion_mensual import RAIZ, exigir, identificador
from administrar_pacientes_citas import AdministradorPacientesCitas


class AdministradorTutorialCuentas(AdministradorPacientesCitas):
    archivo_migracion = RAIZ / "db/migraciones/V010__tutorial_cuentas.sql"
    version_migracion = "010"

    def estado(self, base):
        anterior = AdministradorEtiquetasInstitucionales().estado(base)
        exigir(anterior["estado"] == "aplicada", "V010 requiere V009 aplicada y verificada.")
        registro, columna = json.loads(self.consultar(base, """
            SELECT json_build_array(
                (SELECT row_to_json(m) FROM public.schema_migration m WHERE version='010'),
                (SELECT data_type='boolean' AND is_nullable='NO' AND column_default='true'
                 FROM information_schema.columns WHERE table_schema='public'
                   AND table_name='user_account' AND column_name='tutorial_pendiente')
            )
            """))
        exigir(columna is (True if registro else None), "La columna y el registro de V010 no coinciden.")
        if registro:
            exigir(registro["checksum_sha256"] == self.checksum and registro["name"] == self.archivo_migracion.name,
                   "V010 figura aplicada con otro archivo o checksum.")
        return {**anterior, "version": self.version_migracion, "archivo": self.archivo_migracion.name,
                "checksum_sha256": self.checksum, "estado": "aplicada" if registro else "pendiente",
                "tablas": self.tablas(base)}

    @staticmethod
    def expresion_filas(tabla):
        expresion = "to_jsonb(fila) - 'tutorial_pendiente'" if tabla == "user_account" else "to_jsonb(fila)"
        return f"SELECT ({expresion})::text AS dato FROM public.{identificador(tabla)} fila"


def principal():
    argumentos = argparse.ArgumentParser(description=__doc__)
    argumentos.add_argument("comando", choices=("estado", "ensayar", "aplicar"))
    opciones = argumentos.parse_args()
    try:
        administrador = AdministradorTutorialCuentas()
        if opciones.comando == "estado":
            resultado = administrador.estado(administrador.base)
        else:
            resultado = administrador.ensayar(aplicar=opciones.comando == "aplicar")
        if resultado.get("resultado") == "sin cambios; V001 ya aplicada":
            resultado["resultado"] = "sin cambios; V010 ya aplicada"
        print(json.dumps({clave: valor for clave, valor in resultado.items() if clave != "huellas_originales"},
                         ensure_ascii=False, indent=2))
    except (OSError, ValueError) as error:
        argumentos.exit(1, f"{error}\n")


if __name__ == "__main__":
    principal()
