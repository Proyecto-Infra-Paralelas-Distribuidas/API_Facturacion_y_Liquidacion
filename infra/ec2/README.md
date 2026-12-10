# Runbook de actualización de EC2 — Voltrix Energy

Preparado desde WSL2. Ejecutar en EC2 únicamente tras autorización expresa del responsable y con una ventana acordada. El objetivo es actualizar la instancia existente y conservar los datos. Distinguir el aprovisionamiento de una instancia nueva (Terraform y plantillas históricas), la actualización (actualizar.sh), la copia (respaldo.sh) y el diagnóstico de solo lectura (evidencia.sh). Los scripts usan comun.sh desde el mismo directorio. Transferir el conjunto revisado solo una vez autorizado.

La instancia de entrega se aprovisionó manualmente. La validación local del módulo Terraform y los resultados de la integración real se registraron por separado. [Terraform](../../evidencia/avance3/terraform/fase-05-ec2-validacion-2026-12-04.txt) · [Prueba desde EC2](../../evidencia/avance3/ec2/integracion-real-resumen.md)

## Etapas y condiciones de avance

| Etapa | Objetivo y procedimiento | Aceptación, condición de parada y permisos |
|---|---|---|
| 1. Autorización | Confirmar los datos imprescindibles de la sección «Información del responsable» y la ventana. Verificar de nuevo la IPv4 del cliente mediante `curl -4 --fail --max-time 15 https://checkip.amazonaws.com`. | El responsable confirma el /32 y permiso SSH. Detenerse si cambió la IP o hay discrepancia de alcance. Solo el responsable modifica las reglas reales. |
| 2. SSH | Validar la huella por canal independiente y fijarla antes de conectar, según el bloque SSH. | Coincidencia exacta del algoritmo y SHA256. Ante huella distinta o cambio inesperado, detenerse. Permiso de login individual. |
| 3. Diagnóstico | Ejecutar los comandos de inventario y `evidencia.sh diagnostico` solo después de descubrir las variables correctas. | Se identifican host, stack, puertos y contenedores. Si Docker o sudo no están autorizados o la identidad no coincide, parar. Docker tiene privilegios equivalentes a root. |
| 4. Recursos y costos | Contrastar inventario con plan, créditos, tipo, EBS, IPv4 y presupuesto que confirme el responsable. Verificar memoria, swap y disco. | Espacio suficiente para copia y pull, reglas revisadas y sin suponer gratuidad. El responsable verifica el costo en su cuenta. No cambiar recursos para comprobarlo. |
| 5. Origen IaC | Clasificar la instancia como gestionada, manual o con estado Terraform ausente, según la tabla de ciclo de vida. | Identidad conocida y ausencia de cualquier plan de reemplazo no autorizado. Mantener actualización en sitio separada del aprovisionamiento. |
| 6. Respaldo | Identificar PostgreSQL, proyecto, destino de mount, tamaño y versión. Ejecutar respaldo.sh con directorio privado existente fuera del repo. | Archivos no vacíos, salida 0, catálogo legible y checksum. Acceso Docker y rol PostgreSQL con permisos de lectura y exportación de roles. |
| 7. Verificación | Revalidar checksum y realizar restauración en base aislada. Acordar copia fuera de la instancia y política de retención. | Comparar esquema y conteos de referencia. Parar si falla integridad, rol o restauración. Transferencia y prueba fuera de la instancia requieren autorización explícita. |
| 8. Artefacto | Acordar digest del manifiesto linux/amd64, SHA Git completo y versión con Persona 1. Conservar también el digest anterior. | La referencia es la aprobada para ambos destinos. Parar ante arquitectura, versión o commit discordante. |
| 9. Configuración | Verificar .env existente 600, archivos Compose y redes. Revisar solo la configuración autorizada. Coordinar pausa de actualizadores automáticos. | Compose valida y PostgreSQL queda intacto. Si Watchtower puede actuar sobre el proyecto, detenerse hasta coordinar su pausa. |
| 10. Actualización | Ejecutar actualizar.sh con digest, SHA, versión y respaldo verificado. | Solo se recrea API por Compose, sin build, y se verifica identidad de BD y de imagen efectiva. Ante fallo, detener cambios y usar el plan de reversión. |
| 11. Disponibilidad | Comprobar /health, GET / y GET /openapi.yaml con tiempos acotados. | 200, baseDatos ok, versión y SHA esperados. Sin errores JDBC. Si falla, evaluar reversión. |
| 12. Memoria y swap | Ejecutar evidencia.sh antes, durante y después. Usar `free -m`, `swapon --show`, `df -h` y límites efectivos. | Sin nuevos OOMKilled ni reinicios sostenidos, con margen de memoria y disco. Cambios de swap solo con sudo y aprobación. |
| 13. Funcional | Consultar y, en ventana autorizada, generar un lote mínimo en un periodo acordado. | Validar contrato y consolidado. Parar si aparece un efecto de escritura inesperado o crece la presión de memoria. |
| 14. Integración | Validar URLs, parámetros, timeouts y logs de equipos 4 y 6. Hacer solo llamadas acordadas. | Los equipos reconocen la solicitud del consumidor mediante request ID y hora. Una prueba simulada acredita el flujo local. |
| 15. Evidencias | Guardar salidas filtradas, estado HTTP y mediciones locales/EC2 con origen explícito. | Revisar y redactar antes de compartir. Nunca guardar .env, respaldo, datos personales o secretos en Git. |
| 16. Directorio compartido | Con autorización, actualizar fila del equipo 7 con URL API, contrato, health, dependencias, fecha y contacto. | La URL coincide con el despliegue aceptado. Compartir solo los datos acordados. |
| 17. Verificación final | Repetir evidencia.sh despues y corroborar digest, salud, puertos, datos y registros de integración. | Registrar estado final, responsable y limitaciones. Si hay divergencias, conservar evidencia y escalar. |
| 18. Rollback | Restaurar versión previa solo si el esquema sigue compatible. Seguir el procedimiento de reversión. | Salud, JDBC, integridad y commit previos verificados. Escalar ante migración incompatible, datos nuevos o pérdida de acceso. |

