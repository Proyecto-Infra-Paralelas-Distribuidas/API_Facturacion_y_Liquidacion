# 08-6. Secretos EC2 para instalación nueva

2026-12-04T23:23:14-05:00. Ubuntu WSL2, rama avance-3-infraestructura, commit 2476dec.

## Objetivo y estado de partida

La plantilla activa de Terraform incorpora contraseña en user_data y un cambio puede reemplazar la instancia. Se agregó infra/ec2/preparar-secreto-nuevo.sh, separado del aprovisionamiento, y se documentó en el runbook. Requiere ruta de configuración privada fuera del repo y PGDATA verificado. Genera 24 bytes aleatorios en formato hexadecimal, publica .env por creación exclusiva con modo 600 y no muestra su valor. Las URLs quedan vacías.

## Pruebas y límites

`bash -n` y prueba aislada con directorios temporales. Se observaron 48 dígitos hexadecimales y modo 600. La segunda ejecución preservó byte por byte el archivo. Con PG_VERSION presente y sin .env rechazó generar una contraseña. Los temporales se retiraron. Ni user_data ni Terraform activo cambiaron. Retirar el script revierte el cambio local. En la instancia existente se debe conservar la credencial efectiva y autorizar cualquier propuesta antes de aplicarla. [Evidencia de los tres casos](../ec2/fase-08-local-secretos-2026-12-04.txt)
