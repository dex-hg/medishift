# Pruebas del backend

Las pruebas JUnit siguen los paquetes del código de producción en [java/com/dextre/medishift](java/com/dextre/medishift). La ejecución habitual cubre reglas, validaciones, seguridad, dependencias entre capas y contratos HTTP con Spring MockMvc. Ejecuta los comandos desde `server` con JDK 21 y el Maven Wrapper.

```powershell
.\mvnw.cmd verify
.\mvnw.cmd "-Dtest=MotorGeneracionAreaTests" test
```

El segundo comando ejecuta una sola clase. En Linux y macOS, sustituye `.\mvnw.cmd` por `sh ./mvnw`. Maven escribe los resultados en `server/target/surefire-reports/`.

## Integración con PostgreSQL

Usa una base local dedicada, preparada con la [guía de base de datos](../../../db/README.md). Configura `MEDISHIFT_BD_URL`, `MEDISHIFT_BD_USUARIO` y `MEDISHIFT_BD_CLAVE` para esa base, por ejemplo con variables de entorno en la terminal de pruebas. La base requiere la extensión `btree_gist` y un usuario con permiso para crear esquemas y escribir datos.

Las pruebas de cuentas y del planificador mensual crean esquemas privados. Las de catálogos y programación semanal crean y retiran datos de prueba en el esquema configurado. Activa cada grupo con `-Dpropiedad=true` y combina las propiedades que necesites.

| Propiedad | Cobertura |
| --- | --- |
| `medishift.prueba-conexion` | Carga del contexto Spring y conexión JDBC. |
| `medishift.prueba-registro` | Creación de la institución y su cuenta, duplicados y reversión transaccional. |
| `medishift.prueba-sesion` | Autenticación, aislamiento entre instituciones y revocación. |
| `medishift.prueba-catalogos` | Profesionales, consultorios y validaciones transaccionales. |
| `medishift.prueba-horarios` | Reglas y versiones de la programación semanal. |
| `medishift.prueba-migracion-mensual` | Aplicación y conservación de datos en las migraciones del núcleo mensual y de etiquetas. |
| `medishift.prueba-planes-mensuales` | Planificador, aprobación, faltas, feriados, autoprogramación y generación de horarios. |
| `medishift.prueba-atencion` | Pacientes, citas, portal del paciente, agenda visual, etiquetas y subáreas. |

Para ejecutar solo la suite de generación por área contra PostgreSQL, combina su propiedad con el nombre de la clase.

```powershell
.\mvnw.cmd "-Dmedishift.prueba-planes-mensuales=true" "-Dtest=ApiGeneracionAreaPostgresqlTests" test
```

## Proveedores externos

Las pruebas de consulta de DNI usan respuestas simuladas. La comprobación opcional del proveedor de feriados consulta el servicio real y requiere salida a Internet. Actívala de forma independiente con `.\mvnw.cmd "-Dmedishift.prueba-feriados=true" "-Dtest=ProveedorFeriadosRealTests" test`.
