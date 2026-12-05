#!/usr/bin/env bash
# Diagnóstico de solo lectura, capturar la salida en un archivo privado fuera del repositorio.
set -euo pipefail
source "$(dirname -- "${BASH_SOURCE[0]}")/comun.sh"
case "${1:-}" in antes|durante|despues|diagnostico) ;; *) fail 'Uso: evidencia.sh {diagnostico|antes|durante|despues}';; esac
iniciar
dc config --quiet
app=$(contenedor "${API_SERVICE:-api}")
db=$(contenedor "${DB_SERVICE:-db}")
date -Is
printf 'Fase=%s proyecto=%s\n' "$1" "$COMPOSE_PROJECT"
awk -F= '$1=="PRETTY_NAME"{print}' /etc/os-release
uname -m
printf 'CPU lógicas: '; getconf _NPROCESSORS_ONLN
free -m
swapon --show
df -h -- "$PROJECT_DIR"
docker_root=$(docker info --format '{{.DockerRootDir}}')
if [[ -d "$docker_root" ]]; then
  df -h -- "$docker_root"
else
  echo 'El directorio raíz del daemon Docker no está visible en este host (p. ej., Docker Desktop).'
fi
docker version --format 'Docker {{.Server.Version}}'
docker compose version
dc ps --all
docker inspect "$app" "$db" --format '{{.Name}} ref={{.Config.Image}} id={{.Image}} memoria={{.HostConfig.Memory}} restart={{.HostConfig.RestartPolicy.Name}} OOM={{.State.OOMKilled}} reinicios={{.RestartCount}} redes={{range $n,$v := .NetworkSettings.Networks}}{{$n}} {{end}} mounts={{range .Mounts}}{{.Type}}:{{.Name}}:{{.Destination}} {{end}}'
for id in "$app" "$db"; do
  docker image inspect "$(docker inspect "$id" --format '{{.Image}}')" --format '{{.Os}}/{{.Architecture}} {{json .RepoDigests}}'
  docker port "$id"
done
docker stats --no-stream "$app" "$db"
for route in /health /; do
  docker exec "$app" curl -sS --max-time 4 -w '\nHTTP %{http_code}\n' "http://127.0.0.1:8080$route"
done
echo 'Eventos de dependencias reducidos a campos de correlación, sin URL ni cuerpo:'
dc logs --since 10m --no-color --no-log-prefix "${API_SERVICE:-api}" | python3 -c '
import json,re,sys
for line in sys.stdin:
 match=re.search(r"\{.*\}",line)
 if not match: continue
 try: item=json.loads(match.group())
 except ValueError: continue
 if item.get("evento")!="llamada_dependencia": continue
 safe={}
 for key in ("requestId","requestIdProveedor","proveedor","estado","intento","duracionMs"):
  value=item.get(key)
  if isinstance(value,int) or isinstance(value,str) and re.fullmatch(r"[A-Za-z0-9_.:-]{1,96}",value): safe[key]=value
 print(json.dumps(safe))
'
