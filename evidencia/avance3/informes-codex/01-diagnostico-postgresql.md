# Fase 1. Diagnóstico y validación de PostgreSQL

Registro del 2026-12-04T22:06:10-05:00, hora de Bogotá. Rama `avance-3-infraestructura`, referencia `2476dec`.

## Objetivo, entorno y estado inicial

En el clúster Floci K3s, namespace `voltrix-equipo7`, diagnosticar el ImagePullBackOff previo y verificar PostgreSQL por TCP. En la primera lectura de esta fase el mismo pod ya estaba Running y el Deployment disponible. La API seguía sin desplegar.

## Diagnóstico, comandos y resultados

| Prueba | Comando o procedimiento | Resultado |
|---|---|---|
| Historial y estado | `kubectl get events`, `describe pod`, `get deployment,pod,svc,endpointslice` | ErrImagePull e ImagePullBackOff por `lookup production.cloudfront.docker.com: Try again` al descargar capas. El pod pasó de programado a contenedor iniciado en unos 6 min 21 s. Deployment 1/1, pod Ready, cero reinicios y sin terminación OOM registrada. |
| Red del nodo | Lectura de resolv.conf y `nslookup` ejecutado en el contenedor K3s | Ambos hosts de Docker Hub y su CDN resolvieron en la comprobación. El motivo de la falla temporal del resolver sigue sin demostrarse. |
| Imagen y runtime | `docker image inspect postgres:16-alpine`, `docker exec … /bin/ctr --address /run/k3s/containerd/containerd.sock namespaces list` e `images list` en `k8s.io` | Docker Desktop y containerd tenían la imagen. El índice OCI observado fue `sha256:f2f98726820d0342055351c6e9d36e705f5bfffb3dd53ff556325114b08afb6d` e incluye linux/amd64. Política IfNotPresent. El nodo tenía 938 GiB disponibles según df. |
| Inicio del motor | `kubectl logs`, `pg_isready -h liquidacion-db -p 5432` | PostgreSQL 16.16 inicializó y acepta conexiones. Los logs incluyen advertencias de locale y autenticación trust local. pg_hba mostró SCRAM-SHA-256 para conexiones de red generales. |
| DNS y credenciales | `getent hosts liquidacion-db`, comparación binaria del archivo y del Secret con Python, psql por TCP | DNS resolvió a 10.100.211.210. Los dos valores tenían un LF final idéntico. TCP rechazó ese valor y aceptó la variante sin LF. |
| Verificación final | `kubectl exec -i` con el valor exacto del archivo privado por stdin, ya comparado con el Secret, y `SELECT current_database(), current_user;` por el Service | Salida 0. Base y usuario `liquidacion`. El Service es ClusterIP:5432 y el EndpointSlice reporta ready=true. |
| Recursos | `kubectl top pod --containers`, `kubectl top nodes`, búsquedas de PVC, PV y StorageClass | PostgreSQL 33 MiB y 6 mCPU en la primera muestra, con request 128 MiB y límite 256 MiB. Nodo 550 MiB en esa muestra. Sin recursos de almacenamiento persistente. |

## Errores de diagnóstico y correcciones

Los subcomandos `k3s ctr` y `k3s crictl` devolvieron salida 3 en esta imagen. La alternativa confirmada fue `/bin/ctr` con el socket explícito. La primera consulta SQL usó `current_user()` y el servidor devolvió error de sintaxis tras autenticarse con el valor sin LF. La consulta se repitió con `current_user`, que es la sintaxis válida.

## Soluciones y decisiones

El fallo de imagen ya había cedido antes de intervenir. Se conservaron el pod y la imagen activa. La importación local y el registro emulado quedaron como alternativas para evaluar si el fallo reaparece. La configuración de registros y TLS se mantuvo intacta.

Para las credenciales se probó primero la variante sin LF en memoria, sin modificar la base de datos. Tras confirmar que ya era la contraseña aceptada por PostgreSQL, se sincronizó la clave `DB_PASSWORD` del Secret con ella mediante un parche con control de resourceVersion y se sustituyó de forma atómica el archivo privado. La actualización incluía reversión del Secret si fallaba la sustitución local. Se verificó igualdad binaria y se repitió la consulta con el valor exacto. Se conservó el pod inicializado, cuyo entorno anterior permanece cargado. Los pods nuevos leerán el valor normalizado. No se ejecutó ALTER ROLE, reinicio, reemplazo del pod ni escritura en la base.

## Cambios, evidencias y reversión

- Secret `liquidacion-secret` y archivo privado `~/.config/voltrix-floci/db-password` sincronizados con la contraseña efectiva de PostgreSQL. Restaurar el formato anterior exigiría añadir un LF a ambos y volvería a provocar el rechazo observado para clientes que usen el valor exacto.
- Se agregaron este informe, el seguimiento y los tres registros enlazados. Las URLs firmadas de los eventos se redactaron. Retirar los archivos nuevos revierte solo la documentación.
- El diff rastreado sigue en 2 archivos y 5 inserciones previas. Git muestra `.gitignore` y `infra/floci-eks/.terraform.lock.hcl` modificados y `evidencia/` sin seguimiento. No hay cambios preparados.

- [Historial, diagnóstico y estado inicial](../kubernetes/fase-01-postgresql-2026-12-04.txt)
- [Diagnóstico de autenticación y reglas HBA](../kubernetes/fase-01-autenticacion-2026-12-04.txt)
- [Runtime, normalización y prueba SQL final](../kubernetes/fase-01-validacion-final-2026-12-04.txt)
- [Seguimiento acumulativo](SEGUIMIENTO.md)

## Alcance académico, riesgos y siguiente paso

Está verificada la base de datos del componente A, la conectividad interna por Service y la autenticación mediante el valor del Secret. Quedan la persistencia, la causa de fondo del DNS y la prueba JDBC en Spring Boot. La siguiente fase requiere autorización explícita para verificar el origen de la imagen de la API y desplegar y probar las dos réplicas con las URLs externas vacías.

## Resumen para ChatGPT

Se autorizó verificar el entorno y resolver PostgreSQL localmente. Los eventos conservados prueban un fallo de DNS del nodo al descargar capas de Docker Hub, pero el mismo pod ya estaba listo en la primera lectura. Se verificaron DNS, containerd, Service, EndpointSlice, logs y métricas. psql reveló que el archivo privado y el Secret tenían un LF que PostgreSQL rechazaba. Se confirmó primero que la contraseña sin LF ya funcionaba, luego se sincronizaron el Secret y el archivo sin rotar la contraseña ni reiniciar el pod. La prueba final autenticada por Service devolvió base y usuario liquidacion. Se guardaron los registros con las firmas redactadas. Falta la autorización de Manuela para iniciar la fase 2.
