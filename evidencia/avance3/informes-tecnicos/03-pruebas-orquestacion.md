# Fase 3. Pruebas de orquestación

Registro del 2026-12-04T22:35:04-05:00, hora de Bogotá. Rama `avance-3-infraestructura`, commit `2476dec`. Ubuntu WSL2, Docker Desktop, contexto `equipo7-floci`, namespace `voltrix-equipo7`.

## Línea base

STS local confirmó cuenta 000000000000 y usuario equipo7-kubectl. EKS emulado estaba ACTIVE, el nodo Ready, la API 2/2 con dos endpoints listos y PostgreSQL 1/1 con un endpoint listo. Las dos réplicas y el Service respondieron HTTP 200. Las URLs externas estaban vacías. El registro incluye UID, antigüedad, reinicios y el estado previo de Git. [Línea base](../kubernetes/fase-03-previo-2026-12-04.txt)

## Pruebas y resultados

| Prueba | Procedimiento | Resultado y evidencia |
|---|---|---|
| Distribución | Curl desde un pod API hacia el DNS interno de liquidacion-api, a una solicitud/s, conexión independiente y máximo 3 s. Correlación de X-Request-Id con los logs de cada pod. | 20/20 HTTP 200. 5zkdt atendió 11 y wglgz atendió 9. Los 20 UUID únicos aparecen una vez en los logs. La proporción es una observación de esta muestra. [Tráfico y logs](../kubernetes/fase-03-distribucion-2026-12-04.txt) · [Correlación](../kubernetes/fase-03-resumen-http-2026-12-04.txt) |
| Recuperación | Monitor interno desde wglgz, confirmado antes de ejecutar `kubectl delete pod liquidacion-api-dcd88dc88-5zkdt --wait=false`. Se usó terminación normal. Sondeo de Deployment, Pods y EndpointSlice. | Inicio de orden a las 22:30:02,408 de Bogotá. Una lectura transitoria mostró el reemplazo Running sin readiness y un único endpoint listo. Primera lectura con 2/2 y dos endpoints listos **28,548 s** después del inicio. El sondeo limita la precisión. [Cronología](../kubernetes/fase-03-recuperacion-2026-12-04.txt) |
| Salud durante recuperación | 55 peticiones al Service entre las 22:30:02 y las 22:30:59 de Bogotá. | 55 HTTP 200 y cero fallos, incluidas muestras con un único endpoint listo. La recuperación de la réplica tardó 28,548 s. La indisponibilidad entre muestras o con otra carga queda sin medir. [Muestras](../kubernetes/fase-03-recuperacion-http-2026-12-04.txt) |
| Escala a tres | Verificación de 5.029.068 KiB asignables, requests de memoria de 780 MiB y 5,7 GiB disponibles en WSL2. `kubectl scale deploy/liquidacion-api --current-replicas=2 --replicas=3`, rollout, logs Hikari, health individual y EndpointSlice. | 3/3 y tres endpoints listos. Los tres pods respondieron HTTP 200 con baseDatos ok. Los logs registraron conexiones JDBC en los tres. El pod adicional lc9d7 registró cero reinicios. [Escalamiento](../kubernetes/fase-03-escalamiento-2026-12-04.txt) |
| Restitución | `kubectl scale deploy/liquidacion-api --current-replicas=3 --replicas=2`, rollout y verificación de pods, endpoints y salud. Consulta SELECT autenticada por TCP a PostgreSQL. | API 2/2, dos endpoints listos y HTTP 200 por pod y por el Service. PostgreSQL 1/1, cero reinicios y mismo UID. La consulta devolvió base y usuario liquidacion. URLs externas vacías. [Estado final](../kubernetes/fase-03-escalamiento-2026-12-04.txt) |

Identidades del reemplazo. El UID eliminado fue `ed6cb9f1-87dc-4f4d-b4d0-9510bac4869e`. El superviviente wglgz conservó `0e44e726-5e1f-43ea-98c0-ef2d0f6b916f`. El reemplazo sdblt recibió `0877496d-ab06-4ba4-aa9c-29642222e442` y registró cero reinicios. PostgreSQL conservó `dbae5b31-8d1e-4519-86eb-d6fbe53aabbc`.

## Comparación de recursos

