# PostgreSQL en Floci. Propuesta de persistencia sin aplicar

## Estado observado

No aparecieron StorageClass, PV, PVC ni un Deployment de aprovisionamiento en el inventario. CoreDNS y Metrics Server estaban operativos. `k8s/db.yaml` no monta un volumen para `/var/lib/postgresql/data`; el pod activo utiliza almacenamiento efímero. Su reemplazo descartaría el directorio de datos actual. Se observó un volumen Docker nombrado `floci-aws-eks-equipo7-liquidacion` montado en `/var/lib/rancher/k3s`, además de volúmenes separados para kubelet, logs y CNI. Que el volumen nombrado exista hoy no demuestra su conservación por operaciones de eliminación de Floci. Tampoco convierte automáticamente el PostgreSQL actual en persistente. [Inventario del nodo](../kubernetes/fase-04-previo-2026-12-04.txt)

## Alternativas

| Opción | Compatibilidad, complejidad y reproducibilidad | Ciclo de vida y riesgo | Seguridad, limpieza y recuperación |
|---|---|---|---|
| PVC dinámico | Compatible si se demuestra un provisionador y una StorageClass funcionales. Requiere configuración adicional en este Floci y queda fuera de autorización. | Sobrevive al reemplazo de pod cuando el PVC sigue vinculado. El aprovisionamiento local conserva dependencia del nodo y de la ruta. Una política Delete puede borrar los datos al retirar el PVC. | Definir Retain si aplica, separar servicios, restringir permisos de almacenamiento y probar copia/restauración antes de retirar el PVC. |
| PV local estático y PVC | Viable en K3s de un nodo. Requiere ruta preparada, afinidad a hostname y un vínculo explícito. El manifiesto puede parametrizar hostname y ruta sin instalar un provisionador. | Sobrevive al reemplazo de pod con el mismo volumen y nodo. La recreación del nodo exige recuperar el volumen y ajustar afinidad. Destruir Floci puede perder tanto metadatos como datos. | Ruta exclusiva con permisos para Postgres, RWO y Retain. Limpiar solo tras respaldo probado y autorización. Recuperar con PVC/PV reconstituidos o desde respaldo externo. |
| Montaje local directo, por ejemplo hostPath | En Floci el host del pod es el nodo K3s dentro de Docker. La ruta debe existir allí o pertenecer a un volumen montado. Es simple, pero deja el acoplamiento a la ruta en el Deployment. | Sobrevive a un pod reemplazado si la ruta permanece. Se pierde si desaparece el nodo sin su volumen. Los errores de rutas pueden crear un directorio vacío o apuntar a datos ajenos. | Evitar rutas amplias del host. Verificar propietario, permisos y ruta antes de iniciar el motor. Retirar manualmente el directorio tras confirmar respaldo y autorización. |
| Efímero | Ya funciona y es reproducible para pruebas desechables. | El reemplazo de PostgreSQL puede perder todos los registros. El estado no sobrevive a destrucción del clúster. | Mantener las pruebas en datos desechables, evitar reemplazos con información útil y exportar antes de cualquier retiro. |

## Diseño recomendado

Para este entorno académico, PV estático de tipo `local` más PVC enlazado de forma explícita. Propuesta de recursos que aún requieren autorización y pruebas:

- PV `liquidacion-db-local`, 2 GiB declarados, modo `Filesystem`, acceso `ReadWriteOnce`, `persistentVolumeReclaimPolicy: Retain`, `storageClassName: ""`. Los 2 GiB describen la capacidad del PV. Un directorio simple no aporta una cuota por sí mismo.
- Ruta del PV `/var/lib/rancher/k3s/voltrix-equipo7/postgresql`, dentro del volumen nombrado observado. Preparar solo esa ruta, comprobar su mount y el UID/GID de la imagen, y vincular el PV por afinidad al valor real de `kubernetes.io/hostname`. Reservar el PV mediante claimRef al PVC del namespace.
- PVC `liquidacion-db-data`, namespace `voltrix-equipo7`, 2 GiB, RWO, clase vacía y `volumeName: liquidacion-db-local`. Montaje futuro en `/var/lib/postgresql/data`. Usar una sola instancia de PostgreSQL y estrategia Recreate para evitar procesos concurrentes sobre el mismo directorio.
- La garantía propuesta se limita al reemplazo de pod con el mismo almacenamiento. La recuperación tras recrear Floci requiere una copia fuera del ciclo de vida del nodo y restaurar también los objetos Kubernetes.

## Aplicación, validación y reversión propuestas

Primero autorizar una ventana de trabajo, verificar una copia lógica de PostgreSQL fuera del directorio del proyecto y probarla en una instalación aislada. Crear PV/PVC y verificar Bound. Para preservar la base original mientras se valida, levantar un Postgres temporal con el PVC y otro nombre, restaurar el respaldo y comparar esquema y conteos. Antes de cambiar la API a ese destino, coordinar la pausa de escrituras y una copia final. Validar autenticación, salud y recreación del pod de prueba. Mantener la base original durante la ventana permite volver al destino anterior si falla la prueba. Después de aceptar el cambio, acordar el retiro de recursos temporales y, tras verificar el respaldo y obtener autorización, la limpieza de datos. No se aplicó PV/PVC, no se creó una ruta de datos y no se migró información.
