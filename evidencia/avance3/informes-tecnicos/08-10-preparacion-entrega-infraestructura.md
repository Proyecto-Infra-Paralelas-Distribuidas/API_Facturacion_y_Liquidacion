# Fase 8.10. Preparación de entrega de infraestructura

2026-12-04T23:32:35-05:00 · avance-3-infraestructura · HEAD 2476dec

## Estado y alcance

Git confirmó el estado acumulado, un único borrado rastreado (k8s/secret.yaml, sustituido por plantilla ficticia) y área de preparación vacía. Se revisaron branch, HEAD, status, diff --stat, diff --check, diff --cached, archivos nuevos e ignorados. Los archivos Java, pom.xml y Dockerfile están intactos. En Floci se observó nodo Ready, API 2/2 con dos endpoints y HTTP 200 por réplica, PostgreSQL 1/1 con UID dbae5b31-8d1e-4519-86eb-d6fbe53aabbc y URLs externas vacías. El namespace temporal estaba ausente. Se reutilizaron las validaciones previas, sin mutar el clúster.

## Seguridad y exclusiones

Se inspeccionaron candidatos por nombre, formato y patrones de claves, tokens, credenciales AWS, contraseñas, URLs firmadas, kubeconfig y rutas personales. Los tres literales candidatos corresponden a valores ficticios en .env.example, infra/ec2/terraform.tfvars.example y k8s/secret.yaml.example. La revisión heurística no garantiza ausencia absoluta de secretos. El informe personal de SSH quedó ignorado y se conserva localmente. En evidencia/avance3/terraform/fase-05-acceso-2026-12-04.txt se sustituyeron el propietario y la ruta nominativa, conservando el original en almacenamiento local privado fuera del repositorio. Se ajustaron índice y seguimiento.

Quedan fuera .env real, .terraform, tfstate, tfplan, tfvars reales, claves SSH, credenciales, kubeconfig, respaldos PostgreSQL, temporales y productos de construcción. El lockfile sí está propuesto. Los archivos prueba-persistencia.txt y health-navegador.png siguen ausentes. Los registros disponibles acreditan salud por HTTP, configuración y restauración aislada, y persistencia Kubernetes ante reemplazo de pod. No sustituyen la captura original ni documentan por sí solos aquel ciclo Compose down/up histórico.

## Propuesta definitiva

Ejecutar únicamente tras autorización. Entre preparación y commit, revisar la lista y el diff preparado. No se ejecutó ningún comando de escritura Git.

### A. Kubernetes, persistencia y automatización

Incluye configuración aislada, Namespace, ejemplo seguro de Secret, simulador, RBAC/PV/PVC temporales y script. Independiente de Java. Validaciones: dry-run, dos ejecuciones reales, JDBC, persistencia, RBAC y simulador. Posibles conflictos con Persona 1 en variables, probes e inicialización de esquema. La guía Kubernetes irá en E junto con sus enlaces.

```bash
git add -- k8s/configmap.yaml k8s/namespace.yaml k8s/secret.yaml.example k8s/simulador.yaml k8s/validacion/persistencia.yaml.in k8s/validacion/rbac.yaml scripts/desplegar-kubernetes.sh
git add -u -- k8s/secret.yaml
git diff --cached --name-status
git diff --cached --check
git commit -m "infra(k8s): aislar el despliegue y validar persistencia y RBAC"
```

### B. Terraform, IAM y reconciliación

Preserva los dos hashes adicionales del lockfile e introduce el verificador de solo lectura. RBAC está en A. Validaciones: plan emulado sin cambios, concordancia rol/EKS y seis escenarios sintéticos. Posibles conflictos en lockfile, región y acceso. No modifica triggers, IAM activo ni state.

```bash
git add -- infra/floci-eks/.terraform.lock.hcl scripts/verificar-floci.sh
git diff --cached --name-status
git diff --cached --check
git commit -m "infra(floci): verificar coherencia de Terraform y del clúster"
```

### C. CI/CD y construcción Docker

