#!/usr/bin/env bash
set -euo pipefail
umask 077
source "$(dirname -- "${BASH_SOURCE[0]}")/comun.sh"
[[ $# = 1 && "$1" = /* ]] || fail 'Uso: respaldo.sh /ruta/privada/existente/fuera-del-repo'
destination=$(realpath -e -- "$1")
[[ -d "$destination" && "$(stat -c %a "$destination")" = 700 ]] || fail 'Usa un directorio de respaldo de modo 700.'
iniciar
repo=$(git rev-parse --show-toplevel 2>/dev/null || printf '%s' "$PROJECT_DIR")
[[ "$destination/" != "$repo/"* ]] || fail 'Los respaldos deben quedar fuera del repositorio y del proyecto.'
dc config --quiet
db=$(contenedor "${DB_SERVICE:-db}")
size=$(pg "$db" psql -XAt -v ON_ERROR_STOP=1 -c 'SELECT pg_database_size(current_database());')
[[ "$size" =~ ^[0-9]+$ ]] || fail 'No se pudo medir el tamaño de la base.'
available=$(df -PB1 -- "$destination" | awk 'NR==2 {print $4}')
(( available >= size * 2 + 67108864 )) || fail 'Espacio insuficiente para el respaldo.'
backup=$(mktemp -d "$destination/voltrix-$(date -u +%Y%m%dT%H%M%SZ)-XXXXXX")
trap 'printf "Respaldo no confirmado en %s. Revisar archivos parciales.\n" "$backup" >&2' ERR
pg "$db" pg_dump --format=custom --no-password > "$backup/base.dump.part"
pg "$db" pg_dumpall --roles-only --no-role-passwords --no-password > "$backup/roles.sql.part"
test -s "$backup/base.dump.part" && test -s "$backup/roles.sql.part"
docker exec -i "$db" pg_restore --list < "$backup/base.dump.part" > "$backup/contenido.txt"
grep -qE 'TABLE|SCHEMA' "$backup/contenido.txt"
# pg_restore sin -d recorre los datos del archivo sin conectarse ni ejecutar SQL.
docker exec -i "$db" pg_restore --file=/dev/null < "$backup/base.dump.part"
mv -- "$backup/base.dump.part" "$backup/base.dump"
mv -- "$backup/roles.sql.part" "$backup/roles.sql"
printf 'compose_project=%s\npostgres_container=%s\n' "$COMPOSE_PROJECT" "$db" > "$backup/origen.txt"
(cd "$backup" && sha256sum base.dump roles.sql origen.txt > SHA256SUMS && sha256sum -c SHA256SUMS)
printf 'Respaldo y archivo de roles verificados en %s\n' "$backup"
