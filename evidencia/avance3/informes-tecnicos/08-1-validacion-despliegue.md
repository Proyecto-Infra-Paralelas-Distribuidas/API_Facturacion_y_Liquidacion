# 08-1. Despliegue real aislado

2026-12-04T23:23:14-05:00. Ubuntu WSL2, rama avance-3-infraestructura, commit 2476dec.

## Objetivo y método

Validar el script desde un namespace inicialmente ausente. Se agregó VALIDATION_NAMESPACE, que acepta solo voltrix-equipo7-validacion. Reutilizarlo exige etiqueta voltrix-phase=fase8. Se conservan las comprobaciones de contexto, host, identidad y arquitectura. Se rechazó default antes de efectuar operaciones. Las comprobaciones de EndpointSlice tienen reintentos acotados.

## Resultado y límites

`VALIDATION_NAMESPACE=voltrix-equipo7-validacion bash scripts/desplegar-kubernetes.sh --apply-local` creó Namespace, Secret nuevo, ConfigMap aislado, Deployments y Services. El primer pase tardó **108 s** y el segundo **57 s**, ambos con salida 0. El segundo conservó la versión y UID del Secret, el UID de PostgreSQL y la fila ficticia 801. Las dos réplicas estuvieron listas y respondieron health con JDBC. Reinicios cero para API y DB en este arranque, alrededor de 146 MiB y 142 MiB para API y 42 MiB para PostgreSQL. Imagen por digest amd64 del commit 2476dec. La primera réplica inicializó el esquema antes de solicitar la segunda. Esto mitiga la carrera en esta ruta y no corrige la inicialización concurrente de Java.

Se modificó scripts/desplegar-kubernetes.sh y la guía. La reversión operativa consiste en retirar únicamente el stack temporal tras completar las otras pruebas. La aplicación sobre voltrix-equipo7 permanece pendiente. [Comandos, rollout y métricas](../kubernetes/fase-08-despliegue-2026-12-04.txt)
