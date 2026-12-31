#!/usr/bin/env bash
# Executed on EC2 from a unique directory transferred by GitHub Actions.
set -Eeuo pipefail
umask 077
stage=$(cd "$(dirname "$0")" && pwd)
root="$HOME/stockflow"
mon="$HOME/monitoring"
cd "$root"
[[ "$stage" =~ ^"$root"/incoming-[0-9]+-[0-9]+$ ]] || exit 1
trap 'rm -f "$stage/.env" "$stage/initial.env"' EXIT
exec 9>.deployment.lock
flock -n 9 || { echo "Another deployment is running"; exit 1; }
sha=$1
[[ $sha =~ ^[0-9a-f]{40}$ ]]
grep -Fxq "RELEASE_TAG=$sha" "$stage/release.env"
for service in frontend backend; do
  grep -Eq "^${service^^}_IMAGE=ghcr.io/sarkarsoumitro/stockflow-$service@sha256:[a-f0-9]{64}$" "$stage/release.env"
done
[[ $(wc -l < "$stage/release.env") -eq 3 ]]
mode=$(cat "$stage/mode")
files=docker-compose.yml
endpoint=
case "$mode" in
  off|metrics) ;;
  alerts) files+=:compose.alerts.yml ;;
  full) files+=:compose.alerts.yml:compose.observability.yml; endpoint=http://alloy:4318 ;;
  *) echo "EC2_MONITORING must be off, metrics, alerts or full"; exit 1 ;;
esac

# Leave TaskBoard and other applications untouched.
if docker ps --filter label=com.docker.compose.project=app -q | grep -q .; then
  echo "TaskBoard is running. Stop it before deploying StockFlow."
  exit 1
fi
command -v curl >/dev/null
docker compose version
mkdir -p releases "$mon"
if [[ ! -f .env ]]; then
  email=$(cat "$stage/admin-email")
  [[ $email =~ ^[a-zA-Z0-9._+-]+@[a-zA-Z0-9.-]+$ ]]
  if docker volume inspect stockflow-ec2_postgres_data >/dev/null 2>&1; then
    echo "Existing database volume found. Restore its original .env first."
    exit 1
  fi
  {
    grep -vE '^(ADMIN_EMAIL|ADMIN_PASSWORD|JWT_SECRET|POSTGRES_PASSWORD)=' "$stage/.env.example"
    echo "ADMIN_EMAIL=$email"
    for key in ADMIN_PASSWORD JWT_SECRET POSTGRES_PASSWORD; do
      secret=$(openssl rand -hex 32)
      printf '%s=%s\n' "$key" "$secret"
    done
  } > "$stage/initial.env"
  mv "$stage/initial.env" .env
fi
grep -Fxq 'DOMAIN=stock99.duckdns.org' .env || { echo "Check DOMAIN in server .env"; exit 1; }
chmod 600 .env
# Never source a dotenv file as shell code. Pin both images to published digests.
{
  grep -vE '^(RELEASE_TAG|FRONTEND_IMAGE|BACKEND_IMAGE|STOCKFLOW_OTLP)=' .env
  cat "$stage/release.env"
  echo "STOCKFLOW_OTLP=$endpoint"
} > "$stage/.env"
candidate=(docker compose --env-file "$stage/.env" -f "$stage/docker-compose.yml")
"${candidate[@]}" config --quiet
# Public GHCR packages must not inherit another project's saved registry login.
# A fresh CLI config still talks to the same Docker daemon and image cache.
(
  registry_config=$(mktemp -d)
  trap 'rmdir "$registry_config"' EXIT
  for service in frontend backend; do
    image=$(sed -n "s/^${service^^}_IMAGE=//p" "$stage/release.env")
    echo "Pulling public $service release $image"
    docker --config "$registry_config" pull "$image"
  done
)
"${candidate[@]}" pull --policy missing postgres caddy