## Información del responsable

**Antes de conectar:** autorización de acceso individual, IP pública o DNS, puerto y usuario SSH, algoritmo y huella SHA256 del host por un canal independiente, confirmación del CIDR permitido en el Security Group y alcance de Docker/sudo.

**Puede confirmar el responsable o recopilarse después de entrar:** región, Instance ID, tipo de instancia, sistema y arquitectura, Security Group y reglas efectivas, proyecto y directorio Compose, archivos override, imagen y digest actuales, volúmenes y destino físico, versión y salud de PostgreSQL, swap y disco, fecha de creación de la cuenta, plan y restricciones presupuestarias. Confirmar método de creación y ubicación/propietario del state, si existe. Solicitar información redactada y conservar las credenciales privadas con su titular.

## SSH e inventario

Después de autorización, asignar `EC2_HOST`, `EC2_PORT` `EC2_USER` y `EC2_HOST_FINGERPRINT` con valores confirmados. El escaneo solo recoge una clave candidata. Revisar manualmente su huella antes de instalarla en el archivo dedicado.

```bash
(
  set -euo pipefail
  umask 077
  : "${EC2_HOST:?}" "${EC2_PORT:?}" "${EC2_HOST_FINGERPRINT:?Usa la huella confirmada por canal independiente}"
  candidate=$(mktemp)
  trap 'rm -f -- "$candidate"' EXIT
  ssh-keyscan -T 5 -p "$EC2_PORT" -t ed25519 "$EC2_HOST" > "$candidate"
  actual=$(ssh-keygen -E sha256 -lf "$candidate" | awk '{print $2}')
  if [[ "$actual" != "$EC2_HOST_FINGERPRINT" ]]; then
    printf 'Huella distinta o ambigua. Detenerse.\n' >&2
    exit 1
  fi
  set -o noclobber
  cat "$candidate" > "$HOME/.ssh/known_hosts_voltrix_ec2"
) && ssh -p "$EC2_PORT" -i ~/.ssh/voltrix_equipo7_ec2 -o IdentitiesOnly=yes \
  -o StrictHostKeyChecking=yes -o UserKnownHostsFile="$HOME/.ssh/known_hosts_voltrix_ec2" \
  "$EC2_USER@$EC2_HOST"
```

Si el responsable informa otro algoritmo, usar ese tipo al escanear y comprobar su huella. Un archivo conocido existente requiere comparación, conservando la entrada vigente hasta verificar un cambio de host.

```bash
id
sudo -n -l
cat /etc/os-release
uname -m
lscpu
free -m
swapon --show
df -h
docker version --format '{{.Server.Version}}'
docker compose version
docker compose ls
docker ps --format '{{.Names}} {{.Image}} {{.Ports}}'
docker volume ls
docker network ls
ss -ltn
```

