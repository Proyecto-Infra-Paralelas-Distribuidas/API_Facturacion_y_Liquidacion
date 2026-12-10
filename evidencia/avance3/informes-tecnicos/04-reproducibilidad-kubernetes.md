# Fase 4. Reproducibilidad y consolidación de Kubernetes

Registro del 2026-12-04T22:42:05-05:00, hora de Bogotá. Rama `avance-3-infraestructura`, commit `2476dec`. Ubuntu WSL2 y Docker Desktop.

## Objetivo y línea base

Preparar una ruta repetible para la aplicación en el clúster emulado existente sin mutarlo durante esta fase. La cuenta IAM emulada 000000000000 y el usuario equipo7-kubectl se verificaron con STS local. EKS estaba ACTIVE, contexto equipo7-floci, namespace voltrix-equipo7 y nodo Ready. API 2/2 y PostgreSQL 1/1, con endpoints listos y URLs externas vacías. El inventario incluye pods, UID, reinicios, salud y memoria. [Estado inicial](../kubernetes/fase-04-previo-2026-12-04.txt)

## Auditoría y requisitos académicos

| Objeto | Hallazgo |
|---|---|
| API y Service | Selectores y labels app=liquidacion-api alineados. Dos réplicas, ClusterIP 8080, 256 MiB de request y 400 MiB de límite, readiness y liveness en /health, sin startupProbe. Usa IfNotPresent y etiqueta 1.1.0 en el manifiesto base. El digest inmutable se selecciona en el script. |
| PostgreSQL y Service | Selectores app=liquidacion-db alineados. Una réplica, PostgreSQL 16 Alpine, ClusterIP 5432, request 128 MiB, límite 256 MiB y readiness pg_isready. Sin volumen de datos, startupProbe ni liveness explícitas. El motor y la sonda se conservaron. La etiqueta de PostgreSQL sigue siendo mutable. |
| Namespace y dependencias | El namespace activo existía, pero faltaba su manifiesto. Namespace declarativo y selección explícita por contexto permiten reutilizar los objetos namespaced. El orden nuevo es configuración y Secret, PostgreSQL, API y comprobación de endpoints. |
| ConfigMap y secretos | El ConfigMap del repo tenía URLs históricas. El Secret histórico tenía un literal con patrón de marcador de ejemplo. Su procedencia no se deduce del nombre. El Secret activo procedía de la fase 1. La plantilla histórica aplicable se retiró y se sustituyó por un ejemplo no operativo. |
| Simulador | Deployment y Service internos, una réplica, ConfigMap de código, 128/256 MiB y readiness en /health. Se alinearon los comentarios con los perfiles. Sigue sin desplegar. |

Los manifiestos cubren Deployment, dos réplicas de API, Services, ConfigMap, Secret y namespace. La fase 4 aporta evidencia de validación declarativa. Las fases 2 y 3 aportan la evidencia real de salud, replicación y recuperación.

## Cambios del repositorio

| Archivo | Problema anterior | Cambio realizado | Justificación | Validación | Estado de aplicación |
|---|---|---|---|---|---|
| k8s/namespace.yaml | Namespace manual | Manifiesto Namespace voltrix-equipo7 | Aplicación idempotente y destino explícito | Dry-run cliente y servidor | Solo local |
| k8s/configmap.yaml | URLs históricas | Ambas URLs vacías | Evitar tráfico externo desde el perfil local | Dry-run cliente y servidor | Solo local |
| k8s/secret.yaml y k8s/secret.yaml.example | Ejemplo aplicable podía sobrescribir la contraseña | Retiro del YAML activo y ejemplo ficticio con extensión .example | Crear o reutilizar el Secret sin versión de la contraseña | Ejemplo validado en cliente y Secret activo detectado sin leer su valor | Solo local |
| scripts/desplegar-kubernetes.sh | Pasos manuales y arranque simultáneo | Script con guardas, perfiles, digest, orden, límites de espera y arranque inicial en una réplica | Reproducibilidad y protección del contexto | Sintaxis, argumentos, dry-run de servidor y prueba aislada del formato de Secret | Aplicación real pendiente |
| README.md, k8s/README.md y k8s/simulador.yaml | Instrucciones podían reactivar configuración histórica | Guías y comentarios alineados con los perfiles, el nuevo Secret y la imagen | Entrada clara para validar, aplicar o restaurar con autorización | Inspección y dry-run de simulador | Solo local |
| .gitignore | Faltaban variantes y nombres locales | Ignora .env.*, kubeconfig, credenciales.json y db-password, conserva ejemplos y evidencias | Mantener credenciales fuera de Git | git check-ignore para nombres de prueba | Solo local |
| Evidencias e informes | Sin registro de esta validación | Cuatro registros, diseño de persistencia, este informe y seguimiento | Trazabilidad de pruebas y decisiones | Inspección de salidas y estado final | Solo documentación |

