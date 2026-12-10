Publicación y despliegue definitivo de la imagen en Floci

GitHub Actions: https://github.com/Proyecto-Infra-Paralelas-Distribuidas/API_Facturacion_y_Liquidacion/actions/runs/48167405743
Resultado: success. Maven aprobado y publicación GHCR aprobada.
SHA main: 3a7cf1a01f15f361903d07e3f11a188b005d79ed
Versión: 1.2.0. Plataforma: linux/amd64.
Manifiesto confirmado por Actions y GHCR: ghcr.io/proyecto-infra-paralelas-distribuidas/facturacion-liquidacion@sha256:79400854716a14400720bbe20cc4a45147acab870f949936e23e942b167c84e6

Verificación del clúster reconstruido antes de habilitar proveedores. Las huellas de PostgreSQL se compararon antes y después de cambiar solamente la imagen de la API.
Huella posterior de PostgreSQL: 6511e5d4c67ce81f0420cda3f14442c776eba5358500d476956cc13272bf0196
liquidacion-api   2/2     2            2           82m
liquidacion-db    1/1     1            1           82m
{"estado":"disponible","baseDatos":"ok","version":"1.2.0","tiempoActivoSeg":34}
200
1.2.0 3a7cf1a01f15f361903d07e3f11a188b005d79ed
{"estado":"disponible","baseDatos":"ok","version":"1.2.0","tiempoActivoSeg":65}
200
1.2.0 3a7cf1a01f15f361903d07e3f11a188b005d79ed
Dependencias externas desactivadas. Dos réplicas listas, sin reinicios ni OOMKilled.