`sudo -n -l` puede fallar si se exige contraseña. No ampliar privilegios. Docker Compose requiere acceso al daemon. Identificar el proyecto y los archivos desde `docker compose ls` y las etiquetas Compose del contenedor, consultando solo campos concretos. Confirmar `PROJECT_DIR`, `COMPOSE_PROJECT`, y si difieren la configuración por defecto `COMPOSE_FILE`, `API_SERVICE`, `DB_SERVICE`. En el host, ejecutar `umask 077; bash /ruta/revisada/evidencia.sh diagnostico > /ruta/privada/diagnostico.txt`. Para los puertos confirmar la API, verificar que Docker no publique 5432 y que ambos compartan red y DNS interno. Verificar el Security Group con el responsable, porque `ss` no revela reglas AWS. Un disco raíz de Docker que no sea accesible desde la terminal impide verificar su espacio para ejecutar actualizar.sh.

## Origen de EC2, secretos y swap

| Origen | Gestión segura |
|---|---|
| Terraform con estado disponible | El responsable confirma backend, recurso y coincidencia con Instance ID. Preservar una copia privada del estado. Cualquier revisión o aplicación futura requiere autorización y verificar ausencia de reemplazos antes de avanzar. |
| Manual | Actualizar el proyecto en sitio. Diseñar adopción aparte si se desea, sin asumir que el código actual representa la consola. |
| Terraform sin estado | Recuperar e identificar el estado con el responsable. Mientras falte, usar solo diagnóstico y una actualización autorizada en sitio. Evitar recreación o adopción hasta acordar recuperación. |

Cambios de AMI, subred, key pair y otros atributos pueden provocar reemplazo. El código actual tiene `user_data_replace_on_change = true`. El disco raíz gp3 usa la retención efectiva de la instancia, a verificar, y los volúmenes Docker pueden residir allí. El reemplazo o stop/start puede cambiar la IPv4 pública según su configuración. `prevent_destroy` puede bloquear una destrucción planificada mientras la regla esté presente en la configuración. No protege si se retira del código, se actúa fuera de Terraform o se pierde la persistencia. Queda como propuesta.

**Instalación nueva, propuesta.** Generar una contraseña con `openssl rand -hex 24` en la instancia, bajo `umask 077`, y escribirla directamente en un .env nuevo de modo 600, sin trazas xtrace, solo después de confirmar que el directorio y el volumen de datos son nuevos. Pasar la contraseña por el .env a Compose. No interpolarla en state, user_data, outputs, logs o argumentos. Se debe revisar la plantilla histórica aparte. Cualquier cambio allí puede activar reemplazo. **Actualización.** Reutilizar el .env privado y la credencial vigente en PostgreSQL. El actualizador solo edita IMAGEN. La recuperación de credenciales requiere aprobación, y un archivo de roles restaurado sin contraseñas necesita aprovisionamiento privado de las contraseñas correspondientes.

**Memoria y swap.** API 400 MiB y heap 64–200 MiB con SerialGC. PostgreSQL 256 MiB, shared_buffers=32MB y max_connections=20. Watchtower histórico añade 64 MiB. Compose declara unless-stopped, pg_isready, y el Compose local incluye healthcheck curl de la API. Verificar en sitio configuración efectiva, MAX_CONCURRENT_JOBS, WORKERS_POR_DEFECTO y TIMEOUT_DEPENDENCIAS_MS. Los defaults locales son 2, 4 y 5000 ms. No escribir datos de .env en evidencia.

Para una operación de swap autorizada, primero revisar `swapon --show`, entradas swap de `/etc/fstab`, espacio y `/swapfile`. Si ya hay swap activo, conservarlo. Si hay una configuración inactiva o un archivo existente, investigar y recuperar en vez de recrearlo. Solo con ausencia confirmada y más de 2 GiB libres en la raíz, el responsable puede crear un archivo nuevo con `sudo dd if=/dev/zero of=/swapfile oflag=excl bs=1M count=1024`, aplicar modo 600, ejecutar `sudo mkswap /swapfile` y `sudo swapon /swapfile`. Añadir una sola entrada en fstab tras comprobar que no existe. Verificar con `free -m` y `swapon --show`. Las plantillas históricas solo comprueban si existe el archivo y quedan por corregir con autorización.

## Respaldo, restauración, actualización y reversión

Primero identificar el contenedor con `docker compose ps` y la versión y tamaño usando un SELECT autenticado mediante comun.sh. Usar `docker inspect --format` solo sobre Mounts, Name y Destination. Ubicar el volumen con `docker volume inspect --format '{{.Mountpoint}}'`, sin copiar datos crudos del motor en ejecución. Establecer la ventana de escrituras, crear un directorio de modo 700 fuera del repo y usar:

```bash
bash /ruta/revisada/respaldo.sh "$DIRECTORIO_PRIVADO"
(cd "$RESPALDO" && sha256sum -c SHA256SUMS)
```

