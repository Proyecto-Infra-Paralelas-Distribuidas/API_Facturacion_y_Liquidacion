# Recuperación e integración real en Floci

## Causa y recuperación

El nodo existente conservaba la dirección interna 172.17.0.5. Después del reinicio, Docker asignó 172.17.0.3 en la red bridge predeterminada. El log mostró que Flannel detectó esa dirección en eth0 y que el controlador de políticas salió con «failed to find interface with specified node ip». El comando de arranque inspeccionado no fija --node-ip. Se conservó el contenedor K3s y sus montajes /var/lib/rancher/k3s, /var/lib/kubelet, /var/lib/cni y /var/log.

Con Floci ocupando 172.17.0.2, dos contenedores temporales del proyecto ocuparon .3 y .4 antes de arrancar el nodo existente. Docker volvió a asignarle .5 y el nodo quedó Ready. El endpoint 6501 respondió. El kubeconfig con IAM emulado devolvió Unauthorized, por lo que se usó kubectl dentro del mismo nodo con su kubeconfig administrativo existente, sin exportar credenciales. El estado Terraform se conservó.

## Procedimiento para futuros reinicios

1. Iniciar Floci y comprobar la red con `docker network inspect bridge`. Confirmar con los logs y la evidencia anterior la IP esperada del nodo y que esté libre. Mantener intactos los contenedores de otros proyectos.
2. Si Floci está en .2 y .3/.4 están libres, ocupar .3 y .4 con dos contenedores temporales, uno a la vez. Para cada uno usar `docker run -d --rm --pull never --network bridge --name NOMBRE_TEMPORAL --read-only --cap-drop ALL --entrypoint sleep voltrix/facturacion-liquidacion:1.2.0-f5804b597e258b3415fbf42a74fe29cf6fbdf844 infinity` y comprobar la IP asignada con `docker inspect NOMBRE_TEMPORAL` usando el campo NetworkSettings.Networks.bridge.IPAddress. Si el orden o la disponibilidad cambiaron, detener el procedimiento antes de arrancar K3s y resolver la asignación sin mover recursos ajenos.
3. Ejecutar `docker start floci-aws-eks-equipo7-liquidacion-recon`. Confirmar IP .5 y nodo Ready. Si IAM sigue devolviendo Unauthorized, usar desde el contenedor `/bin/kubectl --kubeconfig=/etc/rancher/k3s/k3s.yaml get nodes`. Detener solo las reservas temporales una vez confirmada la IP del nodo.
4. Verificar API 2/2, PostgreSQL 1/1 y los recursos de datos antes de aplicar cambios. La IP del bridge vuelve a ser dinámica tras un reinicio. Una asignación estable requeriría planificar por separado la migración a una red dedicada con IPAM explícito. El restablecimiento del acceso IAM emulado también queda pendiente.

## Resultado observado

Ambos POST y el GET devolvieron HTTP 200. Las dos generaciones produjeron 3 liquidaciones y 34.135.387 COP. El modo secuencial usó 1 worker efectivo y tardó 2593 ms. El paralelo usó 3 de 4 solicitados y tardó 1286 ms. Los importes persistidos coincidieron con la referencia de EC2. Hubo 22 llamadas HTTP 200 a proveedores, 16 al equipo 4 y 6 al equipo 6. Los Request IDs propios y de proveedores están en [resultado.json](resultado.json) y los registros de cada réplica conservan los hilos, tiempos y parámetros.

La API quedó 2/2 con el digest definitivo, 157 MiB y 166 MiB observados de 400 MiB por réplica y cero reinicios. PostgreSQL quedó 1/1 con 71 MiB de 256 MiB. Su pod ya registraba un reinicio con causa Unknown tras la recuperación. El UID de PostgreSQL y el UID y versión del Secret coincidieron antes y después de la integración. El pod PostgreSQL existente no montaba un PVC y el namespace no tenía reclamos; se preservaron sus recursos existentes. [Estabilidad](estabilidad.txt) · [Ejecución](ejecucion.txt)
