# Parámetros de un proyecto Compose ya identificado. Nunca se interpreta .env como shell.
fail() { printf 'Error: %s\n' "$*" >&2; exit 1; }
iniciar() {
  [[ -n "${PROJECT_DIR:-}" && "${COMPOSE_PROJECT:-}" =~ ^[a-z0-9][a-z0-9_-]*$ ]] ||
    fail 'Define PROJECT_DIR y COMPOSE_PROJECT a partir del diagnóstico.'
  cd -- "$PROJECT_DIR"
  PROJECT_DIR=$PWD
  [[ -f .env && ! -L .env ]] || fail 'Falta un .env regular en el proyecto.'
  unset IMAGEN DB_NAME DB_USER DB_PASSWORD DB_URL URL_REPORTES URL_MANTENIMIENTO
  unset TARIFA_POR_KWH MAX_CONCURRENT_JOBS WORKERS_POR_DEFECTO TIMEOUT_DEPENDENCIAS_MS
}
dc() { docker compose --project-directory "$PROJECT_DIR" --env-file "$PROJECT_DIR/.env" -p "$COMPOSE_PROJECT" "$@"; }
contenedor() {
  local ids
  ids=$(dc ps -q "$1")
  [[ "$ids" =~ ^[a-f0-9]{64}$ ]] || fail "Se requiere un contenedor activo para el servicio $1."
  printf '%s\n' "$ids"
}
pg() {
  docker exec -i "$1" sh -ec '
    export PGPASSWORD="$POSTGRES_PASSWORD"
    comando=$1; shift
    if [ "$comando" = pg_dumpall ]; then
      exec "$comando" -h 127.0.0.1 -U "$POSTGRES_USER" -l "$POSTGRES_DB" "$@"
    fi
    exec "$comando" -h 127.0.0.1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" "$@"
  ' sh "${@:2}"
}
