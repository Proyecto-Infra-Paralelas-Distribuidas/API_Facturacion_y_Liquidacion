# HTTP 503 con dos escrituras concurrentes

Se repitió únicamente la ráfaga de tres solicitudes para 2026-11 contra una API 1.2.0 publicada, simulador y PostgreSQL desechable en una red Docker interna. Los resultados fueron 200, 503 y 429. El 429 fue SOBRECARGA. El Request ID del 503 fue 10b66335-0c0b-4fcd-a68a-03470cc803cb. La salud posterior fue HTTP 200, con cero reinicios y OOMKilled=false.

PostgreSQL registró una violación de unicidad en liquidacion_pkey para id LIQ-2026-11-PL-001. La cadena fue PSQLException, BatchUpdateException y DuplicateKeyException de Spring. El fallo se produjo en LiquidacionRepository al ejecutar el batch transaccional. El UPSERT arbitra ON CONFLICT (periodo, planta_id), mientras id es una clave primaria determinista para ese mismo par. El 503 de ManejadorErrores.baseDatos enmascaró la violación como falta de conexión. No se observó un deadlock, fallo de conexión ni agotamiento del pool como causa de esta reproducción.

Propuesta para el backend: adquirir un bloqueo advisory transaccional de PostgreSQL por periodo, en la misma transacción y conexión antes del batch, para coordinar las escrituras entre réplicas conservando el límite de dos trabajos. Revisar la clasificación de este error en ManejadorErrores.java y cubrir con una prueba concurrente que compruebe 200/200/429 y la conservación de las tres filas. Los archivos afectados son LiquidacionRepository.java, ManejadorErrores.java y la cobertura de concurrencia. [Notificación al backend](https://github.com/Proyecto-Infra-Paralelas-Distribuidas/API_Facturacion_y_Liquidacion/pull/9#issuecomment-7538139700). En esa revisión no se modificó el backend; la corrección está en la sección siguiente.

Extractos correlacionados:

`	ext
sobrecarga-api-log.txt:56 org.springframework.dao.DuplicateKeyException: PreparedStatementCallback; SQL [INSERT INTO liquidacion (id, periodo, planta_id, cliente_id, energia_entregada_kwh, tarifa_por_kwh,
sobrecarga-api-log.txt:89 	at co.edu.univalle.voltrix.liquidacion.repository.LiquidacionRepository.guardar(LiquidacionRepository.java:105) ~[!/:1.2.0]
sobrecarga-api-log.txt:158 Caused by: java.sql.BatchUpdateException: Batch entry 0 INSERT INTO liquidacion (id, periodo, planta_id, cliente_id, energia_entregada_kwh, tarifa_por_kwh,
sobrecarga-api-log.txt:183 Caused by: org.postgresql.util.PSQLException: ERROR: duplicate key value violates unique constraint "liquidacion_pkey"
sobrecarga-api-log.txt:189 2026-12-09T02:24:27.333Z  INFO 1 --- [facturacion-liquidacion] [nio-8080-exec-3] peticiones                               : {"evento":"peticion","requestId":"10b66335-0c0b-4fcd-a68a-03470cc803cb","metodo":"POST","ruta":"/liquidaciones/generar","estado":503,"equipoConsumidor":"equipo-7","duracionMs":2836}
sobrecarga-postgres-log.txt:60 2026-12-09 02:24:27.305 UTC [88] ERROR:  duplicate key value violates unique constraint "liquidacion_pkey"
sobrecarga-postgres-log.txt:61 2026-12-09 02:24:27.305 UTC [88] DETAIL:  Key (id)=(LIQ-2026-11-PL-001) already exists.
```

## Corrección (versión 1.2.1)

- **Causa:** con el periodo vacío, nadie espera en el `DELETE`, así que dos transacciones insertan las mismas filas a la vez. `ON CONFLICT (periodo, planta_id)` arbitra solo ese índice; si el choque se detecta en `liquidacion_pkey`, PostgreSQL lanza la violación de unicidad. Otras intercalaciones terminan en deadlock.
- **Reproducción con PostgreSQL 16:** 8 sesiones guardando a la vez las 80 plantas del mismo periodo vacío, con un INSERT por fila como el batch de JDBC. Sin bloqueo, 6 de 150 rondas fallaron (deadlock detected). Con el bloqueo, 0 de 150.
- **Cambio:** `LiquidacionRepository.guardar` ejecuta primero `pg_advisory_xact_lock(8, hashtext(periodo))` dentro de su transacción. Las generaciones del mismo periodo se serializan, entre hilos y entre réplicas; periodos distintos no se bloquean. El bloqueo se libera solo al confirmar o deshacer.
- **Clasificación del error:** `ManejadorErrores` responde 503 `NO_DISPONIBLE` solo si no hay conexión (`DataAccessResourceFailureException`, `RecoverableDataAccessException`); cualquier otra falla de datos es 500 `ERROR_INTERNO`.
- **Prueba:** `GuardadoConcurrenteTest` lanza 8 guardados simultáneos del mismo periodo en 25 rondas contra PostgreSQL real (Testcontainers) y comprueba que no falle ninguno y que quede una sola generación completa de 80 plantas.
