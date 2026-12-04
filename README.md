# MediShift

Read this in English: [README.EN.md](README.EN.md)

Aplicación web para organizar los turnos médicos y las citas de una institución de salud. Incluye espacios para administradores, médicos y pacientes.

> **Integridad académica.** MediShift es un repositorio académico y de portafolio. Si eres estudiante, copiar este proyecto, total o parcialmente, y presentarlo como propio puede infringir el código de conducta de tu institución. El autor no se hace responsable de las sanciones que puedan derivarse de esa conducta.

## Funciones

- Gestión de profesionales, etiquetas, áreas, subáreas y consultorios, con permisos por rol.
- Calendario mensual de turnos con aprobación, reapertura e historial de versiones. Incluye faltas del personal y feriados.
- Autoprogramación médica por institución y generación opcional de turnos por área, con validación de cruces y carga horaria.
- Registro y fichas de pacientes con consulta opcional de DNI mediante ApisPerú.
- Agenda de citas con espacios libres en turnos aprobados, reprogramación y protección contra reservas simultáneas.
- Exportación de turnos y citas a Excel y PDF. Los pacientes consultan sus citas con DNI y fecha de nacimiento y pueden descargar su calendario mensual en PDF.

## Tecnologías

Java 21, Spring Boot, PostgreSQL, React y Vite.

## Ejecución local

Instala el JDK 21, PostgreSQL 18 y sus herramientas de línea de comandos, Python 3, Node.js 24 y pnpm 12.

1. Copia [server/.env.example](server/.env.example) como `server/.env` si aún no existe y configura la conexión. Prepara PostgreSQL según la [guía de base de datos](db/README.md).
2. Desde `server`, inicia el backend con `.\mvnw.cmd spring-boot:run` en Windows o `sh ./mvnw spring-boot:run` en Linux y macOS.
3. En otra terminal, desde `client`, ejecuta `pnpm install --frozen-lockfile` y `pnpm dev`.

Abre [127.0.0.1:5173](http://127.0.0.1:5173). Vite envía las solicitudes `/api` al backend en el puerto 8080. Puedes registrar una clínica desde la portada o cargar [datos ficticios de demostración](db/README-demostracion.md).

## Pruebas

Desde `server`, ejecuta `.\mvnw.cmd verify` en Windows o `sh ./mvnw verify` en Linux y macOS. La [guía de pruebas del backend](server/src/test/README.md) explica cómo activar las pruebas de integración. Desde `client`, ejecuta `pnpm test` y `pnpm build`.

## Guías para desarrolladores

- [Backend y API](server/README.md)
- [Cliente web](client/README.md)
- [Scripts de mantenimiento y demostración](scripts/README.md)

Licencia [MIT](LICENSE).
