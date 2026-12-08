# Fase 7. Preparación del despliegue definitivo en EC2

Registro del 2026-12-04T23:11:35-05:00, hora de Bogotá. Rama `avance-3-infraestructura`, commit `2476dec`. Ubuntu WSL2 y Docker Desktop.

## Objetivo y línea base

Preparar el diagnóstico, respaldo, actualización en sitio y reversión de la instancia existente cuando el responsable autorice el acceso. Se verificaron Git, evidencias, Docker y espacio local. Floci estaba activo, la API 2/2 y PostgreSQL 1/1. Los pods, UID, reinicios y salud quedaron registrados. [Línea base](../ec2/fase-07-local-inicial-2026-12-04.txt)

## Auditoría y cambios realizados

| Área | Hallazgo y cambio |
|---|---|
| Aprovisionamiento IaC | Se revisaron main.tf, variables.tf, outputs.tf, terraform.tfvars.example, user_data.sh.tftpl y user_data_consola.sh. La configuración prevé Amazon Linux 2023 x86_64, EBS gp3 de 12 GiB, IP pública, API en 8080 y SSH restringido por variable. user_data_replace_on_change puede reemplazar EC2. El disco raíz puede contener pgdata; verificar Delete on termination, volumen, respaldo y asignación IP. Las plantillas históricas todavía interpolan la contraseña, usan trazas y solo comprueban existencia de swapfile. Quedaron intactas. |
| Actualización | actualizar.sh dejó de usar URLs históricas y Compose up general. Exige digest GHCR, SHA completo, versión, respaldo verificable y proyecto identificado. Comprueba el digest anterior, disco, arquitectura y commit candidato. Verifica imagen efectiva incluso con build: en Compose, cambia solo IMAGEN y ejecuta up con --no-deps --no-build --pull never sobre la API. Detecta Watchtower activo del proyecto y verifica que PostgreSQL conserve el contenedor. Falla si no se obtiene salud, JDBC y versión/SHA esperados. |
| Recuperación | respaldo.sh crea pg_dump custom y pg_dumpall de roles sin contraseñas en ruta privada fuera del repo. Verifica espacio, archivos, catálogo, lectura completa y checksum, con metadata de origen. El rollback conserva los datos actuales y solo revierte la imagen cuando el esquema es compatible. Restaurar la base de producción requiere autorización separada y prueba aislada previa. |
| Evidencias | evidencia.sh pasó a solo lectura. Dejó de ejecutar generación, hacer llamadas externas y cargar .env como código. Registra fecha, SO, CPU, RAM, swap, disco, versión Docker, contenedores, digest, redes, mounts, puertos, restart, OOM, salud y GET /. Los logs se reducen a campos de correlación. comun.sh centraliza el proyecto Compose y conexión PostgreSQL. |
| Configuración y documentación | .env.example quedó con URLs externas vacías. README remite al runbook de 18 etapas. Se revisaron Dockerfile y Compose base sin cambiar Java, JVM, límites, redes ni PostgreSQL. El Compose base declara 400 MiB para API, 256 MiB para base, shared_buffers 32 MB, 20 conexiones, healthchecks y unless-stopped. PostgreSQL usa pgdata y queda sin publicación de 5432. |

## Acceso, seguridad, secretos y operación

El runbook usa huella de host confirmada por otro canal, archivo known_hosts dedicado y StrictHostKeyChecking=yes. La primera conexión será de solo lectura. SSH se autoriza con el CIDR vigente y la clave personal, sin compartir la privada. Verificar en sitio interfaces, servicio publicado, red interna, DNS, reglas reales y puertos, y efectuar cambios solo después de acordar origen y ciclo de vida de la instancia.

La propuesta para instancia nueva genera la contraseña en el host con umask 077 y .env 600, solo si el volumen es nuevo. La actualización conserva la contraseña existente. Se evita transportar la contraseña mediante user_data, state, logs, outputs o Git. Los roles del respaldo no incluyen secretos y sus contraseñas deben gestionarse por vía privada. prevent_destroy se evaluó como guardia de Terraform, con límites fuera de la configuración. No se modificó lifecycle ni se ejecutó import. El runbook separa instancia manual, Terraform con estado e instalación con estado perdido.

El procedimiento de swap conserva swap activo, verifica archivo y fstab y exige espacio antes de crear un swapfile nuevo sin sobrescritura. Requiere sudo autorizado. La verificación EC2 medirá free, swapon, docker stats, disco, límites, reinicios y OOM antes, durante y después. La prueba funcional usará un periodo autorizado con 1–2 plantas, primero a baja concurrencia. La prueba 429/503 se condiciona a capacidad y límites acordados. No se plantea benchmark intenso en EC2. La integración futura requiere URLs y OpenAPI confirmados de ambos equipos, errores/timeouts, request ID y correlación con sus logs. El simulador se reportará separadamente.

## Validaciones y resultados reales

