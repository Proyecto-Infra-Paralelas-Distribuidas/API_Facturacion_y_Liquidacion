# 08-3. IAM y RBAC temporal

2026-12-04T23:23:14-05:00. Ubuntu WSL2, rama avance-3-infraestructura, commit 2476dec.

## Objetivo y método

El administrador original conserva system:masters. Se aplicó k8s/validacion/rbac.yaml en el namespace etiquetado de fase 8. Se separó observación de Pods, logs y Deployments de la capacidad de escalar únicamente liquidacion-api. No se concedió una identidad administrativa de prueba. El aprovisionamiento del propio laboratorio lo realizó la identidad autorizada actual.

## Resultados y límites

`kubectl auth can-i --as=...` permitió las consultas de observación y escalar solo la API por subrecurso. Rechazó acceder a Secrets, escalar PostgreSQL, listar Pods del namespace operativo y crear ClusterRoleBindings. Hubo consultas reales de Pods, Deployments y logs por impersonación. También se emitió un token temporal de observación que se pasó al kubeconfig por stdin. Whoami confirmó la identidad propia de la ServiceAccount. Listar pods funcionó y el servidor devolvió Forbidden al pedir el Secret. El token no se registró ni persistió.

La impersonación prueba autorización; la segunda vía comprobó autenticación con la ServiceAccount. IAM sigue sin aplicar políticas en Floci; activarlas requiere configuración y posiblemente reinicio, una prueba aislada futura. Retirar el namespace elimina roles, bindings e identidades creados allí. [Matriz de decisiones RBAC](../kubernetes/fase-08-rbac-2026-12-04.txt)
