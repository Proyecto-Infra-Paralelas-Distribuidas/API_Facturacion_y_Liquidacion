# Despliegue local en Floci

Desde Ubuntu WSL2, usar Bash, Python 3, OpenSSL, AWS CLI y kubectl. Para el clúster reconstruido `equipo7-liquidacion-recon`, indicar el directorio privado con su `kubeconfig` y `credenciales.json`. El script comprueba contexto, endpoint local, identidad IAM y nodo amd64. El perfil `original` sigue disponible para el clúster anterior si se recupera.

Tomar del resumen de CI en `main` la referencia completa al **manifiesto linux/amd64** publicado en GHCR y usarla también en EC2. Con `DIGEST_GHCR` y `DIRECTORIO_PRIVADO_RECON` ya definidos:

```bash
export FLOCI_PROFILE=recon FLOCI_ACCESS_DIR="$DIRECTORIO_PRIVADO_RECON"
export API_IMAGE="$DIGEST_GHCR"
bash scripts/desplegar-kubernetes.sh --dry-run
# Aplicar únicamente en una ventana autorizada.
bash scripts/desplegar-kubernetes.sh --apply-local
```

El script usa el namespace `voltrix-equipo7`, espera PostgreSQL y verifica dos réplicas API disponibles. El dry-run valida por servidor y, si aún no existe el namespace, valida sus objetos por cliente. Si GHCR requiere autenticación de lectura, provisionarla previamente de forma privada en el namespace.

Si K3s queda inaccesible después de reiniciar Docker, consultar [recuperación del nodo](../evidencia/avance3/integracion-floci/recuperacion-e-integracion.md). La prueba de integración real desde Floci se realizó con el digest definitivo y quedó registrada en esa misma evidencia.

### Configuraciones

- **Local aislado.** El script renderiza ambas URLs vacías a partir de `k8s/configmap.yaml`. Usar esta ruta para la operación local y comprobar `/health` y `GET /` por pod.
- **Integración real autorizada.** Aplicar `k8s/configmap.yaml` directamente solo en el contexto, namespace y ventana acordados. Contiene Reportes `http://3.139.135.2:8080` y Mantenimiento `http://54.196.217.78:8080`. Reiniciar únicamente el Deployment de la API para que lea las variables.
- **Simulador.** Aplicar `k8s/simulador.yaml` tras crear el ConfigMap `simulador-codigo`. Cambiar temporalmente las dos URLs a `http://simulador:9090`. Para recuperar el perfil aislado, ejecutar el script y reiniciar la API si el Deployment quedó con el mismo template.

### Secret de PostgreSQL

`secret.yaml.example` ilustra el formato con un valor ficticio. El script reutiliza el Secret actual y comprueba que contiene `DB_PASSWORD` sin mostrarla. En una instalación nueva y sin recursos de base detectados, genera 24 bytes aleatorios en hexadecimal y elimina el salto de línea antes de entregar el valor por stdin a kubectl. El Secret se crea sin archivo intermedio, sin actualizar uno existente y sin imprimir su valor. Si faltara el Secret de una instalación con recursos de base o PVC, primero debe recuperarse la credencial original. Una contraseña recién generada no cambia la contraseña interna de una base ya inicializada.

### Imagen de la API y arranque

El script exige `API_IMAGE` por digest, sustituye la imagen del manifiesto base y conserva `IfNotPresent`. Verificar `imageID`, versión 1.2.0 y SHA con `GET /`. Flyway coordina el arranque de las réplicas mediante el bloqueo de PostgreSQL y conserva el historial de migraciones.

### Almacenamiento

El PostgreSQL operativo usa un PVC local Bound y un PV Retain. El manifiesto base conserva una base efímera para instalaciones aisladas. [Evidencia de la migración](../evidencia/avance3/cierre-infra/persistencia.txt)

### Verificación temporal de fase 8

`VALIDATION_NAMESPACE=voltrix-equipo7-validacion bash scripts/desplegar-kubernetes.sh --apply-local` activa el destino temporal exacto. Antes de usarlo, confirmar que el namespace no existe o pertenece a esta prueba y que hay recursos disponibles. El script rechaza otros nombres y requiere la etiqueta de propiedad si el namespace existe. Este procedimiento corresponde al entorno temporal. El script conserva el selector del Service cuando detecta PostgreSQL persistente en el entorno operativo.

Los manifiestos bajo [validacion/](validacion/) solo corresponden a la prueba. El PV está preasignado al PVC temporal y requiere sustituir __NODE_HOSTNAME__, disponer de la ruta exclusiva del nodo y verificar permisos. Revisar [la prueba de persistencia](../evidencia/avance3/informes-tecnicos/08-2-persistencia-kubernetes.md) para el montaje, la verificación de datos y la limpieza de Retain. El [RBAC temporal](../evidencia/avance3/informes-tecnicos/08-3-iam-rbac.md) no cambia IAM ni el usuario administrador.

## PostgreSQL operativo persistente

El Service `liquidacion-db` selecciona `app=liquidacion-db-persistente`. El Deployment [postgres-operativo.yaml](postgres-operativo.yaml) monta `voltrix-operativo-postgres` en `/var/lib/postgresql/data`. El PV local es RWO, de 2 GiB, con política `Retain`, y reside dentro del volumen Docker de K3s. El Deployment original permanece fuera del selector.

Para reproducir una migración, adaptar [la plantilla PV/PVC](validacion/persistencia.yaml.in) al namespace `voltrix-equipo7`, nombre `voltrix-operativo-postgres`, ruta `/var/lib/rancher/k3s/voltrix-operativo-postgres` y hostname del nodo existente. Crear la ruta solo para una instalación nueva. Antes de cambiar el selector, verificar un dump privado con catálogo y SHA256 y restaurarlo en el PostgreSQL candidato. Pausar temporalmente la API, tomar y verificar un dump final, restaurarlo y comparar el número de filas y la huella de los datos. Cambiar el selector únicamente tras esa comparación, volver a dos réplicas y comprobar salud. Conservar origen y respaldos hasta acordar la retirada. Una reversión posterior requiere conciliar las escrituras que ya hayan llegado al volumen nuevo.

## Acceso de observación

El kubeconfig EKS emulado usa `aws eks get-token` y el webhook de Floci. Tras el reinicio, Floci devolvió la identidad raíz para la clave anterior y dejó de reconocer tanto el usuario como el registro EKS del clúster existente. La recuperación IAM queda condicionada a restaurar metadatos del emulador o disponer de un mecanismo de asociación al K3s existente.

Mientras tanto, la ServiceAccount `observador-voltrix` tiene permisos RBAC de lectura de pods, logs y Deployments exclusivamente en `voltrix-equipo7`. Emitir un token temporal mediante la API Kubernetes desde un contexto administrativo autorizado y conservarlo fuera del repositorio. La operación permitida y la denegada se comprobaron con ese token. [Evidencia RBAC](../evidencia/avance3/cierre-infra/acceso-rbac.txt)
