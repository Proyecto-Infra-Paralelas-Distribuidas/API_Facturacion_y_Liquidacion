#!/usr/bin/env bash
set -euo pipefail

fail() { printf 'Error: %s\n' "$*" >&2; exit 1; }
case "${1:---dry-run}" in
  --dry-run) mode=dry ;;
  --apply-local) mode=apply ;;
  --help|-h)
    printf 'Uso: bash scripts/desplegar-kubernetes.sh [--dry-run|--apply-local]\n'
    printf 'Perfil local aislado. API_IMAGE elige el digest. VALIDATION_NAMESPACE=voltrix-equipo7-validacion activa la prueba aislada.\n'
    exit 0 ;;
  *) fail "Uso: $0 [--dry-run|--apply-local]" ;;
esac
(( $# <= 1 )) || fail 'Se admite un único argumento.'

export PATH="$HOME/.local/bin:$PATH"
for tool in kubectl aws python3 openssl awk tr grep; do
  command -v "$tool" >/dev/null || fail "Falta $tool."
done
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
case "${FLOCI_PROFILE:-original}" in
  original)
    access_dir="$HOME/.config/voltrix-floci"
    context=equipo7-floci
    cluster=equipo7-liquidacion
    expected_server=https://localhost:6500
    iam_user=equipo7-kubectl
    ;;
  recon)
    access_dir="${FLOCI_ACCESS_DIR:?Indica el directorio privado del clúster reconstruido}"
    context=equipo7-floci-recon
    cluster=equipo7-liquidacion-recon
    expected_server=https://localhost:6501
    iam_user=equipo7-kubectl-recon
    ;;
  *) fail 'FLOCI_PROFILE debe ser original o recon.' ;;
esac
export KUBECONFIG="$access_dir/kubeconfig"
credentials="$access_dir/credenciales.json"
[[ -r "$KUBECONFIG" && -r "$credentials" ]] || fail 'Falta el kubeconfig o la identidad emulada de Floci.'
namespace=voltrix-equipo7
if [[ -n "${VALIDATION_NAMESPACE:-}" ]]; then
  [[ "$VALIDATION_NAMESPACE" = voltrix-equipo7-validacion ]] || fail 'Namespace de validación no autorizado.'
  namespace=$VALIDATION_NAMESPACE
fi
endpoint=http://localhost:4566
repository=ghcr.io/proyecto-infra-paralelas-distribuidas/facturacion-liquidacion
image="${API_IMAGE:?Indica el digest linux/amd64 publicado en GHCR}"
[[ "$image" == "$repository"@sha256:* && "${image##*@sha256:}" =~ ^[a-f0-9]{64}$ ]] ||
  fail 'API_IMAGE debe ser un digest sha256 del repositorio GHCR del equipo.'

unset AWS_PROFILE AWS_DEFAULT_PROFILE AWS_SESSION_TOKEN AWS_SECURITY_TOKEN
export AWS_DEFAULT_REGION=us-east-1 AWS_EC2_METADATA_DISABLED=true AWS_ENDPOINT_URL="$endpoint" AWS_PAGER=
export AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY
AWS_ACCESS_KEY_ID=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["AccessKey"]["AccessKeyId"])' < "$credentials")
AWS_SECRET_ACCESS_KEY=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["AccessKey"]["SecretAccessKey"])' < "$credentials")
[[ -n "$AWS_ACCESS_KEY_ID" && -n "$AWS_SECRET_ACCESS_KEY" ]] || fail 'Credenciales emuladas incompletas.'

k() { kubectl --context "$context" --request-timeout=15s "$@"; }
n() { k --namespace "$namespace" "$@"; }
[[ "$(kubectl config current-context)" == "$context" ]] || fail 'Contexto actual inesperado.'
# Validar el destino antes de disparar la autenticación del kubeconfig.
[[ "$(k config view --minify -o jsonpath='{.clusters[0].cluster.server}')" == "$expected_server" ]] ||
  fail 'El kubeconfig no apunta al Kubernetes local esperado.'
