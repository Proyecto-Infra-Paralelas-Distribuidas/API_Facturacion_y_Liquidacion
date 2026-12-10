# 08-5. Reconciliación de Terraform y Floci

2026-12-04T23:23:14-05:00. Ubuntu WSL2, rama avance-3-infraestructura, commit 2476dec.

## Objetivo y contexto

Un plan sin cambios no demuestra existencia del EKS gestionado con null_resource. Se agregó scripts/verificar-floci.sh como diagnóstico de solo lectura. Comprueba identidad emulada por STS y endpoint explícito, terraform state list, GetRole, DescribeCluster, ARN asociado, contexto, servidor esperado y nodo Ready. No imprime tfstate ni credenciales.

## Pruebas, resultados y límites

`bash scripts/verificar-floci.sh` confirmó estado registrado, rol con ARN esperado, EKS ACTIVE coincidente y nodo Ready. `--simular` validó seis rechazos: estado incompleto, rol ausente, clúster ausente, CREATING, contexto incorrecto y endpoint desactualizado. No se provocó ninguna caída real. Un error de consulta requiere confirmar si se trata de ausencia o de fallo de conectividad/permiso. Se conserva el limitante de null_resource y la reconciliación activa se hace solo de forma manual y acordada. Reversión local: retirar el auxiliar y conservar evidencia. [Diagnósticos reales y sintéticos](../terraform/fase-08-reconciliacion-2026-12-04.txt)
