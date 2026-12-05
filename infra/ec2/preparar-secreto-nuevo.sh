#!/usr/bin/env bash
# Preparación local o remota autorizada. No arranca Docker ni modifica Terraform.
set -euo pipefail
umask 077
fail() { printf 'Error: %s\n' "$*" >&2; exit 1; }
[[ $# = 3 && "$1" = --instalacion-nueva && "$2" = /* && "$3" = /* ]] ||
  fail 'Uso: preparar-secreto-nuevo.sh --instalacion-nueva /ruta/privada/.env /pgdata/verificado'
target=$2
data=$3
[[ ! -L "$target" && ! -L "$data" ]] || fail 'No usar enlaces simbólicos.'
[[ "$(basename -- "$target")" = .env ]] || fail 'El archivo debe llamarse .env.'
parent=$(realpath -e -- "$(dirname -- "$target")")
repo=$(realpath -- "$(dirname -- "${BASH_SOURCE[0]}")/../..")
[[ "$parent/" != "$repo/"* && "$(stat -c %a "$parent")" = 700 ]] ||
  fail 'Usa un directorio privado fuera del repositorio, con modo 700.'
target="$parent/.env"
if [[ -e "$target" ]]; then
  [[ -f "$target" && ! -L "$target" && "$(stat -c %a "$target")" = 600 ]] ||
    fail 'El .env existente requiere revisión de tipo y permisos.'
  awk '/^DB_PASSWORD=/{n++; if (length($0)>12 && $0 !~ /\r$/) valid++} END{exit !(n==1 && valid==1)}' "$target" ||
    fail 'La credencial existente requiere revisión.'
  echo 'Archivo existente reutilizado sin rotación.'
  exit 0
fi
[[ -d "$data" && -z "$(find "$data" -mindepth 1 -maxdepth 1 -print -quit)" ]] ||
  fail 'PGDATA no es un directorio vacío verificado. Recupera la credencial original.'
tmp=$(mktemp "$parent/.env.nuevo-XXXXXX")
trap 'rm -f -- "$tmp"' EXIT
{
  printf 'DB_NAME=liquidacion\nDB_USER=liquidacion\nDB_PASSWORD='
  openssl rand -hex 24 | tr -d '\n'
  printf '\nURL_REPORTES=\nURL_MANTENIMIENTO=\n'
} > "$tmp"
ln -- "$tmp" "$target" || fail 'El destino ya existe o el sistema de archivos impide publicación segura.'
echo 'Archivo nuevo creado con modo 600 y URLs vacías.'
