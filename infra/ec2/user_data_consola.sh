#!/bin/bash
# Se ejecuta una sola vez al crear la instancia. El resultado queda en /var/log/user-data.log
exec > /var/log/user-data.log 2>&1
set -eux

# 1) Swap (la instancia tiene 1 GiB de RAM)
if [ ! -f /swapfile ]; then
  dd if=/dev/zero of=/swapfile bs=1M count=$((1 * 1024))
  chmod 600 /swapfile
  mkswap /swapfile
  swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

# 2) Docker y plugin de compose
dnf install -y docker
systemctl enable --now docker
mkdir -p /usr/local/lib/docker/cli-plugins
curl -fsSL "https://github.com/docker/compose/releases/download/v2.29.7/docker-compose-linux-x86_64" \
  -o /usr/local/lib/docker/cli-plugins/docker-compose
chmod +x /usr/local/lib/docker/cli-plugins/docker-compose

# 3) Archivos de la aplicación
mkdir -p /opt/liquidacion
cd /opt/liquidacion

cat > .env <<'ENV'
IMAGEN=ghcr.io/proyecto-infra-paralelas-distribuidas/facturacion-liquidacion:1.1.0
DB_NAME=liquidacion
DB_USER=liquidacion
DB_PASSWORD=CAMBIA_ESTA_CLAVE
TARIFA_POR_KWH=450
MAX_CONCURRENT_JOBS=2
URL_REPORTES=http://18.222.190.108:8080
URL_MANTENIMIENTO=http://54.196.217.78:8080
WORKERS_POR_DEFECTO=4
TIMEOUT_DEPENDENCIAS_MS=5000
ENV
chmod 600 .env

cat > docker-compose.yml <<'COMPOSE'
services:
  api:
    image: ${IMAGEN}
    restart: unless-stopped
    mem_limit: 400m
    ports:
      - "8080:8080"
    environment:
      DB_URL: jdbc:postgresql://db:5432/${DB_NAME}
      DB_USER: ${DB_USER}
      DB_PASSWORD: ${DB_PASSWORD}
      TARIFA_POR_KWH: ${TARIFA_POR_KWH}
      MAX_CONCURRENT_JOBS: ${MAX_CONCURRENT_JOBS}
      URL_REPORTES: ${URL_REPORTES}
      URL_MANTENIMIENTO: ${URL_MANTENIMIENTO}
      WORKERS_POR_DEFECTO: ${WORKERS_POR_DEFECTO}
      TIMEOUT_DEPENDENCIAS_MS: ${TIMEOUT_DEPENDENCIAS_MS}
    depends_on:
      db:
        condition: service_healthy
  db:
    image: postgres:16-alpine
    restart: unless-stopped
    mem_limit: 256m
    environment:
      POSTGRES_DB: ${DB_NAME}
      POSTGRES_USER: ${DB_USER}
      POSTGRES_PASSWORD: ${DB_PASSWORD}
    command: ["postgres", "-c", "shared_buffers=32MB", "-c", "max_connections=20"]
    volumes:
      - pgdata:/var/lib/postgresql/data
    healthcheck:
      test: ["CMD-SHELL", "pg_isready -U ${DB_USER} -d ${DB_NAME}"]
      interval: 5s
      timeout: 3s
      retries: 10
volumes:
  pgdata:
COMPOSE

# 3b) Despliegue automatico: Watchtower vigila la imagen de la API en GHCR y reinicia
#     la API cuando el workflow de GitHub publica una version nueva.
cat > docker-compose.override.yml <<'OVERRIDE'
services:
  api:
    labels:
      - "com.centurylinklabs.watchtower.enable=true"
  watchtower:
    image: nickfedor/watchtower:latest
    restart: unless-stopped
    mem_limit: 64m
    volumes:
      - /var/run/docker.sock:/var/run/docker.sock
    environment:
      WATCHTOWER_LABEL_ENABLE: "true"
      WATCHTOWER_POLL_INTERVAL: "120"
      WATCHTOWER_CLEANUP: "true"
OVERRIDE

# 4) Arrancar
docker compose --env-file .env up -d
