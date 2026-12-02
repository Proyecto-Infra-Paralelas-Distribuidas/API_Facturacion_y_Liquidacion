#!/bin/bash
# Prueba de consumo de BAJA CARGA en EC2 y recolección de evidencia (lo exige el curso):
#   - llamada real a Reportes (Eq 4) y Mantenimiento (Eq 6) desde nuestra API desplegada;
#   - uso de memoria antes, durante y después (free -m y docker stats);
#   - líneas de nuestro log con cada llamada a Eq 4 / Eq 6 y el X-Request-Id que devolvió el proveedor.
#
#   sudo bash evidencia.sh [PERIODO] [WORKERS]       (por defecto 2026-11 y 2 workers)
#
# Deja todo en /opt/liquidacion/evidencia-AAAAMMDD-HHMMSS.txt. Ese archivo se comparte con el equipo.
set -uo pipefail

PERIODO=${1:-2026-11}
WORKERS=${2:-2}
DIR=/opt/liquidacion
cd "$DIR"
SALIDA="evidencia-$(date +%Y%m%d-%H%M%S).txt"
API=http://localhost:8080
source <(grep -E "^URL_(REPORTES|MANTENIMIENTO)=" .env)

{
  echo "== Fecha: $(date -Is)   Instancia: $(curl -s --max-time 2 http://checkip.amazonaws.com || hostname)"
  echo "== Versión de la API"; curl -s "$API/health"; echo
  echo "== Dependencias configuradas: URL_REPORTES=$URL_REPORTES  URL_MANTENIMIENTO=$URL_MANTENIMIENTO"
  for u in "$URL_REPORTES" "$URL_MANTENIMIENTO"; do
    curl -s -o /dev/null -w "$u/health -> HTTP %{http_code}\n" --max-time 5 "$u/health" || echo "$u/health -> sin respuesta"
  done

  echo; echo "== Memoria ANTES (free -m)"; free -m
  echo "== docker stats ANTES"; docker stats --no-stream --format "table {{.Name}}\t{{.MemUsage}}\t{{.MemPerc}}\t{{.CPUPerc}}"

  # Muestreo de memoria cada segundo mientras dura la generación
  ( while true; do
      docker stats --no-stream --format "$(date +%T) {{.Name}} {{.MemUsage}} {{.CPUPerc}}"; sleep 1
    done ) > /tmp/stats_durante.txt &
  MUESTREO=$!

  echo; echo "== POST /liquidaciones/generar?modo=paralelo&workers=$WORKERS  (periodo $PERIODO)"
  curl -s -i --max-time 120 -X POST "$API/liquidaciones/generar?modo=paralelo&workers=$WORKERS" \
       -H "Content-Type: application/json" -H "X-Equipo-Consumidor: equipo-7" \
       -d "{\"periodo\":\"$PERIODO\"}"
  echo
  sleep 2
  kill "$MUESTREO" 2>/dev/null; wait "$MUESTREO" 2>/dev/null

  echo; echo "== docker stats DURANTE la generación (muestreo cada segundo)"; cat /tmp/stats_durante.txt
  echo; echo "== Memoria DESPUÉS (free -m)"; free -m

  echo; echo "== GET /liquidaciones/$PERIODO"
  curl -s -i "$API/liquidaciones/$PERIODO?limit=200"; echo

  echo; echo "== Nuestro log: llamadas a Eq 4 y Eq 6 (últimos 10 minutos)"
  docker compose logs api --since 10m --no-log-prefix 2>/dev/null | grep -E "llamada_dependencia|\"evento\":\"generacion\"" | tail -200
} 2>&1 | tee "$SALIDA"

echo
echo "Evidencia guardada en $DIR/$SALIDA"
echo "Pide a los equipos 4 y 6 las líneas de su log con equipoConsumidor=equipo-7 de la misma hora."
