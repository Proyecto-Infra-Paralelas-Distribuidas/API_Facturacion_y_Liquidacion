# Fase 0. Verificación del entorno

Registro del 2026-12-04T22:06:10-05:00, hora de Bogotá. Rama `avance-3-infraestructura`, referencia `2476dec`.

## Objetivo y estado inicial

Recuperar el entorno existente y confirmar el destino de las operaciones. Ubuntu WSL2 estaba conectado a Docker Desktop, con Floci, el nodo K3s y el registro emulado en ejecución. El checkout de Windows estaba disponible en `/mnt/c/Users/manue/Downloads/IPYD/API_Facturacion_y_Liquidacion`. El estado inicial coincidía con la auditoría anterior.

## Actividades, comandos y pruebas

| Comprobación | Procedimiento | Resultado esperado y obtenido |
|---|---|---|
| Ubicación y rama | `pwd`, `git branch --show-current`, `git rev-parse --short HEAD` | Ruta autorizada, rama correcta y commit 2476dec. |
| Trabajo anterior | `git status --short`, `git diff`, `git diff --cached` | Cambios previos en .gitignore y lockfile, sin cambios preparados. Evidencia sin seguimiento. El diff mostraba solo tres líneas nuevas en .gitignore y dos hashes en el lockfile. |
| Herramientas | `uname -r`, `docker info`, `docker version`, `docker compose version`, `terraform version`, `aws --version`, `kubectl version`, `git --version` | WSL2 y Docker Desktop. Docker 28.3.3, Compose 2.39.2, Terraform 1.17.3, AWS CLI 2.43.3, kubectl 1.34.1 y Git 2.43.0. |
| Recursos | `df -h . /`, `free -m`, `docker ps --filter name=floci` | Disco C con 48 GiB libres al inicio, WSL con 6.192 MiB disponibles de 7.757 MiB y 2.048 MiB de swap. Floci saludable. |
| Identidad | `aws --endpoint-url http://localhost:4566 sts get-caller-identity` | Cuenta 000000000000 y usuario equipo7-kubectl. Se verificaron ambos antes de continuar. |
| Destino Kubernetes | `aws --endpoint-url http://localhost:4566 eks describe-cluster`, `kubectl config current-context`, `kubectl --context equipo7-floci get nodes` | ACTIVE, contexto equipo7-floci, servidor TLS en localhost:6500, K3s 1.34.1+k3s1 y nodo Ready. El EKS emulado declara 1.29. |

## Problemas, decisiones y límites

Las credenciales emuladas y las variables del endpoint se cargaron en el proceso de WSL. Se descartaron las variables de perfil y token heredadas. No se alteró la configuración permanente de AWS ni Kubernetes. Queda pendiente validar mínimo privilegio. El puerto de K3s figura publicado por Docker en todas las interfaces, aunque el kubeconfig emplea localhost. El acceso a AWS real se mantiene fuera de alcance.

## Archivos y evidencias

Se agregaron este informe y [el registro de comandos y salidas](../floci-eks/fase-00-entorno-2026-12-04.txt). Revertir los documentos creados solo requiere retirar esos archivos nuevos. Los cambios rastreados previos totalizaban 2 archivos y 5 inserciones. El estado corto sigue mostrando `.gitignore` y `infra/floci-eks/.terraform.lock.hcl` modificados y `evidencia/` sin seguimiento.

## Requisito académico y siguiente paso

La verificación acredita el entorno operativo de Floci y delimita el clúster de la entrega. El paso siguiente autorizado en esta misma sesión fue diagnosticar y validar PostgreSQL.

## Resumen para ChatGPT

Se recibió autorización para las fases 0 y 1. Se comparó el checkout con la auditoría, se verificaron herramientas y recursos en WSL2 y se consultaron STS, EKS y Kubernetes locales. Se confirmó el destino por identidad, contexto y endpoint. La fase 0 solo agregó evidencia e informe. La validación de PostgreSQL se documenta en la fase 1.
