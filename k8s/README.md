# Despliegue local en Floci

Ejecutar desde Ubuntu WSL2 con Bash, Python 3, OpenSSL, AWS CLI y kubectl. El clúster `equipo7-liquidacion` debe estar activo en Floci y tener un nodo amd64. El script espera un kubeconfig en `~/.config/voltrix-floci/kubeconfig` con contexto activo `equipo7-floci` y la identidad emulada en `~/.config/voltrix-floci/credenciales.json`. Comprueba el endpoint de Kubernetes, el endpoint explícito de STS/EKS local y la identidad `equipo7-kubectl`. Los manifiestos de aplicación pueden reutilizarse. El script siempre selecciona el namespace `voltrix-equipo7` y aplica su manifiesto declarativo.

```bash
bash scripts/desplegar-kubernetes.sh --dry-run
# Con autorización para aplicar sobre ese clúster:
bash scripts/desplegar-kubernetes.sh --apply-local
```

El modo por defecto es dry-run. Con un namespace ya existente valida por servidor. Para uno nuevo, el namespace se valida por servidor y sus objetos por cliente, porque el dry-run no lo crea. El modo de aplicación espera PostgreSQL, Service y EndpointSlice antes del arranque de la API, verifica dos réplicas listas y muestra el comando de port-forward limitado a localhost para consultar `/health`.

### Configuraciones

| Perfil | Selección |
|---|---|
| Local aislado | El script aplica `k8s/configmap.yaml` y exige `URL_REPORTES` y `URL_MANTENIMIENTO` vacías. |
| Integración real | En un despliegue autorizado, editar exclusivamente esas dos claves del ConfigMap activo con `kubectl --context CONTEXTO_AUTORIZADO -n voltrix-equipo7 edit configmap liquidacion-config`. Usar las URLs confirmadas en la coordinación del equipo. Validar el destino y reiniciar solo la API para que lea sus variables nuevas. |
| Simulador | Tras autorización explícita, crear el ConfigMap `simulador-codigo` a partir de `simulador/Simulador.java`, aplicar `k8s/simulador.yaml` y esperar su disponibilidad. Cambiar ambas claves del ConfigMap a `http://simulador:9090` y hacer rollout de la API. Usar un periodo sin datos o una base aislada. |

Para volver al perfil local autorizado, aplicar solo `k8s/configmap.yaml` en el contexto y namespace correctos, hacer rollout de la API, verificar las dos variables vacías y consultar `/health`. El simulador es una prueba funcional local. La integración real requiere evidencia de los equipos 4 y 6.

### Secret de PostgreSQL

`secret.yaml.example` ilustra el formato con un valor ficticio. El script reutiliza el Secret actual y comprueba que contiene `DB_PASSWORD` sin mostrarla. En una instalación nueva y sin recursos de base detectados, genera 24 bytes aleatorios en hexadecimal y elimina el salto de línea antes de entregar el valor por stdin a kubectl. El Secret se crea sin archivo intermedio, sin actualizar uno existente y sin imprimir su valor. Si faltara el Secret de una instalación con recursos de base o PVC, primero debe recuperarse la credencial original. Una contraseña recién generada no cambia la contraseña interna de una base ya inicializada.

### Imagen de la API y arranque

La referencia del manifiesto base es `1.1.0`. El script renderiza un único manifiesto con el digest amd64 verificado para `2476dec` y conserva `IfNotPresent`. Para una entrega posterior, confirmar el commit con Persona 1, resolver en GHCR el digest de plataforma de la etiqueta asociada, probarlo y ejecutar el script con `API_IMAGE` en formato `ghcr.io/proyecto-infra-paralelas-distribuidas/facturacion-liquidacion@sha256:DIGEST`. Verificar luego el imageID, la versión y el commit de `GET /`. El digest fijado hoy es de referencia y queda pendiente de coordinación para entrega.

En una instalación nueva el script espera el arranque de una sola réplica con salud antes de solicitar dos. También espera esa primera réplica si se reintenta después de un arranque incompleto. Así evita iniciar simultáneamente dos inicializadores sobre una base nueva por esta ruta. La carrera del esquema continúa abierta si se arrancan dos réplicas simultáneas contra una base vacía. La aplicación de este procedimiento y su arranque completo siguen pendientes.

### Almacenamiento

La configuración actual de Kubernetes usa PostgreSQL efímero. El diseño de persistencia y el procedimiento de migración requieren autorización adicional. [Propuesta de persistencia](../evidencia/avance3/informes-codex/04-diseno-persistencia.md)

### Verificación temporal de fase 8

`VALIDATION_NAMESPACE=voltrix-equipo7-validacion bash scripts/desplegar-kubernetes.sh --apply-local` activa el destino temporal exacto. Antes de usarlo, confirmar que el namespace no existe o pertenece a esta prueba y que hay recursos disponibles. El script rechaza otros nombres y requiere la etiqueta de propiedad si el namespace existe. Repetir antes de cambiar el Deployment DB a un volumen persistente. El script base aplica un PostgreSQL efímero y se conserva así para el entorno operativo.

Los manifiestos bajo [validacion/](validacion/) solo corresponden a la prueba. El PV está preasignado al PVC temporal y requiere sustituir __NODE_HOSTNAME__, disponer de la ruta exclusiva del nodo y verificar permisos. Revisar [la prueba de persistencia](../evidencia/avance3/informes-codex/08-2-persistencia-kubernetes.md) para el montaje, la verificación de datos y la limpieza de Retain. El [RBAC temporal](../evidencia/avance3/informes-codex/08-3-iam-rbac.md) no cambia IAM ni el usuario administrador.
