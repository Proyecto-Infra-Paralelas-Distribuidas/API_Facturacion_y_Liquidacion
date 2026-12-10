# Integración real desde la EC2 del equipo 7

Ejecución registrada el 8 de diciembre de 2026 desde las 20:50:20 (Bogotá), antes de los cambios de documentación e infraestructura de cierre.

| Operación | Resultado | Workers efectivos | Tiempo API | Request ID |
|---|---|---:|---:|---|
| Generación secuencial | HTTP 200, 3 plantas, 34.135.387 COP | 1 | 272 ms | a7726e28-8df4-4084-aab6-8790576836ed |
| Generación paralela | HTTP 200, 3 plantas, 34.135.387 COP | 3 | 228 ms | 992a3d5a-9d9c-44f5-a51a-30ef1e3ffadd |
| Consulta persistida de 2026-11 | 3 plantas, 34.135.387 COP | — | — | — |

La consulta guardada contiene PL-001 (10.991.070 COP), PL-002 (13.882.912 COP) y PL-003 (9.261.405 COP).

El consumidor registró 22 llamadas HTTP 200 (16 a Reportes y 6 a Mantenimiento). Los Request IDs propios y de proveedores, hilos y tiempos se conservan en [el extracto de llamadas](llamadas-consumidor-ec2.json). Los logs del servidor del Equipo 4 corroboran la prueba local del 8 de diciembre a las 16:02 ([log del Equipo 4](../backend/logs-proveedor-eq4.txt)); no cubren esta corrida desde la EC2. El Equipo 6 no envió su log.

Durante la ventana se observaron 212,7–218,9 MiB en la API (límite 400 MiB) y 29,96–30,46 MiB en PostgreSQL (límite 256 MiB). El host tenía 913 MiB de RAM, con 329–341 MiB disponibles en las muestras completas. Swap de 1.023 MiB, con 43–44 MiB usados. API y PostgreSQL registraron cero reinicios y OOMKilled=false en la comprobación posterior.

La integración acredita escritura, lectura y disponibilidad de PostgreSQL en EC2. Los siete registros disponibles de la corrida no contienen una inspección de imagen del host, comparación de identidad/volumen de PostgreSQL ni historial Flyway. La versión 1.2.0, el SHA y el digest del artefacto publicado, junto con la comprobación directa de despliegue y conservación de PostgreSQL en Floci, se documentan en [Publicación y despliegue](../kubernetes/publicacion-despliegue-ghcr.md). La evidencia de historial Flyway corresponde a [la validación en Floci](../kubernetes/integracion-final-floci.txt). La evidencia de restauración y persistencia operativa corresponde a [la migración de PostgreSQL en Floci](../cierre-infra/persistencia.txt).