- `bash -n` por script, Terraform fmt y validate en copia temporal con backend deshabilitado y proveedor local, `docker compose config --quiet` con ejemplo ficticio, y resolución del digest con `config --images api` pese a build:. Se comprobó el rechazo de imágenes ajenas antes de operar Docker. No se probó el ciclo completo de actualizar.sh con una imagen remota. [Validaciones finales](../ec2/fase-07-local-validaciones-final-2026-12-04.txt)
- Se creó un proyecto Docker interno sin puertos publicados, datos sintéticos en tmpfs y dos PostgreSQL separados. El respaldo custom y roles tuvieron modo 600 y checksum correcto. Se restauró el dump en el segundo contenedor y coincidió la fila `1|dato ficticio`. Se probó el recolector junto con la API local: HTTP 200, API 142,3 MiB/400 MiB y BD 72,31 MiB/256 MiB, sin OOM ni reinicios. Salida final 0 y recursos exclusivos retirados. [Prueba aislada final](../ec2/fase-07-local-prueba-final-2026-12-04.txt)
- El primer fixture YAML dividió la opción tmpfs por su coma y falló. Se citó el valor completo. Una segunda prueba validó respaldo y restauración, pero el recolector falló al intentar medir desde WSL2 el directorio interno de Docker Desktop. Se agregó la comprobación de disponibilidad de esa ruta. Ambos intentos limpiaron sus propios recursos. [Primer intento](../ec2/fase-07-local-respaldo-2026-12-04.txt) · [Segundo intento](../ec2/fase-07-local-restauracion-2026-12-04.txt)

## Matriz de preparación

| Actividad | Preparada | Validada localmente | Requiere AWS real | Requiere autorización adicional |
|---|---|---|---|---|
| Conexión SSH y huella del servidor | Sí | Procedimiento revisado, sin conexión | Sí | Sí |
| Diagnóstico de solo lectura | Sí | Recolector probado en Compose aislado | Sí, para evidencia de EC2 | Sí |
| Respaldo y restauración | Sí | Dump verificado y datos ficticios restaurados | Sí, para datos reales | Sí |
| Actualización y reversión por digest | Sí | Sintaxis, validación Compose y guardas | Sí, para la instancia real | Sí |
| Secret generado en primer arranque | Propuesta | Evaluación documental | Sí, para una instalación nueva | Sí |
| Swap, reglas y costos | Sí | Revisión y procedimiento, sin modificación | Sí | Sí para cambios |
| Carga funcional e integración | Sí | Diseño de la prueba, sin solicitudes reales | Sí, para evidencia real | Sí |

## Matriz de riesgos

| Riesgo | Impacto | Probabilidad estimada | Mitigación | Estado |
|---|---|---|---|---|
| Huella SSH incorrecta | Acceso al host equivocado | Condicionada a falta de verificación | Canal independiente, pin y StrictHostKeyChecking=yes | Pendiente de información |
| Reemplazo por user_data/AMI o pérdida de pgdata | Pérdida de instancia, datos o IPv4 | Alta si se aplica un cambio que fuerza reemplazo | Actualizar en sitio, identificar origen, respaldo verificado, revisar lifecycle | Sin cambios activos |
| Secreto en state, user_data o evidencia | Exposición de contraseña | Alta si se utiliza el bootstrap histórico con valores reales | .env privado y generación local solo para instalaciones nuevas, evitar trazas | Propuesta |
| Backups ilegibles o faltan roles | Imposibilidad de recuperar | Media hasta verificar el respaldo real | Catálogo, checksum, copia privada y restauración aislada | Probado solo con datos ficticios |
| Migración incompatible con imagen anterior | Rollback de binario fallido | Depende del digest definitivo | Coordinar esquema con Persona 1, detener escrituras y escalar | Abierto |
| Watchtower o Compose sobrescriben el despliegue | Carrera, versión distinta o efecto sobre BD | Media si el actualizador histórico sigue activo | Pausa autorizada, verificación de imagen efectiva y --no-deps | Guarda local preparada |
| Picos de memoria o exceso de llamadas | OOM o impacto en otros equipos | Media si se incrementa la carga sin coordinación | Límites, swap verificado, lotes mínimos y ventanas acordadas | Pendiente EC2 |

## Estado final, decisiones pendientes y requisitos académicos

Floci permaneció operativo. El estado final registra API 2/2, PostgreSQL 1/1, el mismo UID de base y HTTP 200 por réplica. Git conserva cambios anteriores. Esta fase modificó .env.example, README.md, actualizar.sh y evidencia.sh, añadió comun.sh, respaldo.sh, runbook, evidencias e informe y actualizó SEGUIMIENTO.md. No hay cambios preparados. Se preservaron Terraform y las plantillas históricas, workflow y Kubernetes. Revertir esta fase solo requiere deshacer esos archivos locales, sin acción en infraestructura. [Verificación final de Kubernetes y Git](../ec2/fase-07-local-cluster-final-2026-12-04.txt)

Para acceder faltan autorización, IP/DNS, puerto, usuario, huella y confirmación de CIDR/Security Group y permisos Docker/sudo. Después se completa región, Instance ID, tipo, SO, método de creación, estado Terraform, directorio Compose, imagen, volúmenes, estado PostgreSQL, swap, plan y presupuesto. Con Persona 1 quedan el digest final y contratos/URLs confirmados. El runbook prepara los requisitos del componente EC2. El respaldo/restauración y la operación de diagnóstico se probaron localmente. El despliegue real, consumo real, respuesta a sobrecarga, mediciones EC2 y los costos quedan pendientes. [Runbook de 18 etapas](../../../infra/ec2/README.md)

## Resumen para ChatGPT

Fase 7 cerrada en preparación local. Se auditó EC2 sin acceso AWS o SSH y se preparó un runbook para inventario, respaldo, actualización por digest, rollback, swap, evidencias e integración. Se verificó un dump custom, roles sin contraseñas y restauración de datos ficticios en otra base aislada. El recolector respondió correctamente tras distinguir el disco Docker de WSL2. Terraform, Bash y Compose pasaron validaciones locales. El actualizador quedó preparado, sin ejecutarse sobre EC2. Floci mantuvo API 2/2 y PostgreSQL 1/1. Quedan autorización de acceso, diagnóstico del compañero, digest final, respaldo real e integración autorizada. La fase 8 sigue pendiente.
