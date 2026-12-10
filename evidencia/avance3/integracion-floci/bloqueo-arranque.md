# Integración real desde Floci. Ejecución bloqueada

- Clúster existente: equipo7-liquidacion-recon. Contexto: equipo7-floci-recon. Endpoint local: https://localhost:6501.
- La consulta inicial al API de Kubernetes recibió conexión rechazada. Floci y el contenedor K3s reconstruido estaban detenidos. Se iniciaron ambos contenedores existentes, sin recrearlos.
- Kubernetes respondió temporalmente ServiceUnavailable. La siguiente consulta falló con EOF y conexión rechazada. El contenedor K3s terminó con código 1 y OOMKilled=false. Floci quedó activo.
- Mensaje fatal de K3s registrado el 2026-12-09 a las 01:59:27 UTC (8 de diciembre, 20:59:27 en Bogotá): `Failed to start networking: unable to initialize network policy controller: error getting node subnet: failed to find interface with specified node ip`.
- El volumen Docker del nodo sigue asociado a /var/lib/rancher/k3s. El fallo ocurrió antes de actualizar Kubernetes. No se modificaron ConfigMap, Deployment, Secret ni recursos de datos.
- Quedaron pendientes la disponibilidad de los pods y sus métricas, las dos generaciones, la consulta, la comparación con EC2 y los Request IDs de los proveedores. No se enviaron llamadas a los proveedores desde esta ejecución.
