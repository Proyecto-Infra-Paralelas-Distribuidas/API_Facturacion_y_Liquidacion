# Fase 5. Terraform, infraestructura como código e IAM

Registro del 2026-12-04T22:50:21-05:00, hora de Bogotá. Rama `avance-3-infraestructura`, commit `2476dec`. Ubuntu WSL2 y Docker Desktop.

## Objetivo y estado inicial

Auditar Floci y EC2, validar Terraform y delimitar qué parte está probada. Se verificaron Terraform 1.17.3 y AWS CLI 2.43.3, el contexto equipo7-floci, la cuenta emulada 000000000000, el usuario equipo7-kubectl, el nodo Ready, API 2/2 y PostgreSQL 1/1. Ambos pods devolvieron HTTP 200. Todas las llamadas AWS CLI de auditoría usaron explícitamente el endpoint http://localhost:4566. El proceso de autenticación de kubectl heredó la misma variable de endpoint. [Inicio](../terraform/fase-05-inicial-2026-12-04.txt)

## Floci. Configuración, estado e idempotencia

`infra/floci-eks` fija Terraform >= 1.5, AWS ~> 5.0 y Null ~> 3.2. El lockfile selecciona AWS 5.100.0 y Null 3.3.2. El diff previo del lockfile añade dos hashes h1 instalados en el flujo WSL2, sin cambio de versiones. El proveedor está en us-east-1, usa credenciales ficticias test/test, omite descubrimiento por metadata y verificación de cuenta y configura IAM, STS y EKS en el emulador. No hay fuentes de datos ni backend remoto declarados. `floci_endpoint` y `cluster_name` son variables con valores locales por defecto. El output `cluster` solo devuelve el nombre configurado.

| Recurso | Tipo de gestión | Resultado |
|---|---|---|
| aws_iam_role.cluster | Terraform AWS nativo | Estado y API IAM concuerdan. ARN arn:aws:iam::000000000000:role/equipo7-liquidacion-role. |
| null_resource.cluster | Terraform almacena la identidad del recurso auxiliar y los triggers nombre, endpoint y ARN de rol | Estado presente. Referenciar el ARN obliga a crear el rol antes del comando. |
| equipo7-liquidacion | EKS emulado gestionado indirectamente por AWS CLI | DescribeCluster confirmó ACTIVE, región us-east-1, ARN emulado y el rol previsto. URL Kubernetes https://localhost:6500. |

`local-exec` llama a `create-cluster` con `vpc-config.json` vacío y luego a `eks wait cluster-active`. El provisioner de destrucción llama a `delete-cluster` usando los triggers anteriores y continúa si falla. Esto puede dejar un clúster huérfano tras una eliminación fallida del provisioner. Si la creación llega a AWS CLI y falla posteriormente la espera, un nuevo intento puede encontrar un clúster ya existente. Cambiar triggers altera el ciclo de vida. Un cambio en vpc-config.json queda fuera de los triggers.

El plan contra Floci terminó con **salida 0, sin cambios**, sin emitir plan binario y con el archivo de estado idéntico antes y después. El plan nativo refresca el rol, pero solo conoce el recurso auxiliar para EKS. Puede declarar cero cambios aunque falte el clúster emulado. La verificación independiente DescribeCluster es necesaria. [Estado y validación](../terraform/fase-05-floci-2026-12-04.txt) · [Plan local y esquema del proveedor](../terraform/fase-05-plan-floci-2026-12-04.txt)