El script crea un archivo custom de pg_dump y exporta roles con pg_dumpall --roles-only --no-role-passwords. Revisa códigos, catálogo y lectura del archivo completo. Guardar fuera de la instancia solo mediante transferencia autorizada y ubicación privada cifrada. Para verificar restauración, provisionar una base desechable de la misma versión mayor o compatible, aislada y vacía. Revisar roles y membresías antes de crearlos. No ejecutar roles.sql ciegamente sobre roles preexistentes. Usar roles de destino equivalentes y aprovisionar sus contraseñas por vía privada. En un shell de diagnóstico con comun.sh cargado, ejecutar `pg "$CONTENEDOR_AISLADO" pg_restore --exit-on-error --single-transaction < "$RESPALDO/base.dump"`. Confirmar que su ID no coincide con el original y comparar esquema, conteos y datos de control. Conservar la base operativa intacta.

```bash
bash /ruta/revisada/actualizar.sh "$IMAGEN_GHCR_POR_DIGEST" "$SHA_GIT_COMPLETO" "$VERSION" "$RESPALDO"
```

Usar el mismo digest linux/amd64 de GHCR aprobado en Floci y el SHA del build de `main`. Usar el mismo proyecto y archivos Compose inventariados. El script valida checksum, origen, espacio, arquitectura, GIT_SHA, versión y referencia efectiva de Compose. Guarda copia privada de .env, cambia solo IMAGEN y usa `up --no-deps --no-build --pull never` sobre la API. Debe coincidir el ID de PostgreSQL anterior. El actualizador detiene la operación si detecta Watchtower activo como servicio del proyecto. El propietario debe comprobar también si existe un actualizador externo al proyecto y coordinar su pausa. Una consulta de salud fallida deja el fallo registrado para intervención manual.

**Reversión:** registrar el incidente y preservar el dump, la copia de .env, los digests y los logs redactados. Si el esquema es compatible, usar el digest anterior, SHA y versión anteriores con actualizar.sh, o restaurar únicamente la referencia IMAGEN previamente guardada bajo la misma revisión, y recrear solo la API. Validar health, JDBC, versión, conteos y volumen. Ante migración incompatible o discrepancia de datos, detener escrituras, respaldar el estado actual y restaurar primero a una base aislada. La conmutación de la base o cualquier recuperación de producción requiere autorización expresa. No sobrescribir automáticamente datos posteriores al respaldo.

## Pruebas de disponibilidad e integración

1. Medir antes, durante y después con evidencia.sh y `docker stats --no-stream`. Registrar duración/estado con `curl --max-time 15 -w '%{http_code} %{time_total}\n'` en health, OpenAPI y GET de liquidaciones. Hallar versión y commit en GET /. Parar al detectar nuevos reinicios, OOM, agotamiento de swap o respuestas inesperadas.
2. Con autorización de escritura, enviar una generación a un periodo de prueba con una o dos plantas explícitas y una petición a la vez. Ejecutar secuencial y paralelo con un máximo inicial de dos workers, usando el contrato publicado. Verificar el consolidado sin confundir esta revisión funcional con el benchmark académico local.
3. Probar 429 o 503 únicamente con una ventana y límites acordados. Si no se permite una ráfaga controlada que supere temporalmente MAX_CONCURRENT_JOBS, reservar la prueba con dependencias aisladas. Evitar saturar proveedores. Verificar volumen de solicitudes, latencia, salud después de la prueba y recuperación.
4. Las URLs base confirmadas son Reportes `http://3.139.135.2:8080` y Mantenimiento `http://54.196.217.78:8080`. Steven ya probó ambos proveedores desde su entorno. La prueba desde esta EC2 ya se completó. El Equipo 4 envió su log y corrobora la prueba local (evidencia/avance3/backend/logs-proveedor-eq4.txt); el Equipo 6 no envio a tiempo. Con ambos equipos autorizando la prueba, correlacionar request ID local, requestIdProveedor, hora, código y etiqueta equipo-7 en los logs. Solicitar registros redactados del proveedor. Una respuesta del simulador es evidencia separada.

Transferir y compartir solo evidencias revisadas. El directorio compartido se actualiza posteriormente y con autorización.

### Preparación del secreto para una instalación nueva

La alternativa `preparar-secreto-nuevo.sh` queda separada de Terraform y del user_data. Con un PGDATA nuevo confirmado y un directorio de configuración privado de modo 700, el operador autorizado puede ejecutar `bash preparar-secreto-nuevo.sh --instalacion-nueva /ruta/privada/.env /pgdata/verificado`. El script publica un .env 600 por creación exclusiva, reutiliza el existente y rechaza PGDATA no vacío cuando falta .env. Proporcionar el .env al arranque Compose desde la ruta privada mediante `--env-file`. No activar sobre la instancia existente ni cambiar user_data sin revisar reemplazo, respaldos y permisos.
