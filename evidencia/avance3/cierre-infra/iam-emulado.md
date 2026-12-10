# Acceso IAM emulado

El contexto equipo7-floci-recon apunta a https://localhost:6501 y su entrada exec usa AWS CLI. K3s conserva un webhook de autenticación v1 dirigido al Floci local con el identificador y la fecha del clúster original. La clave emulada anterior resuelve como arn:aws:iam::000000000000:root en STS y kubectl devuelve Unauthorized.

En el endpoint local http://localhost:4566, DescribeCluster y ListAccessEntries devolvieron ResourceNotFoundException. GetUser devolvió NoSuchEntity para equipo7-kubectl-recon. No había ConfigMap aws-auth. La pérdida del registro del clúster impide administrar asociaciones IAM por las operaciones EKS del emulador en este caso. El resultado no demuestra que Floci carezca de soporte general para access entries. Sin un mecanismo de reimportación verificado para el K3s existente, volver a crear EKS excedería el alcance.

Se creó una ServiceAccount de observación mediante RBAC de Kubernetes. El token temporal identificó system:serviceaccount:voltrix-equipo7:observador-voltrix, pudo obtener el Deployment liquidacion-api y recibió Forbidden al consultar liquidacion-secret. Es una comprobación RBAC de Kubernetes. IAM emulado sigue pendiente.


## Verificación de Floci 2.6.0

El contenedor inspeccionado declara `FLOCI_VERSION=2.6.0` y monta un volumen en `/app/data`. Define `FLOCI_STORAGE_PERSISTENT_PATH=/app/data` y no tiene variables que seleccionen un modo global ni overrides IAM/EKS. La imagen oficial 2.6.0 selecciona `memory` cuando no se configura el modo. No se encontró `eks-clusters.json` en la raíz del volumen y la API local confirma que faltan el clúster y el usuario. Las subcarpetas `eks/keys`, `eks/registries` y `eks/webhook` existen, pero no sustituyen el registro. Esto explica la pérdida de metadatos tras el reinicio aun cuando sobrevivió el volumen de K3s. [Almacenamiento de Floci 2.6.0](https://github.com/floci-io/floci/blob/2.6.0/docs/configuration/storage.md)

La versión admite `memory`, `persistent`, `hybrid` (volcado asíncrono) y `wal` (journal). La adopción documentada se hace al iniciar Floci **a partir de un registro EKS persistido**. No se encontró una operación documentada para registrar solo el K3s huérfano. Activar persistencia ahora conserva registros futuros y no regenera los anteriores. Crear un clúster con el mismo nombre tampoco recupera las asociaciones previas. [Adopción EKS en 2.6.0](https://github.com/floci-io/floci/blob/2.6.0/docs/services/eks.md#clusters-survive-a-restart)

Además, el webhook de Floci 2.6.0 trata las identidades IAM humanas como administradoras por compatibilidad. Almacenar una asociación STANDARD o una política EKS de ámbito de namespace no aplica esos permisos en Kubernetes. La cuenta Kubernetes de observación existente se conserva y su acceso limitado es RBAC. [Alcance de autenticación y asociaciones](https://github.com/floci-io/floci/blob/2.6.0/docs/services/eks.md#access-entry-management)

### Aprovisionamiento para una futura ventana autorizada

1. Fijar Floci 2.6.0 por digest, seleccionar `FLOCI_STORAGE_MODE=persistent` **antes** de aprovisionar y montar un volumen estable en `FLOCI_STORAGE_PERSISTENT_PATH=/app/data`. Conservar respaldos privados separados para ese volumen, K3s y PostgreSQL.
2. En un entorno de validación independiente, usar exclusivamente el endpoint local y un estado Terraform nuevo. Revisar un plan guardado con las altas esperadas antes de aplicar. Para el flujo del proyecto, usar `infra/floci-eks` y su configuración local. Crear el usuario IAM emulado, guardar sus credenciales de forma privada y generar un kubeconfig dedicado por `aws --endpoint-url http://localhost:4566 eks update-kubeconfig --name NOMBRE --kubeconfig RUTA_PRIVADA`.
3. Comprobar `sts get-caller-identity`, `eks describe-cluster`, acceso Kubernetes y persistencia de EKS/IAM tras un reinicio controlado **del entorno de validación**. Mantener la cuenta RBAC de observación para mínimos privilegios en 2.6.0. Solicitar una versión o un mecanismo compatible con autorización humana granular antes de ofrecerla por IAM.
4. Si aparece un respaldo del registro original de **esa misma instancia** con IAM y EKS, evaluar una restauración soportada fuera de operación antes de reconectar el K3s existente. No se aplicó ninguna modificación al emulador, al clúster ni al estado Terraform en este diagnóstico.
