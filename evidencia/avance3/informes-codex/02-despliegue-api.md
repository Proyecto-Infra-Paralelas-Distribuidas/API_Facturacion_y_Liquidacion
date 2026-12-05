# Fase 2. Despliegue de la API en Floci EKS

Registro del 2026-12-04T22:13:50-05:00, hora de Bogotá. Rama `avance-3-infraestructura`, referencia `2476dec`.

## Objetivo y estado inicial

Desplegar y validar dos réplicas de Facturación y Liquidación en Ubuntu WSL2 y Docker Desktop. Se confirmó la identidad emulada `000000000000:equipo7-kubectl`, el contexto `equipo7-floci`, el nodo K3s Ready y el namespace `voltrix-equipo7`. PostgreSQL estaba 1/1, con EndpointSlice listo y 33 MiB. La API aún no existía. Se verificaron el ConfigMap y el Secret activo, su coincidencia con el archivo privado sin LF y las URLs externas vacías. La URL JDBC activa es `jdbc:postgresql://liquidacion-db:5432/liquidacion`. Spring Boot obtiene DB_PASSWORD con la referencia a la clave homónima de liquidacion-secret.

## Imagen, trazabilidad y decisiones

Se eligió la imagen pública GHCR `facturacion-liquidacion:1.1.0`. El índice OCI que reportan ambos pods es `sha256:59ad87085cedf007fd8e075cbefb4d11a3faa3327416da25dc63c9baa0635bd5`. El manifiesto linux/amd64 es `sha256:0b0f1bb712529a5b07a876e374a32f7489b86796c28e1c5f8b46c620029f98a4`. La etiqueta `sha-2476dec` apunta al mismo índice y arquitectura. La configuración de imagen contiene `GIT_SHA=2476dec0b7b828ae4e52f02d3d864f97c2be1f13`, valor que ambas réplicas devuelven en `GET /`. El workflow pasa `github.sha` como GIT_SHA y construye las dos etiquetas. Esta evidencia vincula la imagen probada con la referencia del avance. Quedan por confirmar la imagen de entrega con Persona 1 y una verificación criptográfica de la procedencia. Las etiquetas OCI identifican la imagen base Ubuntu. La imagen local inspeccionada también es amd64, tiene ID `sha256:a75ce42dece49a5689be00c77cb5574ef083bcad4f51106aa700aca154efce98` y declara `GIT_SHA=local`.

Se mantuvo el manifiesto con la etiqueta y su política IfNotPresent, y se comprobó el digest efectivo después del rollout. K3s descargó la imagen directamente desde GHCR en aproximadamente 24 segundos. El fallo DNS histórico de PostgreSQL sigue abierto como riesgo de reconstrucción.

## Actividades y pruebas para ChatGPT

| Prueba y procedimiento | Resultado | Evidencia |
|---|---|---|
| `git status --short`, `git diff`, `git diff --cached`, STS local, ConfigMap, Secret y recursos del contexto | Rama y estado esperados, PostgreSQL disponible y URLs externas vacías | [Estado previo](../kubernetes/fase-02-previo-2026-12-04.txt) |
| `docker buildx imagetools inspect`, `docker pull --platform linux/amd64`, `docker image inspect` | Imagen publicada disponible, digests identificados y vínculo con 2476dec | [Inspección](../kubernetes/fase-02-imagen-2026-12-04.txt), [Etiqueta de commit](../kubernetes/fase-02-procedencia-2026-12-04.txt) |
| `kubectl --context equipo7-floci -n voltrix-equipo7 apply --dry-run=server -f k8s/api.yaml`, luego `apply -f k8s/api.yaml` y `rollout status deployment/liquidacion-api --timeout=150s` | Dry-run exitoso. Rollout con salida 0 y 2/2 en la primera lectura que siguió al rollout, a los 77 s de la creación del Deployment | [Previo](../kubernetes/fase-02-previo-2026-12-04.txt), [Rollout](../kubernetes/fase-02-rollout-2026-12-04.txt) |
| Logs individuales y `port-forward --address 127.0.0.1 pod/… :8080` del pod terminado en 5zkdt | Hikari agregó conexión PostgreSQL, Spring Boot inició, health 200 con baseDatos ok, versión 1.1.0 y X-Request-Id | [Pruebas finales](../kubernetes/fase-02-validacion-final-2026-12-04.txt) |
| Misma prueba para el pod terminado en wglgz | Hikari agregó conexión PostgreSQL, Spring Boot inició en el segundo intento y health 200 con baseDatos ok, versión 1.1.0 y X-Request-Id | [Pruebas finales](../kubernetes/fase-02-validacion-final-2026-12-04.txt) |
| `curl` a `/`, `/docs`, `/openapi.yaml` y `/liquidaciones/2026-12` de cada pod | 200 para las tres primeras rutas. 404 NO_ENCONTRADO en ambas consultas, conforme al contrato para un periodo sin liquidaciones. La prueba de docs confirmó el HTML servido | [Pruebas finales](../kubernetes/fase-02-validacion-final-2026-12-04.txt) |
| Health por port-forward al Service y `curl http://liquidacion-api:8080/health` desde un pod de la API | 200 por ambas rutas. Service ClusterIP 10.100.39.255:8080, con dos endpoints listos. Se comprobó conectividad interna. Quedó fuera de la medición la distribución de solicitudes entre réplicas | [Rollout](../kubernetes/fase-02-rollout-2026-12-04.txt), [Pruebas finales](../kubernetes/fase-02-validacion-final-2026-12-04.txt) |
| `psql` por TCP al Service de PostgreSQL, con SELECT en pg_tables y pg_indexes | Tabla public.liquidacion y tres índices, incluido idx_liquidacion_periodo | [Pruebas finales](../kubernetes/fase-02-validacion-final-2026-12-04.txt) |

