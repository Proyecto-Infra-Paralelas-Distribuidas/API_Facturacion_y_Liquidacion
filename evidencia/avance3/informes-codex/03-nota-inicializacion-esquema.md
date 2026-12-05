# Nota técnica para Persona 1. Inicialización concurrente del esquema

## Evidencia y diagnóstico

En la fase 2, los dos pods abrieron conexiones JDBC con Hikari y ejecutaron el inicializador de Spring Boot casi al mismo tiempo. El primer arranque de `liquidacion-api-dcd88dc88-wglgz` falló en la sentencia 1 con `duplicate key value violates unique constraint "pg_type_typname_nsp_index"`. PostgreSQL identificó el tipo de fila `liquidacion`. El siguiente arranque del mismo pod tuvo éxito con el esquema existente. [Logs y eventos originales](../kubernetes/fase-02-incidente-arranque-2026-12-04.txt)

El mecanismo es el inicializador automático de scripts SQL de Spring Boot. `src/main/resources/application.properties` activa `spring.sql.init.mode=always` y `src/main/resources/schema.sql` contiene `CREATE TABLE IF NOT EXISTS liquidacion` y `CREATE INDEX IF NOT EXISTS idx_liquidacion_periodo`. La causa probable es la colisión en el catálogo cuando ambas sesiones intentaron crear la misma tabla de una base vacía. La cláusula `IF NOT EXISTS` permite repetir la sentencia una vez creado el objeto. El incidente muestra que esa cláusula por sí sola no serializó la creación concurrente. La fase 3 conservó el esquema y se limitó a inspección de código y evidencia.

## Opciones para acordar

| Opción | Alcance y verificación |
|---|---|
| Inicializar una sola vez antes del Deployment | Ejecutar el SQL actual mediante un Job o un paso de despliegue único, esperar su éxito y desactivar el inicializador de Spring en las réplicas. Validar el orden en un entorno aislado y conservar un procedimiento para el arranque en Compose. |
| Migraciones versionadas con Flyway | Compatible como opción con Spring Boot y PostgreSQL. Usar el módulo PostgreSQL alineado con las versiones gestionadas por el proyecto, convertir el esquema en una migración versionada y usar Flyway como único inicializador. Flyway adquiere un bloqueo para evitar migraciones simultáneas. Verificar tanto Postgres vacío como una copia con el esquema actual y sus datos. Para la copia existente, comparar el esquema y decidir un baseline explícito antes de migrar. [Spring Boot](https://docs.spring.io/spring-boot/how-to/data-initialization.html) · [Bloqueo de Flyway](https://documentation.red-gate.com/flyway/reference/configuration/flyway-namespace/flyway-lock-retry-count-setting) · [Baseline de Flyway](https://documentation.red-gate.com/flyway/reference/commands/baseline) |

El arranque secuencial de una réplica y luego la segunda puede servir como procedimiento provisional sobre una instalación nueva. Deja pendiente resolver la creación concurrente en despliegues simultáneos. Ninguna opción se aplicó a la base actual.
