# Cliente de MediShift

Interfaz web en React, React Router y Vite. El cliente consume la API de Spring Boot y utiliza cookies de sesión.

## Desarrollo local

Desde `client`, con Node.js 24 y pnpm 12, ejecuta los comandos siguientes.

```sh
pnpm install --frozen-lockfile
pnpm dev
```

Abre [127.0.0.1:5173](http://127.0.0.1:5173). Vite está configurado con puerto fijo y envía `/api` al backend local en `localhost:8080`. Si una petición devuelve `ECONNREFUSED`, comprueba que Spring Boot esté activo. [Configuración del backend](../server/README.md)

## Estructura

Las vistas de [src/pages](src/pages) y los componentes de [src/components](src/components) presentan la interfaz. Los [hooks](src/hooks) coordinan formularios, carga y errores. Los [servicios](src/services) encapsulan las peticiones HTTP y las [utilidades](src/utils) reúnen validaciones y cálculos. Por ejemplo, el panel pasa de `Inicio.jsx` a `useResumenInicio.js` y después a `resumenInicio.js`. El backend comprueba permisos y valida la programación al guardar.

## Rutas y reportes

| Ruta | Uso |
| --- | --- |
| `/horarios` | Calendario mensual por área, subárea y consultorio. Permite editar turnos en borrador, consultar feriados y exportar horarios. Los permisos habilitan la aprobación, la generación por área y la autoprogramación médica según la configuración. |
| `/faltas` | Registro de asistencia por turno. Una falta conserva el turno y descuenta sus horas computables. |
| `/profesionales`, `/consultorios`, `/etiquetas` | Catálogos de la clínica y selección de recursos compatibles al programar. |
| `/pacientes`, `/citas` | Fichas y agenda mensual, con intervalos disponibles, reprogramación y exportación filtrada. |
| `/acceso-paciente`, `/mis-citas` | Acceso con DNI y fecha de nacimiento y consulta de citas del mes. |

Los [módulos de reportes](src/reportes) generan PDF y Excel en el navegador con los datos de la API. Los reportes de horarios incluyen asistencia y el abono institucional por feriados según su alcance. La descarga del calendario del paciente se ofrece en PDF.

## Pruebas y compilación

```sh
pnpm test
pnpm build
node --test src/reportes/reportesMensuales.test.js
```

`pnpm test` usa el ejecutor de Node.js y cubre servicios, utilidades y reportes. Para revisar una suite de forma aislada, pasa su ruta a `node --test`, como en el ejemplo. `pnpm build` genera los archivos estáticos en `dist/`.
