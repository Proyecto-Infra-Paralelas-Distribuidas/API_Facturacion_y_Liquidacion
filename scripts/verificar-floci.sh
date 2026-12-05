#!/usr/bin/env bash
set -euo pipefail
fail(){ printf 'Diagnóstico: %s\n' "$*" >&2; exit 1; }
evaluar(){
  [[ "$1" = registrado ]] || fail 'Estado Terraform incompleto.'
  [[ "$2" = presente ]] || fail 'Rol IAM ausente o consulta fallida.'
  [[ "$3" != ausente ]] || fail 'Floci no devuelve el clúster aunque Terraform lo tiene registrado.'
  [[ "$3" = ACTIVE ]] || fail "Estado EKS: $3"
  [[ "$4" = correcto ]] || fail 'Contexto Kubernetes incorrecto.'
  [[ "$5" = correcto ]] || fail 'Kubeconfig desactualizado o destino incorrecto.'
  echo 'Estado, rol, clúster activo y kubeconfig concuerdan.'
}
if [[ "${1:-}" = --simular ]]; then
  [[ $# = 6 ]] || fail 'Uso: --simular estado rol cluster contexto endpoint'
  shift
  evaluar "$@"
  exit
fi
[[ $# = 0 ]] || fail 'Argumento no reconocido.'
export PATH="$HOME/.local/bin:$PATH"
export KUBECONFIG="$HOME/.config/voltrix-floci/kubeconfig"
base=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
unset AWS_PROFILE AWS_DEFAULT_PROFILE AWS_SESSION_TOKEN AWS_SECURITY_TOKEN
export AWS_EC2_METADATA_DISABLED=true AWS_DEFAULT_REGION=us-east-1 AWS_ENDPOINT_URL=http://localhost:4566 AWS_PAGER=
credentials="$HOME/.config/voltrix-floci/credenciales.json"
AWS_ACCESS_KEY_ID=$(python3 -c 'import json,sys;print(json.load(sys.stdin)["AccessKey"]["AccessKeyId"])' < "$credentials")
AWS_SECRET_ACCESS_KEY=$(python3 -c 'import json,sys;print(json.load(sys.stdin)["AccessKey"]["SecretAccessKey"])' < "$credentials")
export AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY
a(){ aws --endpoint-url http://localhost:4566 --cli-connect-timeout 5 --cli-read-timeout 10 "$@"; }
k(){ kubectl --context equipo7-floci --request-timeout=12s "$@"; }
[[ "$(a sts get-caller-identity --query Arn --output text)" = arn:aws:iam::000000000000:user/equipo7-kubectl ]] ||
  fail 'La identidad no es la emulada esperada.'
state=$(terraform -chdir="$base/infra/floci-eks" state list)
registered=incompleto
if grep -Fxq aws_iam_role.cluster <<< "$state" && grep -Fxq null_resource.cluster <<< "$state"; then registered=registrado; fi
role=ausente
arn=$(a iam get-role --role-name equipo7-liquidacion-role --query Role.Arn --output text) && role=presente
result=$(a eks describe-cluster --name equipo7-liquidacion --query 'cluster.[status,endpoint,roleArn]' --output text) || result=ausente
read -r phase endpoint role_ref <<< "$result"
context=incorrecto
[[ "$(kubectl config current-context)" = equipo7-floci ]] && context=correcto
match=incorrecto
local_config=$(k config view --minify -o jsonpath='{.clusters[0].cluster.server}' 2>/dev/null) || local_config=
[[ "$endpoint" = https://localhost:6500 && "$endpoint" = "$local_config" ]] && match=correcto
evaluar "$registered" "$role" "$phase" "$context" "$match"
[[ "$role_ref" = "$arn" ]] || fail 'El ARN asociado al clúster no coincide con el rol del equipo.'
printf 'Rol asociado: %s\n' "$arn"
k get nodes
k wait --for=condition=Ready nodes --all --timeout=12s
