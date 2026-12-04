# Base de datos de MediShift

MediShift usa PostgreSQL. La [línea base](medishift_postgresql.sql) crea las tablas iniciales. El desarrollo local utiliza el esquema `public` y el despliegue en Supabase utiliza el esquema privado `medishift`.

| Dominio | Tablas representativas |
| --- | --- |
| Instituciones y cuentas | `institution`, `user_account`, `user_role`, `institution_settings` |
| Profesionales y consultorios | `professional`, `specialty` (etiquetas), `room`, `planning_unit` (áreas y subáreas) |
| Programación | `schedule`, `shift`, `attendance`, `coverage_requirement`, `propuesta_generador` |
| Atención | `paciente`, `paciente_profesional`, `cita` |

Las claves compuestas vinculan los recursos a su institución. La extensión `btree_gist` se usa en restricciones de exclusión que protegen contra solapamientos. `audit_event` registra las operaciones auditadas.

## Instalación en PostgreSQL local

Ejecuta los comandos desde la raíz del repositorio. Necesitas PostgreSQL 18, Python 3 y las utilidades `psql`, `createdb`, `dropdb`, `pg_dump` y `pg_restore`. Incluye el directorio `bin` de PostgreSQL en el `PATH` para ejecutar los comandos. La cuenta que aplica las migraciones debe poder administrar las tablas y crear bases temporales para los ensayos.

Copia [server/.env.example](../server/.env.example) como `server/.env` si aún no existe y configura usuario, contraseña y URL JDBC. Los comandos siguientes usan el destino local predeterminado. Ajusta los parámetros si configuraste otro destino.

Ejecuta la línea base una sola vez sobre una base nueva.

```powershell
createdb -h localhost -p 5432 -U postgres -T template0 -E UTF8 MediShift
if ($LASTEXITCODE -ne 0) { throw 'No se pudo crear la base MediShift.' }
$env:PGCLIENTENCODING = 'UTF8'
psql -X -h localhost -p 5432 -U postgres -d MediShift -v ON_ERROR_STOP=1 -f db/medishift_postgresql.sql
if ($LASTEXITCODE -ne 0) { throw 'No se pudo cargar la línea base.' }
```

## Migraciones

Aplica las [migraciones](migraciones/) en orden, desde V001 hasta V012. El registro `schema_migration` guarda la versión, el nombre del archivo y su SHA-256. Conserva los archivos ya aplicados y sus finales de línea LF.

| Versiones | Cambios |
| --- | --- |
| V001–V003 | Núcleo mensual, consultorios por área y especialidades por área. |
| V004–V005 | Configuración de cuentas e instituciones y autoprogramación médica. |
| V006–V007 | Fichas de pacientes, citas, historial mensual e índice para el acceso por DNI. |
| V008–V010 | Etiquetas, subáreas, propiedad institucional de etiquetas y estado de la guía de inicio. |
| V011–V012 | Disponibilidad, propuestas y cobertura por plan y por consultorio. |

Para una base recién inicializada, esta secuencia ejecuta los administradores locales en el orden requerido. Cada `aplicar` ensaya la migración en una copia antes de aplicarla al destino.

```powershell
$migraciones = @(
    'administrar_migracion_mensual'
    'administrar_consultorios_por_area'
    'administrar_especialidades_por_area'
    'administrar_configuracion'
    'administrar_autoprogramacion'
    'administrar_pacientes_citas'
    'administrar_portal_pacientes'
    'administrar_etiquetas'
    'administrar_etiquetas_institucionales'
    'administrar_tutorial_cuentas'
    'administrar_generador_horarios'
    'administrar_generacion_area'
)
foreach ($migracion in $migraciones) {
    python -B "scripts/$migracion.py" aplicar
    if ($LASTEXITCODE -ne 0) { throw "Falló $migracion." }
}
```

En una base existente, identifica las versiones registradas y aplica las pendientes en el mismo orden. Usa `estado` para comprobar una migración y `ensayar` para probarla en una copia. Los respaldos se guardan en `server/target/respaldos/`. [Guía de scripts](../scripts/README.md)

Los archivos `U001` a `U003` contemplan reversiones limitadas. Si las estructuras ya contienen datos en uso, prepara una migración correctiva que preserve esos datos y el registro de versiones.

## Supabase y datos de ejemplo

El [SQL de Supabase](supabase/) prepara el esquema privado, los roles y los privilegios JDBC. Usa los [scripts de Supabase](../scripts/README.md#supabase) para instalar, actualizar o verificar el esquema.

Para explorar la aplicación con turnos y citas ficticios, sigue la [guía de datos de demostración](README-demostracion.md).