## Configuración, imagen y manejo de contraseñas

El script solo automatiza el perfil local aislado y comprueba que las claves URL_REPORTES y URL_MANTENIMIENTO estén vacías en su archivo. Integración real y simulador tienen selección deliberada mediante actualización puntual del ConfigMap activo, con destino validado y rollout autorizado. El perfil local se restaura volviendo a aplicar el ConfigMap local y verificando ambas variables vacías. El simulador sigue siendo una prueba funcional local.

El script verifica contexto y endpoint local antes de obtener el token, identidad emulada, EKS ACTIVE y nodo amd64. Usa el manifiesto de API como fuente única y el digest amd64 de referencia 0b0f1bb712529a5b07a876e374a32f7489b86796c28e1c5f8b46c620029f98a4. API_IMAGE permite sustituir el digest por el acordado del mismo repositorio GHCR. El Deployment vivo conservó su imagen original.

Si hay Secret existente, comprueba solo la presencia de DB_PASSWORD y lo reutiliza. Ante una instalación nueva, genera 24 bytes aleatorios en hexadecimal, elimina el LF y pasa el resultado por stdin a un create con salida limitada al nombre. La ausencia de Secret con recursos de base o PVC detiene la aplicación para recuperar la credencial original. El generador se probó aisladamente. La rama de creación de un Secret real y un primer arranque completo quedan pendientes de ejecución autorizada. El arranque escalonado de una réplica a dos reduce la carrera para una instalación nueva por esta ruta. La causa de fondo del esquema sigue pendiente de Persona 1.

## Persistencia propuesta

Se inspeccionaron StorageClasses, PV, PVC, deployments del sistema y los mounts del nodo. No se observó un provisionador activo ni objetos de almacenamiento. La recomendación es un PV local estático con Retain y PVC enlazado, con ruta exclusiva en el volumen Docker del nodo, afinidad al hostname, una réplica de PostgreSQL y respaldo externo. El diseño diferencia supervivencia al reemplazo del pod de la eventual pérdida del clúster completo y especifica preparación, recuperación y limpieza autorizada. No se aplicó almacenamiento. [Comparación y propuesta concreta](04-diseno-persistencia.md)

## Validaciones, estado final y límites

- `bash -n`, ayuda, opción desconocida e imagen ajena al repositorio. Sintaxis y ayuda correctas. Entradas inválidas rechazadas. `git check-ignore` confirmó patrones de .env, kubeconfig, credenciales, state y planes. [Validación del script](../kubernetes/fase-04-validacion-2026-12-04.txt)
- `bash scripts/desplegar-kubernetes.sh --dry-run` completó el server-side dry-run y reutilizó el Secret. El servidor advirtió que el namespace existente carecía de last-applied-configuration, coherente con su creación histórica manual. La anotación propuesta no se persistió. Se validaron también todos los manifiestos y el ejemplo en cliente, y el simulador en servidor. [Validación YAML y estado final](../kubernetes/fase-04-final-2026-12-04.txt)
- La prueba aislada confirmó 48 caracteres hexadecimales sin LF y creación ficticia por stdin en dry-run de cliente. [Prueba del Secret](../kubernetes/fase-04-secrets-aislado-2026-12-04.txt)
- Al cierre se verificaron API 2/2, PostgreSQL 1/1, mismos pods y UID, dos endpoints API, un endpoint PostgreSQL y HTTP 200 por cada réplica. Las URLs siguieron vacías. `git diff --check` pasó y el área preparada sigue vacía.

## Reversión y aprobaciones pendientes

La fase no requiere reversión en Kubernetes. Para revertir la preparación local pueden retirarse los archivos nuevos y deshacerse únicamente los cambios de esta fase, conservando los ajustes anteriores de .gitignore y del lockfile y el historial de evidencias. Restaurar el ConfigMap histórico como archivo no autoriza aplicarlo. Una aplicación futura debe conservar un respaldo y la credencial original, y coordinar por separado el plan de storage, una prueba real sobre clúster nuevo y el digest final. El simulador, la fase 5, EC2 y la integración real siguen sujetos a autorización.

## Resumen para ChatGPT

Se ejecutó la fase 4 solo en modo de preparación y validación. Se agregó namespace idempotente, ConfigMap local aislado, ejemplo ficticio de Secret y script Bash con validación del destino, reutilización de credenciales de PostgreSQL, digest y arranque ordenado. El dry-run de servidor y las comprobaciones de cliente y formato pasaron. El diseño recomienda un PV local estático con Retain, PVC y respaldo fuera de Floci. El clúster activo mantuvo API 2/2 y PostgreSQL 1/1 sin reemplazos. Quedan pendientes el despliegue completo en un entorno autorizado, la persistencia, el digest de entrega y la aprobación de la fase 5.
