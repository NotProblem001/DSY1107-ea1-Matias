#!/usr/bin/env bash
# Despliegue completo de la EA1 en AWS con un solo comando (Cognito, API Gateway, ECS, RDS y Amplify).
# Requiere en el equipo: Docker, Node 22 y credenciales en ~/.aws (todo lo demas corre en scripts/toolbox.sh).
#   ./scripts/desplegar-aws.sh            # terraform apply + backend en ECS + frontend en Amplify
#   ./scripts/desplegar-aws.sh frontend   # solo recompila y publica el frontend
#   ./scripts/desplegar-aws.sh backend    # solo reconstruye y publica el backend en ECS
#   ./scripts/desplegar-aws.sh destroy    # elimina todo lo creado por terraform/
set -euo pipefail
cd "$(dirname "$0")/.."
tb() { ./scripts/toolbox.sh "$@"; }
out() { tb terraform -chdir=terraform output -raw "$1"; }
modo="${1:-todo}"

case "$modo" in
  destroy) tb terraform -chdir=terraform destroy; exit ;;
  todo|backend|frontend) ;;
  *) echo "Uso: $0 [todo|backend|frontend|destroy]" >&2; exit 1 ;;
esac

if [ "$modo" = todo ]; then
  echo "==> 1/3 Infraestructura (terraform apply, ~10 min por RDS)"
  tb terraform -chdir=terraform init -input=false >/dev/null
  tb terraform -chdir=terraform apply -input=false
fi

if [ "$modo" != frontend ]; then
  echo "==> 2/3 Backend: imagen a ECR, servicio ECS y API Gateway"
  tb ./scripts/publicar-ecs.sh
fi

if [ "$modo" != backend ]; then
  echo "==> 3/3 Frontend: config.json, build y Amplify"
  url_amplify="$(out amplify_url)"
  tb env REGION="${AWS_REGION:-us-east-1}" COGNITO_DOMAIN="$(out cognito_domain)" CLIENT_ID="$(out cognito_client_id)" \
    REDIRECT_URI="$url_amplify/" API_URL="$(out api_endpoint)" EXIGIR_HTTPS=1 bash scripts/config-frontend.sh
  (cd frontend && { [ -d node_modules ] || npm ci; } && npm run build)
  tb bash scripts/publicar-amplify.sh "$(out amplify_app_id)" main frontend/dist
  echo
  echo "Frontend: $url_amplify"
  echo "API:      $(out api_endpoint)"
fi