[[ "$(aws --endpoint-url "$endpoint" --cli-connect-timeout 5 --cli-read-timeout 10 sts get-caller-identity --query Arn --output text)" == "arn:aws:iam::000000000000:user/$iam_user" ]] ||
  fail 'Identidad IAM emulada inesperada.'
[[ "$(aws --endpoint-url "$endpoint" --cli-connect-timeout 5 --cli-read-timeout 10 eks describe-cluster --name "$cluster" --query 'cluster.[status,endpoint]' --output text)" == "$(printf 'ACTIVE\t%s' "$expected_server")" ]] ||
  fail 'El clúster emulado no está activo en el endpoint esperado.'
k wait --for=condition=Ready nodes --all --timeout=15s
[[ "$(k get nodes -o jsonpath='{.items[*].status.nodeInfo.architecture}')" == amd64 ]] ||
  fail 'Se espera un único nodo amd64 para el digest de plataforma elegido.'

# Renderizar desde un único manifiesto, sin cambiar el archivo del repositorio.
render_api() {
  awk -v image="$image" -v replicas="$1" '
    /^  replicas:/ { $0="  replicas: " replicas; r++ }
    /^          image:/ { $0="          image: " image; i++ }
    { print }
    END { if (r!=1 || i!=1) exit 1 }
  ' k8s/api.yaml
}

namespace_resource=$(k get namespace "$namespace" --ignore-not-found -o name)
flags=()
if [[ "$mode" == dry ]]; then
  flags=(--dry-run=server)
fi
# Nunca aplicar al perfil local las URLs de integración del manifiesto fuente.
render_configmap() {
  awk '
    /^  URL_REPORTES:/ { $0="  URL_REPORTES: \"\""; reportes++ }
    /^  URL_MANTENIMIENTO:/ { $0="  URL_MANTENIMIENTO: \"\""; mantenimiento++ }
    { print }
    END { if (reportes!=1 || mantenimiento!=1) exit 1 }
  ' k8s/configmap.yaml
}
configmap=$(render_configmap) || fail 'Faltan claves únicas de dependencias en el ConfigMap.'
printf 'Perfil local aislado. Imagen API: %s\n' "$image"
if [[ "$namespace" = voltrix-equipo7-validacion ]]; then
  if [[ -n "$namespace_resource" ]]; then
    [[ "$(k get namespace "$namespace" -o jsonpath='{.metadata.labels.voltrix-phase}')" = fase8 ]] ||
      fail 'El namespace de validación existe sin la etiqueta de esta prueba.'
  fi
  printf 'apiVersion: v1\nkind: Namespace\nmetadata:\n  name: %s\n  labels:\n    voltrix-phase: fase8\n' "$namespace" |
    k apply "${flags[@]}" -f -
else
  k apply "${flags[@]}" -f k8s/namespace.yaml
fi

if [[ "$mode" == dry && -z "$namespace_resource" ]]; then
  n apply --dry-run=client -f - -f k8s/db.yaml <<< "$configmap"
  render_api 2 | n apply --dry-run=client -f -
  printf 'Namespace ausente. Los objetos namespaced solo se validaron en cliente.\n'
  exit 0
fi

secret=$(n get secret liquidacion-secret --ignore-not-found -o name)
if [[ -n "$secret" ]]; then
  [[ "$(n get secret liquidacion-secret -o 'go-template={{if index .data "DB_PASSWORD"}}presente{{end}}')" == presente ]] ||
    fail 'El Secret existe pero carece de DB_PASSWORD.'
  printf 'Secret existente reutilizado.\n'
