#!/usr/bin/env bash
set -euo pipefail
umask 077
source "$(dirname -- "${BASH_SOURCE[0]}")/comun.sh"
[[ $# = 4 && "$4" = /* ]] || fail 'Uso: actualizar.sh IMAGEN@sha256:DIGEST SHA_GIT VERSION /ruta/al/respaldo'
image=$1
git_sha=$2
expected_version=$3
backup=$(realpath -e -- "$4")
[[ "$image" =~ ^ghcr\.io/proyecto-infra-paralelas-distribuidas/facturacion-liquidacion@sha256:[a-f0-9]{64}$ ]] ||
  fail 'La imagen debe fijarse a un digest del paquete GHCR del equipo.'
[[ "$git_sha" =~ ^[a-f0-9]{40}$ ]] || fail 'Se requiere el SHA Git completo.'
[[ "$expected_version" =~ ^[0-9][A-Za-z0-9_.-]{0,63}$ ]] || fail 'Se requiere la versión esperada.'
iniciar
[[ "$(stat -c %a .env)" = 600 ]] || fail 'El .env existente debe tener permisos 600.'
[[ "$(stat -c %a "$backup")" = 700 ]] || fail 'El respaldo debe tener permisos restrictivos.'
service=${API_SERVICE:-api}
[[ -z "$(dc ps --status running -q watchtower)" ]] || fail 'Coordina la pausa de Watchtower antes de actualizar.'
dc config --quiet
app=$(contenedor "$service")
db=$(contenedor "${DB_SERVICE:-db}")
[[ -s "$backup/base.dump" && -s "$backup/roles.sql" ]] || fail 'Respaldo incompleto.'
# Verificar exclusivamente los tres archivos generados, sin confiar en rutas del checksum.
(cd "$backup" && sha256sum base.dump roles.sql origen.txt | cmp -s - SHA256SUMS) || fail 'Checksum del respaldo inválido.'
grep -Fxq "compose_project=$COMPOSE_PROJECT" "$backup/origen.txt" || fail 'Respaldo de otro proyecto.'
grep -Fxq "postgres_container=$db" "$backup/origen.txt" || fail 'El contenedor de BD cambió desde el respaldo.'
docker exec -i "$db" pg_restore --list < "$backup/base.dump" >/dev/null
previous=$(docker inspect "$app" --format '{{.Config.Image}}')
old_id=$(docker inspect "$app" --format '{{.Image}}')
old_sha=$(docker image inspect "$old_id" --format '{{range .Config.Env}}{{println .}}{{end}}' | awk -F= '$1=="GIT_SHA" {print $2}')
old_digests=$(docker image inspect "$old_id" --format '{{range .RepoDigests}}{{println .}}{{end}}' |
  awk '/^ghcr\.io\/proyecto-infra-paralelas-distribuidas\/facturacion-liquidacion@sha256:/')
if grep -Fxq "$previous" <<< "$old_digests"; then
  old_digest=$previous
elif [[ -n "$old_digests" && "$old_digests" != *$'\n'* ]]; then
  old_digest=$old_digests
else
  fail 'El digest anterior es ambiguo. Verifica la referencia exacta antes de continuar.'
fi
[[ -n "$old_digest" && "$old_sha" =~ ^[a-f0-9]{40}$ ]] ||
  fail 'No hay digest GHCR y SHA completos del contenedor anterior. Prepara rollback antes de continuar.'
echo "Anterior: referencia=$previous digest=$old_digest id=$old_id commit=$old_sha"
docker_root=$(docker info --format '{{.DockerRootDir}}')
df -h "$docker_root"
available=$(df -Pk -- "$docker_root" | awk 'NR==2 {print $4}')
(( available >= 1048576 )) || fail 'Se requiere al menos 1 GiB disponible en el disco Docker.'
docker pull --platform linux/amd64 "$image"
[[ "$(docker image inspect "$image" --format '{{.Os}}/{{.Architecture}}')" = linux/amd64 ]] ||
  fail 'Arquitectura inesperada en la imagen candidata.'
new_id=$(docker image inspect "$image" --format '{{.Id}}')
new_sha=$(docker image inspect "$image" --format '{{range .Config.Env}}{{println .}}{{end}}' | awk -F= '$1=="GIT_SHA" {print $2}')
[[ "$new_sha" = "$git_sha" ]] || fail 'GIT_SHA no coincide con el commit autorizado.'
oci_version=$(docker image inspect "$image" --format '{{with index .Config.Labels "org.opencontainers.image.version"}}{{.}}{{end}}')
[[ -z "$oci_version" || "$oci_version" = "$expected_version" ]] ||
  fail 'La versión OCI no coincide con la versión autorizada.'

# Candidato y copia privada fuera del repositorio. Compose evalúa el candidato antes de sustituir .env.
cp -- .env "$backup/env-previo-$(date -u +%Y%m%dT%H%M%S)-$$"
candidate=$(mktemp "$PROJECT_DIR/.env.candidato-XXXXXX")
trap 'rm -f -- "$candidate"' EXIT
awk -v image="$image" '
  /^IMAGEN=/ { if (!found++) print "IMAGEN=" image; next }
  { print }
  END { if (!found) print "IMAGEN=" image; if (found>1) exit 1 }
' .env > "$candidate"
docker compose --project-directory "$PROJECT_DIR" --env-file "$candidate" -p "$COMPOSE_PROJECT" config --quiet
docker compose --project-directory "$PROJECT_DIR" --env-file "$candidate" -p "$COMPOSE_PROJECT" config --images "$service" |
  grep -Fxq "$image" || fail 'Compose no selecciona el digest esperado.'
mv -- "$candidate" .env
printf 'Actualizar solo %s. En caso de fallo, consultar rollback.\n' "$service"
dc up -d --no-deps --no-build --pull never "$service"
[[ "$(contenedor "${DB_SERVICE:-db}")" = "$db" ]] || fail 'Cambió la identidad de PostgreSQL. Detenerse.'
app=$(contenedor "$service")
[[ "$(docker inspect "$app" --format '{{.Image}}')" = "$new_id" ]] || fail 'El contenedor no ejecuta la imagen verificada.'
for i in $(seq 1 30); do
  if docker exec "$app" curl -fsS --max-time 3 http://127.0.0.1:8080/health 2>/dev/null |
     python3 -c 'import json,sys; d=json.load(sys.stdin); sys.exit(not(d.get("estado")=="disponible" and d.get("baseDatos")=="ok"))' 2>/dev/null; then
    docker exec "$app" curl -fsS --max-time 3 http://127.0.0.1:8080/ |
      python3 -c 'import json,sys; d=json.load(sys.stdin); assert d["commit"]==sys.argv[1] and d["version"]==sys.argv[2]; print("Versión:",d["version"],"commit:",d["commit"])' "$git_sha" "$expected_version"
    echo "Digest instalado: $image"
    exit 0
  fi
  sleep 2
done
fail "La API no alcanzó salud. Digest anterior $old_digest. No se restauraron datos."
