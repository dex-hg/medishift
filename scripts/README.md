# Scripts de MediShift

Ejecuta los comandos desde la raíz del repositorio con Python 3. Los scripts de base local usan las utilidades de PostgreSQL y leen `server/.env`. Las variables `MEDISHIFT_BD_URL`, `MEDISHIFT_BD_USUARIO` y `MEDISHIFT_BD_CLAVE` del entorno tienen prioridad.

## Migraciones locales

Cada administrador admite `estado`, `ensayar` y `aplicar`. `estado` comprueba la versión y la estructura, `ensayar` prueba el cambio sobre un respaldo restaurado y `aplicar` realiza el ensayo antes de actualizar la base. Consulta el orden de los administradores en la [guía de base de datos](../db/README.md#migraciones).

```sh
python -B scripts/administrar_migracion_mensual.py estado
python -B scripts/administrar_migracion_mensual.py ensayar
python -B scripts/administrar_migracion_mensual.py aplicar
```

## Demostración y verificación

| Comando | Uso |
| --- | --- |
| `python -B scripts/cargar_demostracion_clinica.py` | Carga dos clínicas ficticias con turnos y citas en PostgreSQL local. Imprime la ubicación del archivo privado de accesos. [Guía de demostración](../db/README-demostracion.md) |
| `python -B scripts/crear_cuenta_demostracion.py` | Crea una cuenta y datos básicos de horarios mediante la API local. Inicia el backend primero. |
| `python -B scripts/verificar_caso_mensual.py` | Valida la [cobertura y los totales del caso mensual sintético](../db/casos/caso-referencia-mensual.json) desde el JSON. |
| `python -B -m unittest discover -s scripts` | Ejecuta las pruebas Python de migraciones, preparación de SQL y validación del caso mensual. |

## Supabase

`python -B scripts/administrar_supabase.py --help` muestra las opciones de `instalar`, `actualizar` y `verificar`. Indica el host del Session pooler con `--servidor`, la referencia del proyecto con `--proyecto` y el certificado con `--ca`. El comando solicita la contraseña de PostgreSQL.

`python -B scripts/preparar_sql_editor_supabase.py` genera el SQL para el panel y muestra la ubicación de los archivos. Conserva en privado los accesos que genera.