else
  db_objects=$(n get deploy,svc,pod,pvc -o name)
  if grep -Eq '(^deployment.apps/liquidacion-db$|^service/liquidacion-db$|^pod/liquidacion-db-|^persistentvolumeclaim/)' <<< "$db_objects"; then
    fail 'Hay recursos de base de datos o PVC y falta el Secret. Se requiere recuperar la credencial original.'
  fi
  if [[ "$mode" == dry ]]; then
    printf 'FICTICIO_VALIDACION' |
      n create secret generic liquidacion-secret --from-file=DB_PASSWORD=/dev/stdin --dry-run=server -o name
  else
    openssl rand -hex 24 | tr -d '\n' |
      n create secret generic liquidacion-secret --from-file=DB_PASSWORD=/dev/stdin -o name
  fi
fi

db_deployment=liquidacion-db
db_manifest=(-f k8s/db.yaml)
db_selector=$(n get svc liquidacion-db --ignore-not-found -o jsonpath='{.spec.selector.app}')
case "$db_selector" in
  ''|liquidacion-db) ;;
  liquidacion-db-persistente)
    db_deployment=liquidacion-db-persistente
    db_manifest=()
    [[ "$(n get pvc voltrix-operativo-postgres -o jsonpath='{.status.phase}')" == Bound ]] ||
      fail 'El PVC del PostgreSQL operativo debe estar Bound.'
    ;;
  *) fail "Selector PostgreSQL inesperado: $db_selector." ;;
esac
db_existing=$(n get deploy "$db_deployment" --ignore-not-found -o name)
api_existing=$(n get deploy liquidacion-api --ignore-not-found -o name)
[[ -z "$api_existing" || -n "$db_existing" ]] ||
  fail 'Existe una API pero falta PostgreSQL. Revise el estado antes de continuar.'
n apply "${flags[@]}" -f - "${db_manifest[@]}" <<< "$configmap"
if [[ "$mode" == dry ]]; then
  render_api 2 | n apply "${flags[@]}" -f -
  if [[ -z "$api_existing" ]]; then
    render_api 1 | n apply "${flags[@]}" -f -
  fi
  printf 'Dry-run completo. No se ejecutaron rollouts ni se comprobó un arranque nuevo.\n'
  exit 0
fi

kubectl --context "$context" -n "$namespace" rollout status "deploy/$db_deployment" --timeout=180s
verify_endpoints() {
  local service=$1 count=$2 observed
  n get service "$service" -o name
  for attempt in {1..8}; do
    observed=$(n get endpointslice -l "kubernetes.io/service-name=$service" -o jsonpath='{.items[*].endpoints[*].conditions.ready}')
    [[ "$observed" == "$count" ]] && return 0
    sleep 1
  done
  fail "EndpointSlice inesperado en $service: $observed."
}
verify_endpoints liquidacion-db true

if [[ -z "$api_existing" ]]; then
  printf 'Primera instalación de API: una réplica inicial antes de solicitar dos.\n'
  render_api 1 | n apply -f -
  kubectl --context "$context" -n "$namespace" rollout status deploy/liquidacion-api --timeout=180s
  verify_endpoints liquidacion-api true
elif [[ "$(n get deploy liquidacion-api -o jsonpath='{.spec.replicas}')" == 1 ]]; then
  # Si un intento quedó en una réplica, terminar ese arranque antes de escalar.
  kubectl --context "$context" -n "$namespace" rollout status deploy/liquidacion-api --timeout=180s
  verify_endpoints liquidacion-api true
fi
render_api 2 | n apply -f -
kubectl --context "$context" -n "$namespace" rollout status deploy/liquidacion-api --timeout=180s
[[ "$(n get deploy liquidacion-api -o jsonpath='{.spec.replicas}/{.status.availableReplicas}')" == 2/2 ]] ||
  fail 'La API no tiene las dos réplicas disponibles.'
verify_endpoints liquidacion-api 'true true'
n get deploy,pods,svc,endpointslice
printf 'Para probar /health: kubectl --context %s -n %s port-forward --address 127.0.0.1 svc/liquidacion-api 8081:8080\n' "$context" "$namespace"
printf 'En otra terminal: curl --fail --max-time 5 http://127.0.0.1:8081/health\n'