## Incidente de inicio y solución observada

Ambos contenedores abrieron conexiones JDBC durante el arranque inicial. El primer proceso de wglgz terminó con código 1 al ejecutar la primera sentencia de schema.sql. PostgreSQL devolvió `duplicate key value violates unique constraint "pg_type_typname_nsp_index"` para `liquidacion`. Los tiempos de inicialización concurrente y el objeto duplicado identifican una carrera en `CREATE TABLE IF NOT EXISTS` al instalar sobre una base vacía. También hubo advertencias transitorias de readiness durante el arranque.

Kubernetes reinició el contenedor y el esquema ya estaba disponible en el segundo intento. Se dejó completar ese arranque, se comprobó el esquema y se repitieron las pruebas funcionales. El estado final fue estable durante la ventana observada y quedó un reinicio histórico por Error, cero reinicios en 5zkdt y PostgreSQL, y sin OOMKilled registrado. Readiness y liveness están configuradas en /health y ambos pods permanecieron listos tras el arranque. La recuperación observada corresponde al reinicio automático de un proceso durante este despliegue. La carrera sigue abierta para futuros arranques sobre una base vacía. Cualquier cambio en la estrategia de inicialización requiere coordinación con Persona 1 y revisión del diseño.

El primer guion de pruebas no pudo reusar su archivo temporal del port-forward por la protección contra sobrescritura. Se conservó [esa ejecución](../kubernetes/fase-02-pruebas-2026-12-04.txt), se corrigió solo la escritura del temporal y se repitió el bloque completo. [Logs previos y eventos del incidente](../kubernetes/fase-02-incidente-arranque-2026-12-04.txt)

## Recursos observados

| Nivel | Antes | Después |
|---|---:|---:|
| API 5zkdt y wglgz | Sin pods | 145 MiB cada una, 16m y 8m de CPU. Request 256 MiB, límite 400 MiB cada una |
| Pod PostgreSQL | 33 MiB | 38 MiB, 9m de CPU |
| Nodo K3s según kubectl top | 580 MiB | 971 MiB |
| Contenedor K3s según Docker | Sin muestra comparable | 978.9 MiB |
| Contenedores Floci y registro según Docker | Sin muestra comparable | 69.09 MiB y 5.699 MiB |
| WSL2 disponible según free | 6.0 GiB | 5.7 GiB de 7.6 GiB totales |

Las lecturas son instantáneas del entorno local. Las métricas del pod, nodo, contenedor K3s y WSL2 se solapan y se presentan por separado. [Métricas finales](../kubernetes/fase-02-validacion-final-2026-12-04.txt)

## Cambios, límites y siguiente actividad

Se crearon el Deployment y Service de la API aplicando k8s/api.yaml. Spring Boot creó automáticamente el esquema esperado durante el primer arranque. El manifiesto, ConfigMap, Secret y pod PostgreSQL se conservaron. Las escrituras del repositorio se limitaron a las siete evidencias enlazadas bajo kubernetes, este informe y SEGUIMIENTO.md. Para revertir el despliegue se requiere una decisión posterior del equipo sobre los dos recursos API. Conservar la base mantiene el esquema ya creado. Los registros nuevos se pueden retirar independientemente del despliegue.

Git conserva dos archivos rastreados modificados de etapas anteriores, .gitignore y el lockfile de Floci, con 5 inserciones, más evidencia/ sin seguimiento. El diff preparado está vacío.

La prueba acredita el Deployment de dos réplicas, Service con dos endpoints listos, configuración externa por ConfigMap y Secret, JDBC y salud individual. Persistencia, recuperación controlada, escalamiento, generación local, consumo de proveedores y EC2 quedan pendientes. La siguiente actividad posible es la fase 3, previa autorización explícita.

## Resumen para ChatGPT

Se autorizó solo la fase 2 sobre la base existente. Se verificaron el destino local, la imagen y el Secret, se ejecutaron dry-run, apply y rollout con el manifiesto original y se probaron los dos pods con HTTP, logs JDBC, Service interno y SQL de solo lectura. La imagen 1.1.0 quedó vinculada al commit 2476dec mediante GIT_SHA, la etiqueta de commit y GET /. Ambas réplicas quedaron listas, con un reinicio histórico por la carrera de inicialización SQL. El estado actual satisface el despliegue operativo. El arranque simultáneo sobre una base vacía sigue siendo un pendiente de reproducibilidad. La tabla anterior enlaza las pruebas y los resultados. La fase 3 requiere autorización de Manuela.