previous="$root/releases/last-good"
activate() {
  local source=$1
  for name in docker-compose.yml Caddyfile .env; do
    install -m 600 "$source/$name" "$root/$name.next" || return 1
    mv "$root/$name.next" "$root/$name" || return 1
  done
  docker compose up -d --no-build --wait --wait-timeout 150 || return 1
  for attempt in {1..24}; do
    if curl -fsS --max-time 5 --resolve stock99.duckdns.org:443:127.0.0.1 https://stock99.duckdns.org/ -o /dev/null &&
       curl -fsS --max-time 5 --resolve stock99.duckdns.org:443:127.0.0.1 https://stock99.duckdns.org/api/v1/health | grep -Eq '"status"[[:space:]]*:[[:space:]]*"UP"'; then
      return 0
    fi
    sleep 5
  done
  return 1
}
if ! activate "$stage"; then
  echo "Deployment failed"
  if [[ -f "$previous/release.env" ]]; then
    echo "Restoring previous successful application images"
    {
      grep -vE '^(RELEASE_TAG|FRONTEND_IMAGE|BACKEND_IMAGE|STOCKFLOW_OTLP)=' .env
      cat "$previous/release.env"
    } > "$previous/.env"
    activate "$previous" && echo "Rollback healthy" || echo "Rollback failed. Inspect EC2 logs."
    rm -f "$previous/.env"
  else
    echo "No previous successful release. Inspect EC2 logs."
  fi
  exit 1
fi
mkdir -p "releases/$sha"
cp "$stage"/{docker-compose.yml,Caddyfile,release.env} "releases/$sha/"
echo "STOCKFLOW_OTLP=$endpoint" >> "releases/$sha/release.env"
ln -sfn "$sha" "$previous"
rm -f "$stage/.env"
echo "Healthy StockFlow release $sha at https://stock99.duckdns.org"

# Monitoring failure must not roll back a healthy application.
cd "$mon"
if [[ -f docker-compose.yml && -f .env ]]; then
  if [[ $mode == off ]]; then docker compose stop; exit 0; fi
  active=$(docker compose config --services)
  for svc in alloy tempo loki mailpit alertmanager; do
    if grep -qx "$svc" <<< "$active" && [[ $mode != full ]] && [[ $mode == metrics || $svc =~ ^(alloy|tempo|loki)$ ]]; then docker compose stop "$svc"; fi
  done
fi
if [[ $mode != off ]]; then
  # Bind-mounted configuration must be readable by the images' non-root UIDs.
  # Only the public files shipped by CI get this mode. Keep .env owner-only.
  chmod 700 "$mon"
  for config in "$stage"/monitoring/*; do
    case "${config##*/}" in
      *.yml|*.json|config.alloy) cp "$config" .; chmod 0644 "${config##*/}" ;;
      *) echo "Unexpected monitoring file"; exit 1 ;;
    esac
  done
  if [[ ! -f .env ]]; then
    secret=$(openssl rand -hex 32)
    printf 'GRAFANA_PASSWORD=%s\n' "$secret" > .env
  fi
  sed -i '/^COMPOSE_FILE=/d' .env
  printf 'COMPOSE_FILE=%s\n' "$files" >> .env
  chmod 600 .env
  docker compose config --quiet
  # Include readiness diagnostics in Actions without printing environment values.
  if ! docker compose up -d --no-build --wait --wait-timeout 180; then
    docker compose ps -a
    docker compose logs --no-color --tail=40 prometheus
    for service in prometheus grafana; do
      container=$(docker compose ps -aq "$service")
      if [[ -n "$container" ]]; then
        docker inspect --format '{{.Name}} OOMKilled={{.State.OOMKilled}} ExitCode={{.State.ExitCode}} {{if .State.Health}}{{range .State.Health.Log}}{{.Output}}{{end}}{{end}}' "$container"
      fi
    done
    exit 1
  fi
  echo "Monitoring mode: $mode"
fi