Separa construcción del PR de publicación en main y restringe contexto de build. Depende de un backend compilable. Validaciones: YAML, Bash, digest amd64, 19 pruebas, build y smoke. Posibles conflictos en workflow, entradas Docker, versión Maven y etiquetado.

```bash
git add -- .github/workflows/deploy.yml .dockerignore
git diff --cached --name-status
git diff --cached --check
git commit -m "ci: separar la validación del PR y la publicación en GHCR"
```

### D. EC2, respaldo, actualización y seguridad

Incluye runbook, backup, actualización por digest, diagnóstico, secreto local y configuración de ejemplo. main.tf solo cambia formato. La actualización real usará el digest identificado por C. Validaciones: Bash, Terraform aislado, Compose, restauración y guardas. Coordinar variables, nombres de servicio y reversión ante migraciones con Persona 1.

```bash
git add -- .env.example .gitignore infra/ec2/README.md infra/ec2/actualizar.sh infra/ec2/comun.sh infra/ec2/evidencia.sh infra/ec2/main.tf infra/ec2/preparar-secreto-nuevo.sh infra/ec2/respaldo.sh infra/ec2/terraform.tfvars.example
git diff --cached --name-status
git diff --cached --check
git commit -m "infra(ec2): preparar respaldo, actualización y reversión segura"
```

### E. Documentación y evidencias

README general, guía Kubernetes, auxiliar auditor y [lista exacta de evidencias](../08-10-lista-evidencias.txt). Depende de A–D. Incluye el índice, los registros seleccionados y este informe. Validaciones: enlaces, revisión de candidatos y evidencia histórica. Coordinar README y resultados del benchmark con Persona 1.

```bash
git add -- README.md k8s/README.md scripts/auditar-evidencias.py
git --literal-pathspecs add --pathspec-from-file=evidencia/avance3/08-10-lista-evidencias.txt
git diff --cached --name-status
git diff --cached --check
git commit -m "docs: consolidar procedimientos y evidencias del avance 3"
```

## Coordinación con Persona 1

- Revisar src/, pom.xml, benchmark, schema.sql y application.properties con Persona 1. Coordinar la carrera SQL en base vacía, migraciones sobre copia de datos y compatibilidad del esquema con rollback. Probar arranque concurrente con dos réplicas y ejecutar Maven sobre el commit combinado.
- Alinear variables JDBC, Secret, URLs y contratos con ConfigMap/Compose. Revisar workflow, contexto Docker y posibles cambios de insumos del build. Acordar versión Maven, app.version y SHA final. Con autorización, publicar candidato y fijar el mismo digest amd64 para Kubernetes y EC2.
- Ejecutar benchmark reproducible local a cargo de Persona 1. Acordar URLs reales, permisos, volumen de llamadas y correlación con logs de los equipos 4 y 6. No se la contactó ni se consultaron ramas remotas.

## Datos pendientes para EC2

Antes de conectar: autorización y alcance del propietario, host o IPv4 pública, usuario y puerto SSH, algoritmo y huella SHA256 por canal verificado, CIDR autorizado, confirmación de que la clave pública quedó habilitada y límites de Docker/sudo.

Tras autorización, en diagnóstico de solo lectura: región, Instance ID, tipo, SO, arquitectura, memoria, swap, disco, Docker/Compose, proyecto, contenedores, digest, volúmenes y redes. Confirmar con el propietario las reglas del Security Group, método de creación y responsable/ubicación del state. Aclarar plan y presupuesto. No solicitar secretos ni el contenido del tfstate.

## Resumen para ChatGPT

Se consolidó la propuesta de cinco commits en avance-3-infraestructura, HEAD 2476dec, con área de preparación vacía. Candidatos revisados, SSH personal excluido, evidencia de acceso anonimizada y lista exacta de archivos para el grupo documental. Floci conserva API 2/2 con HTTP 200 por réplica y PostgreSQL 1/1 con UID original. Persisten las dos evidencias manuales ausentes y los pendientes de integración y acceso real a EC2. No se hicieron commits, cambios de infraestructura ni conexiones remotas.
