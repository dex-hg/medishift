# Backend de MediShift

Spring Boot 4.1.2, Java 21 y PostgreSQL. El backend expone registro, sesión, catálogos, programación semanal y mensual, pacientes y citas. El servidor HTTP escucha en el puerto 8080 de forma predeterminada.

## Arquitectura

El servidor utiliza arquitectura por capas, organizada por módulos funcionales: controladores Spring MVC para HTTP y JSON, servicios y reglas para operaciones de negocio, y repositorios DAO JDBC para PostgreSQL. La interfaz visual se construye en el cliente React.

`ReglasProgramacion` delega las lecturas de ausencias y bloqueos en `RepositorioRestriccionesProgramacion`. Las decisiones de aceptación y los mensajes permanecen en las reglas. `ArquitecturaCapasTests` verifica las dependencias entre capas como parte de `verify`.

El paquete `programacion.mensual` incorpora valores de dominio para meses completos e intervalos con fecha final explícita, incluidos nocturnos y cálculo por día calendario institucional. Esta base aún no está integrada con la API ni la persistencia semanal.

## Configuración local

Ejecuta los comandos desde `server`. Configura ese mismo directorio de trabajo si utilizas un IDE. Completa la contraseña de PostgreSQL en tu `.env`. Si todavía no existe, crea una copia de la plantilla:

```powershell
Copy-Item -LiteralPath .\.env.example -Destination .\.env
```

Conserva los valores de un `.env` existente. El archivo está excluido de Git y no se debe compartir.

| Variable                    | Configuración local                                           |
| --------------------------- | -------------------------------------------------------------- |
| `MEDISHIFT_BD_URL`        | `jdbc:postgresql://localhost:5432/MediShift`                 |
| `MEDISHIFT_BD_USUARIO`    | `postgres`                                                   |
| `MEDISHIFT_BD_CLAVE`      | Contraseña de PostgreSQL, obligatoria                         |
| `MEDISHIFT_COOKIE_SEGURA` | `false` en localhost HTTP y `true` al servir mediante HTTPS |
| `MEDISHIFT_ORIGENES_PERMITIDOS` | Orígenes del navegador separados por comas. Por defecto admite el Vite local en `localhost:5173` y `127.0.0.1:5173` |

La URL debe coincidir con el nombre exacto de la base, incluidas las mayúsculas. El esquema se toma de la configuración del usuario de PostgreSQL; si necesitas especificarlo, añade `?currentSchema=NOMBRE_ESQUEMA` a la URL.

Spring Boot carga `.env` con `spring.config.import` en formato de propiedades y codificación UTF-8. Escribe `CLAVE=valor` sin comillas ni `export`. Una barra invertida literal se escribe como `\\`; las comillas pasarían a formar parte del valor. Las variables del entorno de ejecución tienen prioridad sobre el archivo.

## Ejecutar

Se requiere un JDK compatible con Java 21 y PostgreSQL activo. El Maven Wrapper descarga su distribución y dependencias en el primer uso. El frontend y el backend son dos procesos separados: `pnpm dev` solo inicia Vite.

Abre dos terminales desde la raíz `medishift`. En la primera, inicia el backend:

```powershell
Set-Location .\server
.\mvnw.cmd spring-boot:run
```

Espera a que aparezcan la conexión PostgreSQL verificada y el mensaje de Tomcat iniciado en el puerto 8080. Mantén esta terminal abierta. Si ya estás dentro de `server`, ejecuta solo el comando del wrapper. En Linux o macOS utiliza `sh ./mvnw spring-boot:run`.

En la segunda terminal, inicia el frontend:

```powershell
Set-Location .\client
pnpm dev
```

Si ya estás dentro de `client`, ejecuta solo `pnpm dev`. Abre `http://127.0.0.1:5173/registro` o `/iniciar-sesion`. Vite redirige `/api/registro` y `/api/sesion` al backend en `localhost:8080`. Mantén ambas terminales abiertas mientras utilizas la aplicación.

`GET /api` y `GET /api/` devuelven HTTP 200 y un mensaje JSON que identifica la API de MediShift.

La conexión correcta muestra `Conexión con PostgreSQL verificada correctamente.`. La falta de contraseña, una clave vacía o una conexión inválida impiden arrancar. La comprobación inicial es de solo lectura. `spring.sql.init.mode=never` mantiene desactivada la ejecución automática de scripts y no se incluyen cambios de esquema.