El esquema del proveedor instalado AWS 5.100.0 exige un bloque vpc_config y subnet_ids para aws_eks_cluster. El clúster actual devuelve subredes vacías y vpcId vacío. Floci 2.6.0 responde a DescribeCluster sobre la creación vía CLI. La compatibilidad de creación, lectura, drift, importación y borrado mediante el recurso nativo con una red válida sigue pendiente de una prueba aislada. Se conservó null_resource. [Proveedor AWS 5.100.0](https://registry.terraform.io/providers/hashicorp/aws/5.100.0/docs/resources/eks_cluster) · [Versión de Floci](https://github.com/floci-io/floci/releases/tag/2.6.0)

### Reconciliación propuesta si se pierde el estado de Floci

1. Conservar el tfstate original con permisos privados fuera de evidencias y guardar un respaldo de datos si el workload aún es accesible. Verificar si cambió el contenedor, qué volúmenes sobreviven y qué devuelve DescribeCluster/GetRole en localhost.
2. Distinguir clúster ausente, clúster superviviente con rol ausente e incompatibilidad de identidad. Comparar nombre, ARN, endpoint y recursos del namespace antes de decidir.
3. Probar primero en un emulador aislado la recuperación desde cero y restauración de datos. Para el entorno activo, solicitar autorización específica antes de cualquier recuperación del rol, adopción o reconciliación de estado. Un plan verde por sí solo no justifica un apply ni un reemplazo.

## IAM, RBAC y acceso reproducible

STS confirmó identidad, y la confianza del rol autoriza únicamente sts:AssumeRole al servicio eks.amazonaws.com. El rol y el usuario no muestran políticas administradas adjuntas, inline ni límites de permisos. El usuario tampoco pertenece a grupos IAM. El arranque del contenedor confirma policy enforcement disabled. Pod Identity no se inyecta con el endpoint HTTP actual. Estos resultados describen el emulador vigente. [Inventario IAM y comprobaciones RBAC](../terraform/fase-05-iam-2026-12-04.txt) · [Enforcement e identidad Kubernetes](../terraform/fase-05-acceso-2026-12-04.txt)

Kubernetes identifica el usuario como floci:aws-iam, dentro de system:masters y system:authenticated. Se permitió consultar pods, logs y métricas, parchear Deployments y su subrecurso scale, eliminar pods, leer Secrets, listar pods en kube-system y crear ClusterRoleBindings. El acceso actual excede el alcance del equipo. Añadir un RoleBinding de namespace por sí solo no elimina el acceso que ya concede system:masters.

| Identidad propuesta | Alcance de permisos por verificar en un emulador aislado |
|---|---|
| Aprovisionador Floci | eks:CreateCluster y DescribeCluster para el clúster del equipo. IAM CreateRole/GetRole y lecturas requeridas por el proveedor sobre su rol. iam:PassRole solo para ese ARN y condicionado al servicio eks.amazonaws.com. Ajustar las operaciones auxiliares tras pruebas con enforcement. Separar DeleteCluster y DeleteRole como permisos explícitos para un flujo de mantenimiento autorizado. |
| Usuario de despliegue | DescribeCluster para bootstrap. Para kubectl, prueba de identidad firmada de STS y un mapeo Kubernetes a un grupo dedicado sin system:masters. |
| Roles de namespace | Separar observación de pods, logs, eventos, Services, EndpointSlices y pods de metrics.k8s.io, de gestión de Deployment y scale. Permitir cambios de ConfigMap/Service necesarios y limitar operaciones sobre Secrets al bootstrap autorizado. Crear pods o cambiar plantillas puede dar acceso indirecto a Secrets del namespace. Para métricas de nodos se necesita un permiso de nivel clúster separado y limitado. |
| Administración de acceso | Probar por separado un caso autorizado en voltrix-equipo7 y rechazos en otro namespace, para Secrets ajenos y para ClusterRoleBindings. Validar compatibilidad del mapeo en Floci antes de cambiar enforcement o restringir el acceso activo. |

El kubeconfig y las credenciales locales pertenecen a manuela y están en modo 600. El contexto dedicado contiene el namespace y usa aws eks get-token como exec. El exec no lleva un endpoint explícito, de modo que la envoltura WSL debe fijar AWS_ENDPOINT_URL. La creación del usuario y su credencial, el aprovisionamiento del archivo privado y el bootstrap del kubeconfig siguen siendo manuales. La automatización propuesta primero verifica identidad, endpoint, propietario y permisos, reutiliza archivos válidos y, si falta kubeconfig, genera un candidato con update-kubeconfig usando un archivo temporal privado y endpoint explícito, alias equipo7-floci y validación de host y contexto. Si falta el usuario o la credencial, debe detenerse para un alta autorizada. No debe editar ~/.kube/config, sobrescribir archivos existentes ni rotar claves de oficio.

## EC2. Auditoría local

| Componente | Diseño encontrado y límite de la revisión |
|---|---|
| Región, red y sistema | us-east-1 por defecto, parámetro público SSM para Amazon Linux 2023 x86_64, VPC por defecto, subred implícita, t3.micro por defecto y IPv4 pública. La AMI más reciente es una referencia móvil. La memoria esperada por diseño es 1 GiB, pendiente de confirmar en la instancia real. |
| Ingress, salida y SSH | TCP 8080 para la API pública y 22 limitado al valor ssh_cidr, con salida IPv4 abierta. El ejemplo usa un /32 de documentación. No hay validación de que la variable real sea /32. key_name se refiere a un par EC2 preexistente. El acceso individual solicitado y el usuario manuela requieren configuración del compañero. PostgreSQL no publica 5432. |
| Disco, red Docker y base | EBS raíz gp3 de 12 GiB, sin política de cifrado o retención explícita en el código. Compose usa red por defecto y pgdata, por lo que el dato sobrevive al reemplazo del contenedor si permanece el volumen. La sustitución de la instancia puede perder el volumen Docker que reside en el disco raíz. |
| Bootstrap | La plantilla y la variante de consola instalan Docker con dnf, Compose x86_64 v2.29.7 y swap de 1 GiB por defecto. API 400 MiB, base 256 MiB y Watchtower 64 MiB. Los tres usan unless-stopped. PostgreSQL limita shared_buffers y conexiones, y la API espera su healthcheck. La plantilla no verifica checksum del binario Compose y usa referencias de imagen mutables. |
| Actualización | actualizar.sh respalda .env, edita imagen y URLs, descarga y usa compose up -d. El comando evalúa el proyecto, por lo que no garantiza por sí solo tocar únicamente la API. Los valores por defecto aún incluyen URLs históricas y el bucle health puede terminar sin devolver un fallo explícito. No se ejecutó. |
| Evidencias y sobrecarga | evidencia.sh muestra memoria, invoca generación, consulta resultados y obtiene X-Request-Id/logs. Aún carga líneas de .env como shell, utiliza un temporal fijo y no acota plantas en el payload. La prueba puede escribir o reemplazar liquidaciones. La API declara /health y manejo 429/503 en código, pendiente de comprobación operativa en EC2. Se necesitan registros del proveedor o captura de tráfico para el consumo real. |

### Riesgos y decisiones pendientes de EC2

1. El secreto sensitive se interpola en user_data, lo que lo expone al mecanismo de entrega de bootstrap. Hay que tratar el estado y cualquier plan como sensibles, aun cuando Terraform oculte el valor en consola. La plantilla escribe .env y luego aplica modo 600. Se recomienda mover el secreto fuera de user_data y quitar trazas de los pasos sensibles antes de una futura aplicación. Evitar imprimir configuración Compose expandida o inspect con entorno en evidencias. [Consideraciones de metadatos y user data de EC2](https://docs.aws.amazon.com/AWSEC2/latest/UserGuide/ec2-instance-metadata.html)
2. `user_data_replace_on_change = true` puede reemplazar la instancia por cambios de imagen, contraseña o URLs suministrados en la plantilla. Antes de elegir Terraform o actualización en sitio, identificar el origen de la instancia, verificar volumen, respaldo restaurable y procedimiento de reversión. Las copias de .env requieren los mismos permisos que el original.
3. Watchtower monta docker.sock y usa una etiqueta mutable. Acordar si se conserva la actualización automática o se selecciona un digest aprobado con despliegue controlado y reversión. Validar primero la forma de recopilar evidencias y el tamaño de la prueba funcional.
4. Solicitar al compañero fecha de creación de la cuenta, plan, créditos vigentes, región, arquitectura y tipo de instancia, AMI, tamaño/cifrado y ciclo de vida de EBS, tipo de IPv4, VPC/subred, reglas efectivas, método de creación, inventario y titularidad del estado si existe. Solicitar un diagnóstico o evidencia redactada, sin credenciales ni tfstate completo. Aplazar cambios de tipo, red, exposición, importación/adopción, respaldo/rotación y actualización hasta conocer el entorno. La elegibilidad y los costos de cómputo, EBS e IPv4 están pendientes de validación en esa cuenta. [Información oficial de AWS sobre Free Tier](https://docs.aws.amazon.com/awsaccountbilling/latest/aboutv2/free-tier.html)

## Validaciones, cambios y reversión

- Floci. `terraform fmt -check -diff`, `validate`, `providers`, `state list`, `output -raw cluster`, consultas IAM/EKS y plan emulado con endpoints previamente verificados. No se modificó el estado ni se creó un plan binario.
- EC2. Se copió la configuración a un directorio temporal y se ejecutó `terraform init -backend=false -plugin-dir=...` con el proveedor AWS 5.100.0 ya instalado. `providers` y `validate` pasaron. Se ejecutó `bash -n` en los tres scripts y en la plantilla renderizada con valores ficticios, sin ejecutar el bootstrap. El lock generado en la copia solo cubría linux_amd64. El repositorio de EC2 carece de lockfile, por lo que aún falta acordar cómo fijar la resolución de proveedores para otros entornos. [Validación EC2](../terraform/fase-05-ec2-validacion-2026-12-04.txt) · [Pruebas estáticas de seguridad](../terraform/fase-05-ec2-seguridad-2026-12-04.txt)
- El primer fmt detectó sangría de HCL en main.tf de EC2. Se corrigió únicamente formato y se repitió el check. El formateador no acepta el sufijo .tfvars.example directamente, por lo que se formateó por stdin. El ejemplo usa URLs vacías y contraseña claramente ficticia. Se añadieron exclusiones de claves SSH locales a .gitignore. Se conservó el lockfile de Floci y el estado existente.
- Los cambios de esta fase se limitan a formato, ejemplo EC2, .gitignore, informes y evidencias. Para revertirlos, deshacer solo estos cambios de archivos y preservar el trabajo de las fases anteriores. La configuración que determina identidad y ciclo de vida se mantuvo. Git conserva el diff previo de Kubernetes y Floci y las adiciones de fase 5, sin cambios preparados. [Estado de Git](../terraform/fase-05-git-2026-12-04.txt)
- Al cierre la API 2/2 y PostgreSQL 1/1 conservaron sus pods y UID. Los checks devolvieron HTTP 200 por réplica y las URLs externas siguieron vacías. [Estado final](../terraform/fase-05-final-2026-12-04.txt)

## Matriz académica

| Requisito | Archivo o recurso | Evidencia | Estado | Acción pendiente |
|---|---|---|---|---|
| Clúster EKS emulado reproducible | infra/floci-eks | Terraform state, plan y DescribeCluster | Verificado localmente para el clúster actual | Probar reconstrucción y reconciliación en aislamiento |
| IAM de mínimo privilegio | Rol EKS e identidad Kubernetes | Inventario IAM, enforcement y can-i | Diseñado, no aplicado | Separar identidades y probar autorizaciones y rechazos |
| Operación Kubernetes | Deployments, Services y EndpointSlices | Lecturas inicial y final, health | Verificado mediante ejecución real local | Persistencia y carrera SQL siguen pendientes |
| EC2 reproducible | Terraform, AMI, SG, user_data y Compose | Validate y render ficticio | Validado estáticamente | Confirmar la instancia real y acordar manejo de secretos y actualización |
| Red interna, swap, límites, restart y volumen | Compose en user_data | Análisis estático | Validado estáticamente | Probar recursos efectivos, memoria, puertos y respaldo en EC2 |
| Salud, sobrecarga, consumo y registros | API y evidencia.sh | Código y procedimiento | Pendiente de acceso AWS real | Prueba autorizada y acotada, con logs del proveedor |

## Resumen para ChatGPT

La fase 5 validó Terraform y comparó estado con Floci activo. Terraform administra un rol y un null_resource, mientras el clúster se crea por CLI. Plan local salida 0 y state idéntico. DescribeCluster confirmó ACTIVE independientemente del plan. IAM no aplica políticas y el usuario de kubectl se presenta como system:masters, por lo que mínimo privilegio queda pendiente. EC2 pasó validación aislada y sintaxis. Se identificaron el riesgo de reemplazo por user_data, la contraseña interpolada y la necesidad de preservar pgdata. Se modificaron solo formato, ejemplo sin URLs externas e ignorados para material SSH, además de informes. API y PostgreSQL conservan su estado. AWS real, fase 6 y cambios de infraestructura requieren autorización.
