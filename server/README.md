# Backend de MediShift

API REST en Java 21 y Spring Boot 4.1. El código se organiza por dominio y por capas. Los controladores Spring MVC definen el contrato HTTP, los servicios validan reglas y coordinan transacciones, y los repositorios JDBC acceden a PostgreSQL.

## Configuración y arranque

Prepara el esquema y aplica las migraciones antes de iniciar la API. [Guía de base de datos](../db/README.md)

Desde `server`, copia [.env.example](.env.example) como `.env` si aún no existe. Spring lo lee como propiedades UTF-8. Escribe un valor sin comillas y duplica las barras invertidas literales. Las variables del entorno tienen prioridad.

| Variable | Uso |
| --- | --- |
| `MEDISHIFT_BD_URL` | URL JDBC de PostgreSQL. El valor local predeterminado es `jdbc:postgresql://localhost:5432/MediShift`. |
| `MEDISHIFT_BD_USUARIO` y `MEDISHIFT_BD_CLAVE` | Usuario y contraseña de la base. La contraseña es obligatoria. |
| `MEDISHIFT_ORIGENES_PERMITIDOS` | Orígenes del frontend separados por comas. La configuración local admite `localhost:5173` y `127.0.0.1:5173` por HTTP. |
| `MEDISHIFT_COOKIE_SEGURA` | Usa `false` para desarrollo por HTTP y `true` con HTTPS. |
| `MEDISHIFT_APISPERU_TOKEN` | Token opcional para consultar el DNI desde el backend. |
| `MEDISHIFT_GENERADOR_HABILITADO` | Activa el generador de horarios con `true`. Está desactivado por defecto. |

En Windows, ejecuta el Maven Wrapper desde `server`.

```powershell
.\mvnw.cmd spring-boot:run
```

En Linux y macOS, usa `sh ./mvnw spring-boot:run`. Spring comprueba la conexión al iniciar y tiene desactivada la inicialización SQL. `GET /api` devuelve un mensaje JSON en [localhost:8080/api](http://localhost:8080/api). El cliente se inicia en otro proceso. [Guía del cliente](../client/README.md)

Para Supabase, el [perfil de Spring](src/main/resources/application-supabase.properties) usa el Session pooler con TLS verificado, el rol limitado `medishift_app` y el esquema `medishift`.

## Rutas principales

| Recurso | Responsabilidad |
| --- | --- |
| `POST /api/registro` | Crea la institución y su cuenta administradora en una transacción. |
| `/api/sesion` | Inicia, consulta y cierra la sesión del personal mediante `POST`, `GET` y `DELETE`. |
| `/api/cuenta`, `/api/configuracion` | Gestiona el perfil, las preferencias y las reglas de la institución. |
| `/api/profesionales`, `/api/consultorios`, `/api/etiquetas` | Mantiene los catálogos y permite gestionar el acceso de los médicos. |
| `GET /api/planificador?periodo=AAAA-MM`, `/api/planes-mensuales` | Consulta el calendario y gestiona turnos, aprobación, reapertura e historial. |
| `/api/planificador/areas/{idArea}/generador`, `/api/planes-mensuales/{id}/generador` | Simula la cobertura por área o plan y aplica propuestas a borradores. |
| `/api/pacientes`, `/api/citas/calendario` | Gestiona las fichas y consulta la disponibilidad y las citas del mes. Las operaciones de reserva, reprogramación y estado viven en `/api/citas`. |
| `/api/portal-paciente` | Abre una sesión con DNI y fecha de nacimiento y permite consultar las citas asociadas. |

## Contratos y reglas

La API comprueba institución y permisos vigentes en PostgreSQL. Las sesiones HTTP usan cookies `HttpOnly` y `SameSite=Strict`. En escrituras se valida el origen y se acepta JSON con un límite de 32 KiB. Los límites de solicitudes responden con HTTP 429 y `Retry-After`.

Las ediciones que exigen revisión usan `If-Match` con el valor devuelto por la API. En operaciones como editar una cita o registrar una falta, la API responde 428 si falta la revisión y 409 si está desactualizada.

La programación comprueba etiquetas, cruces de profesional y consultorio, ausencias, bloqueos y límites de carga. La autoprogramación habilitada permite que cada médico edite sus propios turnos futuros en borrador. El generador usa OR-Tools CP-SAT y vuelve a validar la propuesta dentro de la transacción que la aplica. Las citas dependen de turnos aprobados y PostgreSQL aplica restricciones de exclusión para evitar reservas simultáneas.

La consulta de DNI completa nombres y apellidos mediante ApisPerú. La ficha admite ingreso manual. Los feriados se consultan por país y año y se respaldan en una caché local para el cálculo de horas.

## Pruebas

Ejecuta `.\mvnw.cmd verify` desde `server` en Windows o `sh ./mvnw verify` en Linux y macOS. [Pruebas de integración y ejecución por suite](src/test/README.md)