Si Vite muestra `ECONNREFUSED` al solicitar `/api/registro` o `/api/sesion`, comprueba la terminal del backend: ese mensaje indica que no pudo conectarse al servicio de `localhost:8080`. Inicia el backend o resuelve el error que impidió su arranque, y vuelve a intentar la solicitud. Si falla la conexión con PostgreSQL, revisa el servicio y la configuración local antes de reiniciar. No basta con tener Vite activo en el puerto 5173.

## Seguridad de la API

Las escrituras con cuerpo aceptan JSON de hasta 32 KiB sin compresión. La API rechaza JSON con claves duplicadas, contenido adicional o anidación excesiva. En registro e inicio de sesión también rechaza campos desconocidos. Los parámetros de consulta son escalares y la cadena de consulta admite hasta 2048 caracteres. Las solicitudes rechazadas por tamaño o tipo devuelven 413 o 415. [OWASP REST Security Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/REST_Security_Cheat_Sheet.html).

En operaciones de escritura, Spring comprueba `Origin` o `Referer` antes de procesar el cuerpo. Una solicitud con cookie sin esos encabezados requiere la indicación del navegador `Sec-Fetch-Site: same-origin`. Las respuestas incluyen `Cache-Control: no-store` y cabeceras de protección del contenido. El perfil `supabase` habilita la cookie `Secure` y HSTS. En Render, configura `MEDISHIFT_ORIGENES_PERMITIDOS` con el origen HTTPS de Vercel, sin ruta. El frontend usa `/api` a través de un proxy bajo su propio origen para que el navegador envíe la cookie. [OWASP CSRF Prevention Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.html).

| Operación | Límite por identidad | Límite por dirección | Límite de la instancia | Ventana |
| --- | --- | --- | --- | --- |
| Inicio de sesión del personal | 8 fallos por institución y correo | 60 solicitudes | 400 solicitudes | 10 minutos |
| Inicio de sesión del paciente | 8 fallos por DNI | 60 solicitudes | 400 solicitudes | 10 minutos |
| Registro de institución | | 20 solicitudes | 80 solicitudes | 10 minutos |
| Consulta de DNI al proveedor | 15 solicitudes por cuenta | | 120 solicitudes | 1 minuto |

La API responde 429 con `Retry-After` en segundos cuando se agota un cupo. Cada autenticación reserva sus cupos antes de consultar PostgreSQL. Una verificación exitosa o un fallo de base devuelve el cupo de identidad reservado. Los contadores son temporales, se guardan en memoria de cada instancia y se reinician con el proceso. Las identidades y las direcciones se guardan como huellas con sal. [OWASP Authentication Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html).

