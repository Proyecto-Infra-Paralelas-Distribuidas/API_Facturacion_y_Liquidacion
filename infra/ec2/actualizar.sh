#!/bin/bash
# Actualiza la instancia EC2 YA EXISTENTE al Avance 2, sin recrearla (la IP pública no cambia).
# Lo ejecuta quien tenga acceso SSH a la instancia:
#
#   sudo bash actualizar.sh [IMAGEN] [URL_REPORTES] [URL_MANTENIMIENTO]
#
# Qué hace: respalda /opt/liquidacion/.env, cambia la imagen y las URL de Eq 4 y Eq 6, descarga la imagen
# nueva, reinicia solo la API (la base y sus datos se conservan) y espera a que /health responda.
set -euo pipefail

DIR=/opt/liquidacion
IMAGEN=${1:-ghcr.io/proyecto-infra-paralelas-distribuidas/facturacion-liquidacion:1.1.0}
URL_REPORTES=${2:-http://18.222.190.108:8080}
URL_MANTENIMIENTO=${3:-http://54.196.217.78:8080}

cd "$DIR"
cp .env ".env.respaldo-$(date +%Y%m%d-%H%M%S)"

poner() {  # poner VARIABLE valor  -> reemplaza la línea o la agrega
  if grep -q "^$1=" .env; then sed -i "s|^$1=.*|$1=$2|" .env; else echo "$1=$2" >> .env; fi
}
poner IMAGEN "$IMAGEN"
poner URL_REPORTES "$URL_REPORTES"
poner URL_MANTENIMIENTO "$URL_MANTENIMIENTO"
chmod 600 .env

echo "== ¿Responden Eq 4 y Eq 6 desde esta instancia?"
for u in "$URL_REPORTES" "$URL_MANTENIMIENTO"; do
  curl -s -o /dev/null -w "$u/health -> HTTP %{http_code}\n" --max-time 5 "$u/health" || echo "$u/health -> sin respuesta"
done

echo "== Descargando $IMAGEN"
docker compose --env-file .env pull api
docker compose --env-file .env up -d

echo "== Esperando /health"
for _ in $(seq 1 30); do
  if curl -fs http://localhost:8080/health; then echo; echo "API lista"; break; fi
  sleep 5
done

docker compose ps
free -m
grep -E "^(IMAGEN|URL_)" .env
