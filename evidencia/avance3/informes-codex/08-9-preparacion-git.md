# 08-9. Preparación de integración Git

2026-12-04T23:23:14-05:00. Ubuntu WSL2, rama avance-3-infraestructura, commit 2476dec.

## Verificación y clasificación

Se revisaron git status, diff --stat, diff --check, ls-files, archivos sin seguimiento, reglas ignore, lockfiles y archivos shell. La rama sigue avance-3-infraestructura y el commit 2476dec. No se prepararon archivos. Se invocan los scripts con bash, sin depender del bit ejecutable de NTFS. La verificación final comprueba LF y sintaxis. Los dos hashes h1 adicionales de Floci se preservan y no cambian las versiones de proveedores.

| Commit sugerido | Archivos y clase | Motivo, dependencia y validación |
|---|---|---|
| infra: aislar configuración y automatizar Kubernetes | k8s/, scripts/desplegar-kubernetes.sh, scripts/verificar-floci.sh, lockfile Floci | Preparación, prueba temporal, IAM/RBAC y diagnóstico. Ejecución aislada y validación Terraform. |
| ci: separar validación y publicación GHCR | .github/workflows/deploy.yml, .dockerignore | Depende de backend compilable. YAML local, 19 pruebas, build y smoke. |
| infra: preparar actualización y recuperación EC2 | infra/ec2/, .env.example, .gitignore | Requiere revisión del responsable para AWS. Bash/Compose/TF y restauración ficticia. |
| docs: consolidar pruebas y reproducibilidad | README.md, evidencia/avance3/, scripts/auditar-evidencias.py | Incorporar tras revisión de secretos y referencias. Índice y matriz completa. |

Generados fuera de Git: target, estado, .terraform, planes. Material sensible fuera de Git: .env real, credenciales, llaves, kubeconfig y respaldos. Revisar cada ruta explícitamente antes de preparar cualquier commit. Evitar agregar todo evidencia/ sin revisar los resultados publicados y sus destinatarios.

## Integración pendiente y reversión

Coordinar la cabeza real de backend con Persona 1 antes de abrir o combinar cambios. Revisar potenciales conflictos en README, POM/versión, Dockerfile y workflow, parámetros de despliegue y cambios de schema.sql. Validar verify, arranque simultáneo sobre base desechable, Compose y Kubernetes sobre el commit combinado. Con autorización publicar un candidato, registrar digest amd64 y seleccionar el mismo para EC2 y Floci. No se consultó ni cambió la rama de Persona 1. No hay operación Git que revertir; puede retirarse este informe sin afectar código.