| Estado | API | Memoria de pods API | PostgreSQL | Nodo Kubernetes | Contenedor K3s | WSL2 disponible |
|---|---|---|---|---|---|---|
| Inicial | 2/2 | 5zkdt 147 MiB, wglgz 150 MiB | 37 MiB | 975 MiB | 985,9 MiB | 5,7 GiB |
| Tras reemplazo | 2/2 | sdblt 142 MiB, wglgz 153 MiB | 37 MiB | 1.014 MiB | 1.014 MiB | 5,7 GiB |
| Escala temporal | 3/3 | lc9d7 153 MiB, sdblt 142 MiB, wglgz 152 MiB | 38 MiB | 1.179 MiB | 1,156 GiB | 5,5 GiB |
| Final | 2/2 | sdblt 142 MiB, wglgz 152 MiB | 37 MiB | 1.026 MiB | 1,004 GiB | 5,7 GiB |

Cada réplica de la API declara request de 256 MiB y límite de 400 MiB. Se registraron `kubectl get deployments,pods,services,endpointslices`, `get events`, `describe nodes`, `logs`, `top nodes`, `top pods`, `docker stats` y `free -h`. Las mediciones de Kubernetes, Docker y WSL2 se solapan y se presentan por separado. El reinicio histórico de wglgz de la fase 2 sigue visible.

## Carrera de inicialización

`application.properties` activa `spring.sql.init.mode=always` y `schema.sql` ejecuta la creación de la tabla liquidacion y un índice con IF NOT EXISTS. Los logs del incidente de fase 2 muestran la colisión entre los dos inicializadores sobre una base vacía. Se documentaron un inicializador único y la compatibilidad de una migración versionada con Flyway, su bloqueo y el baseline de una base existente. La corrección sigue pendiente de coordinación con Persona 1. No se repitió la carrera sobre la base actual. [Nota técnica](03-nota-inicializacion-esquema.md)

## Simulador pendiente de aprobación

Se inspeccionaron `k8s/simulador.yaml` y `simulador/Simulador.java`. El manifiesto usa una réplica Temurin JDK 21, heap 128 MiB, request 128 MiB, límite 256 MiB, ConfigMap simulador-codigo y Service interno en 9090. Simula 40 plantas con latencia de 40 ms y puede probarse con un subconjunto pequeño. Devuelve agregados sintéticos por planta y periodo en `/reportes/generacion` y costos sintéticos en `/mantenimiento/ordenes`. Ofrece también `/health` y `/simulador/config`.

Para una prueba autorizada se registraría la configuración activa, se apuntarían únicamente URL_REPORTES y URL_MANTENIMIENTO a `http://simulador:9090` y se reiniciarían las réplicas de API mediante rollout. Después se restaurarían ambas URLs vacías y se repetirían el rollout y la validación. La generación escribe datos y puede reemplazar liquidaciones del periodo. Se debe elegir un periodo sin datos o usar una base aislada si se necesita conservar intacto el estado actual. Cualquier limpieza de filas requiere autorización. El simulador quedó sin desplegar.

## Cambios, límites y próximos pasos

Los únicos cambios operativos fueron la eliminación controlada de un pod API y el escalamiento temporal con restauración a dos. Se conservaron los manifiestos, la lógica Java, el pod PostgreSQL y la configuración. Se agregaron seis registros bajo kubernetes, este informe y la nota técnica, y se actualizó SEGUIMIENTO.md. Git conserva .gitignore y el lockfile de Floci modificados de etapas anteriores, más evidencia/ sin seguimiento. El diff preparado está vacío. Un primer recolector de distribución esperó un marcador ausente y se reanudó con un registro independiente. La protección del archivo impidió ejecutar un segundo recolector de recuperación. La evidencia registra una única eliminación.

La prueba demuestra los requisitos locales de orquestación, tráfico a las réplicas, reemplazo automático y escalamiento. Quedan pendientes persistencia, carrera de inicialización, simulador, integración real y EC2. La fase 4 y el despliegue del simulador requieren autorización.

## Resumen para ChatGPT

Fase 3 ejecutada en Floci local, rama avance-3-infraestructura, commit 2476dec. Las 20 conexiones al DNS del Service devolvieron 200, atribuidas por UUID a los dos pods en proporción 11 y 9. Kubernetes reemplazó un pod y recuperó 2/2 en 28,5 s. Las 55 muestras del monitor durante la ventana fueron 200. Se verificó el escalamiento a 3/3 con tres endpoints, salud y conexión JDBC por réplica. Se restauraron 2/2 y dos endpoints. PostgreSQL conservó su UID y respondió una consulta autenticada. Quedaron documentados la carrera previa y el plan de simulador, ambos pendientes de aprobación para cambios. La fase 4 no se inició.