Por defecto, el cupo de dirección usa el interlocutor TCP que ve Tomcat. Si todas las solicitudes llegan desde el mismo proxy, comparten ese cupo. Para usar la dirección del visitante durante el despliegue, verifica primero la cadena de proxies y configura la confianza en el intermediario que controla los encabezados reenviados. [Configuración de RemoteIpValve](https://tomcat.apache.org/tomcat-11.0-doc/config/valve.html#Remote_IP_Valve).

## Registro

`POST /api/registro` acepta `Content-Type: application/json` con los datos siguientes. La confirmación de contraseña se comprueba en el cliente y no se envía.

```json
{
  "codigoInstitucion": "Clinica-Lima",
  "nombreInstitucion": "Clínica Lima",
  "zonaHoraria": "America/Lima",
  "correo": "cuenta@institucion.pe",
  "contrasena": "una-contraseña-de-ejemplo"
}
```

Los cinco campos deben ser texto. El código y el nombre se recortan con las mismas reglas de espacios Unicode de JavaScript. El código conserva mayúsculas y minúsculas, según la restricción única de PostgreSQL. El correo se recorta y se convierte a minúsculas; su unicidad se aplica dentro de cada institución. Se admite el mismo patrón de correo del cliente, incluidos dominios locales como `persona@localhost`.

Los límites son 32 caracteres para el código, 140 para el nombre, 64 para la zona horaria y 254 para el correo. Se cuentan puntos de código Unicode, como PostgreSQL, y se rechazan NUL y secuencias UTF-16 mal formadas. La zona debe coincidir exactamente con una de las seis opciones del cliente: `America/Lima`, `America/Bogota`, `America/Santiago`, `America/La_Paz`, `America/Mexico_City` y `America/Argentina/Buenos_Aires`.

Las contraseñas de registro requieren entre 12 y 1024 puntos de código Unicode y al menos un carácter distinto de un espacio. Se conservan los caracteres tal como se escriben. Se guarda un hash PBKDF2 con HMAC SHA-256, salt aleatorio de 16 bytes y 600 000 iteraciones. El prefijo `{pbkdf2@medishift-v1}` identifica esos parámetros para su futura verificación. El cálculo se realiza antes de abrir la transacción.

La operación inserta una institución y una cuenta activas, con UUID generados en la aplicación. PostgreSQL asigna `created_at_user_account` mediante su valor predeterminado. El registro asigna el rol `administrador` a la cuenta que acaba de crear esa nueva institución, reutilizando el rol global si existe, y registra el evento `register_admin`. Institución, cuenta, vínculo y auditoría se guardan en una sola transacción; cualquier fallo revierte el conjunto. El cliente no elige el rol ni una institución existente. Un código duplicado sigue devolviendo 409 y no concede privilegios.

El éxito responde con HTTP 201:

```json
{
  "idInstitucion": "00000000-0000-4000-8000-000000000001",
  "idCuenta": "00000000-0000-4000-8000-000000000002",
  "codigoInstitucion": "Clinica-Lima",
  "nombreInstitucion": "Clínica Lima",
  "correo": "cuenta@institucion.pe"
}
```

Los errores tienen la forma `{"mensaje":"Descripción","errores":{"campo":"Descripción"}}`. Los errores sin un campo específico usan `errores: {}`.

| Estado | Situación                            |
| ------ | ------------------------------------- |
| 400    | Campos inválidos o JSON incorrecto   |
| 409    | Código de institución ya existente  |
| 429    | Cupo de solicitudes agotado         |
| 503    | No se puede acceder a PostgreSQL      |
| 500    | Fallo interno con respuesta genérica |

Las respuestas no incluyen contraseñas, hashes, SQL ni mensajes internos. Solo se incorpora `spring-security-crypto` para el hash, sin activar la seguridad web completa.

## Inicio y cierre de sesión

`POST /api/sesion` recibe los campos de texto `codigoInstitucion`, `correo` y `contrasena`. El código conserva sus mayúsculas y minúsculas y el correo se compara sin distinguirlas dentro de la institución. La contraseña se verifica exactamente y conserva el límite de 1024 puntos de código para cuentas existentes.

```json
{"codigoInstitucion":"Clinica-Lima","correo":"cuenta@institucion.pe","contrasena":"una-contraseña-de-ejemplo"}
```

Si la cuenta y la institución están activas y el hash PBKDF2 coincide, responde HTTP 200 con `idCuenta`, `idInstitucion`, `codigoInstitucion`, `nombreInstitucion` y `correo`, sin contraseña ni hash. Un código incorrecto, un correo ajeno a esa institución, una contraseña errónea o una cuenta inactiva producen el mismo error HTTP 401. La validación de campos y JSON produce 400; la falta de conexión con PostgreSQL, 503.

El inicio reemplaza cualquier sesión anterior y rota su identificador. La sesión HTTP contiene únicamente los UUID de cuenta e institución. `POST /api/sesion` y `GET /api/sesion` incluyen `esAdministrador`, `esDoctor` e `idProfesional`, obtenidos de PostgreSQL sin guardar los roles en la sesión HTTP. `GET /api/sesion` devuelve los datos de la cuenta y ese indicador con HTTP 200 si la sesión aún existe y ambos estados siguen activos; ante una cuenta o institución revocada, invalida la sesión y devuelve 401. `DELETE /api/sesion` cierra la sesión y devuelve 204, incluso si ya estaba cerrada. Los tres métodos incluyen `Cache-Control: no-store` en sus respuestas.

La sesión del personal caduca tras 30 minutos de inactividad o 8 horas desde el inicio. El identificador viaja solo por cookie `HttpOnly` y `SameSite=Strict`. `MEDISHIFT_COOKIE_SEGURA=false` permite probar por HTTP en `localhost`. Los endpoints de profesionales, consultorios y especialidades comprueban la sesión y el estado activo de la cuenta e institución. La institución se toma de la sesión y limita cada operación de gestión.

Las sesiones se conservan en la memoria del servidor y se pierden al reiniciarlo. Profesionales, consultorios y horarios usan PostgreSQL. El encargado asigna los turnos directamente, sin registrar disponibilidades previamente. Los horarios semanales se crean como borrador y se aprueban por semana, con validación completa y reemplazo transaccional de versiones. Los límites iniciales por profesional son 6 horas diarias y 36 semanales. Un administrador puede modificarlos en el menú de usuario, Configuraciones. Se aplican al calendario mensual y semanal.

### Perfil y configuraciones

Aplica V004 sobre una base existente mediante `python scripts/administrar_configuracion.py aplicar`, desde la raíz. El procedimiento respalda, restaura y ensaya antes de aplicar la migración, verifica las huellas de las tablas originales y conserva el respaldo en `server/target/respaldos`.

`GET /api/cuenta` devuelve nombre visible, correo de acceso, fecha de creación, rol y preferencias. `PUT /api/cuenta/perfil` modifica el nombre; `PUT /api/cuenta/preferencias` guarda barra compacta y horas inicial/final para nuevos turnos. El correo de acceso se consulta sin modificarlo. `PUT /api/cuenta/contrasena` exige la contraseña actual y una nueva de 12 a 128 caracteres, guarda el hash y rota el identificador de la sesión actual. La auditoría registra únicamente que la contraseña se actualizó.

`GET /api/configuracion` entrega nombre institucional, zona horaria y límites en minutos. `PUT /api/configuracion` exige el rol Administrador vigente. Admite un máximo diario entre 1 y 1440 minutos, un máximo semanal entre uno y siete máximos diarios y un abono por feriado de 0 a 1440 minutos. La reducción revisa los turnos vigentes de las semanas con turnos futuros, incluyendo horas ya programadas en la semana actual. La zona horaria no puede cambiarse cuando existe programación.

Todas las escrituras requieren `If-Match` con la revisión recibida. Una revisión antigua produce 409; la ausencia de cabecera, 428. Cuenta, institución y permisos proceden de la sesión. Las respuestas incluyen `Cache-Control: no-store`.

## Pruebas

```powershell
.\mvnw.cmd verify
```

Las pruebas habituales no acceden a la base. Cubren validación, normalización, hash, contrato HTTP, errores y orden de las operaciones transaccionales. Las pruebas reales se activan expresamente con credenciales válidas y el esquema existente:

```powershell
.\mvnw.cmd "-Dmedishift.prueba-conexion=true" "-Dmedishift.prueba-registro=true" "-Dmedishift.prueba-sesion=true" "-Dmedishift.prueba-catalogos=true" "-Dmedishift.prueba-horarios=true" verify
```

`RegistroPostgresqlTests` comprueba persistencia y hash, duplicados, correo por institución y reversión cuando falla la segunda inserción. `SesionPostgresqlTests` verifica la misma cuenta real, la separación entre instituciones y la revocación por estado. Las pruebas de registro y sesión confirman y revierten transacciones en esquemas privados aleatorios. Los eliminan al terminar, incluida su auditoría inmutable, sin cambiar tablas ni registros de `public`. Los demás ensayos conservan sus fixtures identificadas. Sin las opciones indicadas, las pruebas reales quedan omitidas.

Las pruebas de programación crean recursos temporales identificados por UUID. Comprueban creación, edición y aprobación sin disponibilidades; cruces de médico y consultorio, especialidades, ausencias y bloqueos existentes, carga diaria y semanal, cobertura, concurrencia e historial. La edición de catálogos revierte la transacción cuando deja inválido un turno futuro. El módulo y la API `/api/disponibilidades` se retiraron; la tabla histórica `availability` se conserva sin utilizarse para validar turnos. No se ejecutó una migración ni se eliminaron registros existentes.

## Transición al núcleo mensual

La sección `/horarios` abre el calendario mensual. El Administrador puede crear unidades y borradores mensuales y consultar versiones con auditoría. `/planes-mensuales` redirige al calendario. El rol se comprueba contra PostgreSQL en cada operación. El registro de una institución nueva crea su administrador inicial. Para recuperar instituciones anteriores sin administrador está disponible la herramienta local de inicialización.

Para incluir las pruebas mensuales, añadir `-Dmedishift.prueba-migracion-mensual=true` y `-Dmedishift.prueba-planes-mensuales=true` a la verificación completa. La cuenta de prueba debe poder crear esquemas y `btree_gist` debe existir. Las pruebas de API confirman y revierten transacciones reales dentro de esquemas privados que se eliminan al terminar.

V001 se administra mediante `scripts/administrar_migracion_mensual.py`; Spring no ejecuta migraciones al arrancar. El planificador por áreas utiliza V002 y V003. V004 incorpora las políticas configurables y V006 completa la aprobación y reapertura mensual con conservación de citas. Las actividades adicionales del planificador quedan fuera de este incremento.

## Etiquetas institucionales y subáreas

`GET /api/etiquetas` lista las etiquetas de la clínica de la sesión, con su estado y revisión. `POST /api/etiquetas` recibe `nombre`. `PUT /api/etiquetas/{id}` recibe `nombre` y `activa` con `If-Match`. El administrador puede renombrar, archivar y reactivar las etiquetas de su clínica.

Los formularios de Profesionales y Consultorios aceptan `idsEtiquetas`, un arreglo de UUID sin duplicados. Las ediciones con este campo requieren `If-Match`. En un profesional el arreglo vacío permite completar sus competencias más adelante. En un consultorio significa uso general. Las solicitudes anteriores con el campo `especialidad` siguen disponibles.

`GET /api/consultorios` incluye el área de cada consultorio, su área principal si está en una subárea y las etiquetas del área asignada. El cliente usa estos datos en las vistas de lista y árbol.

`POST /api/planificador/areas` recibe `codigo`, `nombre`, `idsEtiquetas` e `idAreaPadre` opcional. `PUT /api/planificador/areas/{id}` recibe `nombre`, `idsEtiquetas`, `idAreaPadre` y `estado` con `If-Match`. Cada subárea tiene consultorios y plan propios. El servidor valida que el padre sea un área raíz de la institución. `POST /api/planificador/consultorios` acepta `idsEtiquetas` para restringir las opciones de su unidad.

La programación mensual y semanal comprueba que la etiqueta del turno sea válida para el profesional, el área vinculada y el consultorio. `idEtiqueta` es un alias de `idEspecialidad` para las solicitudes de turnos. Las ediciones que dejarían incompatibles turnos vigentes se revierten con 409. Los cambios y movimientos se serializan por institución y conservan la protección de citas. Las versiones archivadas y los reportes usan la etiqueta guardada en el turno.

Aplica V009 antes de iniciar el backend actualizado. `ApiEtiquetasSubareasPostgresqlTests` cubre la jerarquía, las restricciones, el movimiento, las citas y la concurrencia. Se ejecuta con `-Dmedishift.prueba-atencion=true` en esquemas privados. [Migraciones de MediShift](../db/migraciones/README.md)

## Datos para reportes mensuales

Los recursos de profesionales incluyen `colegiatura`, tomada de `license_number_professional` como texto y limitada a la institución de la sesión. `/api/planificador` conserva los controles administrativos, el aislamiento institucional y `Cache-Control: no-store`. Las pruebas PostgreSQL verifican ese campo en la respuesta real.

El cliente genera PDF y XLSX de los datos consultados, incluyendo estados por turno. No se reciben rutas del equipo del usuario ni se escriben reportes en el servidor. La elección de destino se realiza mediante el navegador; esta función no cambia el esquema ni implementa aprobación mensual.

## Asistencia y faltas mensuales

`GET /api/planificador?periodo=AAAA-MM` incluye `asistencia` (`Asistencia` o `Falta`) y `revisionAsistencia` por turno. `PUT /api/planificador/turnos/{id}/asistencia` recibe exclusivamente `{"falta":true}` o `{"falta":false}` y exige `If-Match` con la revisión de asistencia entre comillas. Devuelve el identificador del turno, el estado y la nueva revisión con su `ETag`. Una revisión obsoleta devuelve 409; omitirla devuelve 428. La institución y el actor se toman de la sesión, y se vuelve a comprobar Administrador antes de escribir. No se aceptan turnos ajenos, cancelados o sustituidos.

Se reutiliza `attendance`, sin migraciones. La falta es una excepción a la asistencia por defecto y puede registrarse también en fechas futuras. Al corregirla se retira la excepción si no tiene entradas ni salidas reales; si existen, se conservan y el estado pasa a `present`. La escritura y la auditoría son transaccionales y utilizan el bloqueo institucional del planificador. Los límites y cruces de programación siguen considerando las reservas; la falta descuenta horas computables y conserva el turno. Los turnos con una falta registrada mantienen su protección frente a cambios de programación.

`ApiFaltasPostgresqlTests` añade diez pruebas reales de persistencia, corrección, fechas, validación, autorización, aislamiento, concurrencia y reversión por fallo de auditoría. Se activa con `-Dmedishift.prueba-planes-mensuales=true`; utiliza esquemas privados que se eliminan al terminar. La verificación completa del incremento pasó con 433 pruebas del backend y 162 del cliente, además del flujo de navegador, PDF y Excel sobre datos ficticios aislados.

## Feriados nacionales y copia local

El planificador incluye `feriados` con país, estado, fuente, fecha de consulta, minutos por feriado y fechas civiles del mes. Las seis zonas registrables se asocian explícitamente a `PE`, `CO`, `CL`, `BO`, `MX` y `AR`; una zona desconocida queda pendiente y no hereda el calendario peruano. El abono institucional inicia en 360 minutos y puede modificarse desde Configuraciones. `ServicioFeriados` consulta la política de la institución y el cliente utiliza el valor recibido. Cambiar el abono recalcula los totales y las próximas exportaciones de cualquier mes; no modifica archivos descargados.

`POST /api/planificador/feriados/sincronizar` recibe `periodo` y el booleano opcional `forzar`. Exige sesión y Administrador; país e institución se obtienen del servidor. La descarga ocurre fuera de las transacciones de horarios. La API de Nager.Holidays Community v4 se consulta por país y año, con timeout y validación de respuesta. Se importan únicamente feriados nacionales del tipo `Public`; las fechas repetidas se combinan para evitar abonos duplicados. Para Perú se excluye `Easter Sunday`, que el proveedor incluye pero no corresponde a los feriados nacionales de Semana Santa según la [fuente oficial consultada](https://elperuano.pe/noticia/291141-semana-santa-2026-en-peru-cuando-sera-el-proximo-fin-de-semana-largo).

Las copias se guardan de forma atómica en `server/.medishift-cache/feriados/` al arrancar desde `server`, excluidas de Git y separadas por país/año. Puede cambiarse el directorio mediante `medishift.feriados.directorio`. No se modifican tablas ni se necesitan migraciones. Una copia inválida queda pendiente; un fallo externo conserva la anterior. La actualización automática utiliza una vigencia de 24 horas.

La [versión Community v4](https://nagerholidays.com/api) ofrece los campos básicos y consulta el año actual y hasta cinco futuros; los años guardados previamente siguen disponibles localmente. La [v3 se retira el 31 de enero de 2027](https://github.com/nager/Nager.Date#release-and-support-lifecycle), por lo que este incremento utiliza v4. Los [términos del proveedor](https://nagerholidays.com/legal/termsofservice) permiten uso privado o sin fines de lucro y requieren patrocinio para uso comercial. No se contrató un servicio ni se creó una cuenta del proveedor.

Las pruebas reales del proveedor se activan con `-Dmedishift.prueba-feriados=true` y solo transmiten país y año. Las pruebas PostgreSQL de sincronización y del SQL demostrativo se incluyen con `-Dmedishift.prueba-planes-mensuales=true`; usan esquemas y directorios privados. El SQL portable está en `db/datos_demostracion.sql`, con instrucciones y credenciales ficticias en `db/README-demostracion.md`.

## Pacientes y citas

La agenda presenta un calendario mensual, los turnos aprobados del día y sus intervalos libres u ocupados. El panel lateral conserva paciente y horas mientras se navega por el calendario. Si el DNI no está registrado, permite crear la ficha dentro de la agenda y continuar con la cita. La duración permanece libre; los botones de 15, 30, 45 y 60 minutos son accesos rápidos.

La consulta de identidad se realiza en el backend mediante el [contrato oficial de ApisPerú](https://dniruc.apisperu.com/doc/swagger). Configura `MEDISHIFT_APISPERU_TOKEN` en `server/.env` y reinicia el backend. El token no se envía al navegador. El proveedor completa nombres y apellidos; la fecha de nacimiento se registra manualmente y es obligatoria. Correo y teléfono son opcionales. Si el proveedor no responde, no encuentra el DNI o rechaza la consulta, se permite completar los nombres manualmente.

El backend espera hasta ocho segundos por la respuesta completa del proveedor. Si se agota el plazo, cancela la descarga y devuelve HTTP 504 con la opción de completar los nombres en el formulario. Cuando el backend devuelve HTTP 429, el formulario pausa el botón de consulta durante el tiempo de espera indicado.

`POST /api/pacientes/consultar-dni` recibe únicamente `{"dni":"12345678"}` y devuelve `dni`, `nombres` y `apellidos`. Requiere sesión y rol vigentes de administrador o doctor. No registra una ficha por consultar el documento. Los errores del proveedor se convierten en mensajes públicos sin copiar su respuesta, la URL autenticada ni el token.

`GET /api/citas/calendario?periodo=AAAA-MM` devuelve `periodo`, `zonaHoraria`, `turnos` y `citas`. El administrador consulta la institución y el doctor solo su agenda. La vista visual conserva los controles de turno aprobado, paciente activo, cruces, estados y revisión mediante `If-Match`. Las reservas concurrentes se comprueban otra vez al guardar, y el formulario conserva los datos cuando se produce un conflicto.

Para probar este flujo en esquemas PostgreSQL privados, añade `-Dmedishift.prueba-atencion=true` a `verify`. Las pruebas del proveedor utilizan respuestas controladas, sin consumir consultas reales de DNI.

## Archivos de Git

Versiona los fuentes, pruebas, `pom.xml`, README, `.env.example` y los wrappers `mvnw`, `mvnw.cmd` y `.mvn/wrapper/maven-wrapper.properties`. Las credenciales y `target` están excluidos de Git.

Referencias oficiales: [configuración externa de Spring Boot](https://docs.spring.io/spring-boot/reference/features/external-config.html), [propiedades del servidor y la sesión](https://docs.spring.io/spring-boot/appendix/application-properties/), [cookies SameSite](https://docs.spring.io/spring-boot/reference/web/servlet.html), [almacenamiento de contraseñas](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html) y [API de sesiones Servlet](https://jakarta.ee/specifications/servlet/6.1/apidocs/jakarta.servlet/jakarta/servlet/http/httpservletrequest).

### Autoprogramación médica

La programación administrativa se conserva. Desde Configuraciones, Reglas de la institución, el administrador puede activar «Habilitar autoprogramación médica». La opción está desactivada inicialmente. Al activarla, los doctores crean, modifican y eliminan sus propios turnos futuros editables en el calendario mensual. El administrador consulta y modifica toda la programación, incluso con la opción desactivada. Desactivarla conserva los turnos y deja a los doctores en modo de consulta.

Al registrar a un profesional activo, `POST /api/profesionales` admite `correoAcceso` y `contrasenaAcceso` como par opcional. Si se envían, el profesional y su cuenta de doctor se crean en la misma transacción. En Profesionales → Acceso del doctor, el administrador también puede crear la cuenta más adelante, cambiar su correo o contraseña y habilitar o revocar el rol. La contraseña admite de 12 a 128 caracteres y se guarda como hash PBKDF2. Las cuentas con otros roles institucionales gestionan su contraseña desde Mi perfil.

`GET /api/planificador` devuelve permisos vigentes, solo los turnos y el registro profesional del doctor y una lista de ocupaciones compartidas sin nombres ni notas ajenas. El administrador conserva la consulta completa. Los consultorios ocupados se marcan al elegir fecha y horas; las ocupaciones incluyen programación semanal y mensual. La validación del servidor se ejecuta después del bloqueo transaccional institucional y conserva especialidades, cruces de profesional/consultorio, ausencias aprobadas, bloqueos y límites diarios/semanales. El inicio de un turno puede coincidir con el final del anterior. La edición usa `If-Match` y audita al actor autenticado.

Las rutas de catálogos y programación semanal anterior requieren administrador. La autoprogramación se realiza en el calendario mensual. Las operaciones de áreas, consultorios, faltas y sincronización de feriados siguen siendo administrativas.

Sobre una base existente con V004, ejecuta `python -B scripts/administrar_autoprogramacion.py aplicar` desde la raíz. V005 añade únicamente `institution_settings.medical_self_scheduling`, con valor inicial falso. El procedimiento respalda, restaura y ensaya una copia, comprueba las huellas de los datos anteriores y registra la migración. No ejecutes la línea base sobre datos existentes. El 3 de noviembre de 2026 quedó aplicada en PostgreSQL local, con los valores anteriores conservados.

## Generador de horarios

Para el piloto por área, prepara una base PostgreSQL local exclusiva con las migraciones hasta V012. Configura `MEDISHIFT_BD_URL`, `MEDISHIFT_BD_USUARIO` y `MEDISHIFT_BD_CLAVE` para esa base y establece `MEDISHIFT_GENERADOR_HABILITADO=true` antes de iniciar Spring. La opción está desactivada por defecto. [Migraciones y ensayo de V012](../db/migraciones/README.md)

### Flujo por área en V012

**Horarios → Generar horario del área** abre la semana tipo y las excepciones por fecha. El administrador confirma los médicos de cada bloque. El cálculo incluye los consultorios activos del área y de sus subáreas activas, respeta las ocupaciones de toda la institución y maximiza la cobertura. Cuando dos soluciones cubren el mismo tiempo, da prioridad a los consultorios con menor cobertura. El resultado registra turnos válidos y requisitos pendientes en borrador. Cada requisito se comprueba en su consultorio al aprobar el plan.

El recurso `/api/planificador/areas/{idArea}/generador` consulta el contexto con `GET?periodo=AAAA-MM`. `POST /simular` recibe el mes y el patrón. `POST /propuestas/{id}/aplicar` usa la revisión de la propuesta con `If-Match`. El mes admite hasta 1500 franjas requeridas en el área y 20 000 combinaciones elegibles por cálculo. La suite `ApiGeneracionAreaPostgresqlTests` se activa con `-Dmedishift.prueba-planes-mensuales=true` en PostgreSQL de prueba.

### Flujo por plan en V011

En **Horarios**, el administrador elige un área o subárea activa y un mes con fechas futuras. Desde **Completar turnos** puede crear el borrador, registrar la demanda por fecha y etiqueta, y cargar la disponibilidad confirmada de cada profesional. La disponibilidad se comparte dentro de la institución. El generador cruza la disponibilidad con los permisos aprobados, bloqueos, ocupaciones y topes diarios y semanales.

**Simular horario** muestra la cobertura al lado de las asignaciones existentes. **Aplicar al borrador** se habilita con cobertura completa. El servidor comprueba de nuevo las reglas y registra el lote y su auditoría en una transacción. Una misma confirmación admite reintentos y una propuesta vence a los 15 minutos. La aprobación se realiza desde el calendario mensual.

El recurso es `/api/planes-mensuales/{id}/generador`. `GET` devuelve los insumos y su revisión. `PUT` guarda las listas `demanda` y `disponibilidades`. `POST /simular` devuelve la vista previa y un identificador solo si hay una propuesta completa que aplicar. `POST /propuestas/{idPropuesta}/aplicar` guarda la propuesta. Las tres operaciones de escritura o simulación requieren `If-Match` con la revisión que devuelve el servidor.

El piloto admite hasta 300 franjas por plan, 2000 disponibilidades en la institución por mes y 20 000 combinaciones elegibles por cálculo. CP-SAT dispone de un presupuesto de cinco segundos y el backend procesa un cálculo a la vez por instancia. La suite `ApiGeneradorHorariosPostgresqlTests` se activa con `-Dmedishift.prueba-planes-mensuales=true` en PostgreSQL de prueba.

## Exportación de citas

En «Agenda de citas», el botón «Exportar citas» usa el mes visible y permite combinar filtros de área, consultorio y médico. El administrador exporta las citas de su institución y el doctor exporta las propias. El archivo Excel o PDF incluye fecha, horas, nombre del paciente, área, consultorio, médico y estado.

## Portal del paciente

En «Acceso para pacientes», ingresa el DNI y la fecha de nacimiento registrados en el hospital. El calendario muestra únicamente las citas de fichas activas que coincidan en ambos datos. Cada cita muestra el hospital, el consultorio, su ubicación, el médico y los horarios en la zona local del hospital. Si falta una cita, el portal indica que el paciente puede pedir al hospital que revise los datos de su ficha.

«Descargar PDF del mes» consulta de nuevo el mes visible y genera un archivo con sus citas. El PDF usa la fecha, el horario local, el hospital, el consultorio, el médico y el estado de cada cita.

- `POST /api/portal-paciente/sesion` recibe `dni` y `fechaNacimiento` como texto. La fecha utiliza el formato `AAAA-MM-DD`. Una coincidencia válida abre una sesión de consulta y devuelve 204. Una coincidencia fallida devuelve 401 con el mismo mensaje para ambos campos. `DELETE` en la misma ruta cierra la sesión.
- `GET /api/portal-paciente/calendario?periodo=AAAA-MM` vuelve a verificar las fichas con los datos de la sesión. Devuelve únicamente los hospitales y las citas autorizadas del mes.

La sesión del portal caduca tras 15 minutos de inactividad o una hora desde el inicio. El DNI y la fecha de nacimiento válidos dan acceso de lectura a las citas asociadas. Las pruebas de coincidencia de fichas, aislamiento de sesiones y límite de intentos se ejecutan con `-Dmedishift.prueba-atencion=true`.
