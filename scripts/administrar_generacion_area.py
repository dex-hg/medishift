"""Ensaya y aplica V012 en PostgreSQL local conservando las filas anteriores."""

import argparse
import json

from administrar_generador_horarios import AdministradorGeneradorHorarios
from administrar_migracion_mensual import RAIZ, exigir, identificador
from administrar_pacientes_citas import AdministradorPacientesCitas


class AdministradorGeneracionArea(AdministradorPacientesCitas):
    archivo_migracion = RAIZ / "db/migraciones/V012__generacion_por_area.sql"
    version_migracion = "012"

    def estado(self, base):
        anterior = AdministradorGeneradorHorarios().estado(base)
        exigir(anterior["estado"] == "aplicada", "V012 requiere V011 aplicada y verificada.")
        registro, columnas, restricciones = json.loads(self.consultar(base, """
            SELECT json_build_array(
                (SELECT row_to_json(m) FROM public.schema_migration m WHERE version='012'),
                (SELECT count(*) FROM information_schema.columns WHERE table_schema='public' AND
                    ((table_name='coverage_requirement' AND column_name='id_room')
                     OR (table_name='propuesta_generador' AND column_name IN ('id_area','periodo','patron','aplicada_en')))),
                (SELECT count(*) FROM pg_constraint WHERE convalidated AND
                    ((conrelid='public.coverage_requirement'::regclass AND conname='coverage_requirement_consultorio_no_overlap')
                     OR (conrelid='public.propuesta_generador'::regclass AND conname='propuesta_generador_alcance')))
            )
            """))
        exigir((columnas, restricciones) == ((5, 2) if registro else (0, 0)),
               "La estructura y el registro de V012 no coinciden.")
        if registro:
            exigir(registro["name"] == self.archivo_migracion.name and registro["checksum_sha256"] == self.checksum,
                   "V012 figura aplicada con otro archivo o checksum.")
        return {**anterior, "version": self.version_migracion, "archivo": self.archivo_migracion.name,
                "checksum_sha256": self.checksum, "estado": "aplicada" if registro else "pendiente"}

    @staticmethod
    def expresion_filas(tabla):
        omitidas = {
            "coverage_requirement": "'id_room'",
            "propuesta_generador": "ARRAY['id_area','periodo','patron','aplicada_en']",
        }
        expresion = "to_jsonb(fila)"
        if tabla in omitidas:
            expresion += f" - {omitidas[tabla]}"
        return f"SELECT ({expresion})::text AS dato FROM public.{identificador(tabla)} fila"


def principal():
    argumentos = argparse.ArgumentParser(description=__doc__)
    argumentos.add_argument("comando", choices=("estado", "ensayar", "aplicar"))
    opciones = argumentos.parse_args()
    try:
        administrador = AdministradorGeneracionArea()
        if opciones.comando == "estado":
            resultado = administrador.estado(administrador.base)
        else:
            resultado = administrador.ensayar(aplicar=opciones.comando == "aplicar")
        if resultado.get("resultado") == "sin cambios; V001 ya aplicada":
            resultado["resultado"] = "sin cambios; V012 ya aplicada"
        print(json.dumps({clave: valor for clave, valor in resultado.items() if clave != "huellas_originales"},
                         ensure_ascii=False, indent=2))
    except (OSError, ValueError) as error:
        argumentos.exit(1, f"{error}\n")


if __name__ == "__main__":
    principal()
