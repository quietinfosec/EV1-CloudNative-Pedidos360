#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
compose=(docker compose --profile kafka)
if ! docker network inspect pedidos360-network >/dev/null 2>&1; then
  docker network create pedidos360-network >/dev/null || docker network inspect pedidos360-network >/dev/null
fi
"${compose[@]}" up -d --no-deps kafka kafka-ui
for service in kafka kafka-ui; do
  id="$("${compose[@]}" ps -q "$service")"
  [[ -n "$id" ]] || { echo "$service no fue iniciado" >&2; exit 1; }
  health=unknown
  for ((i=0; i<90; i++)); do
    health="$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$id")"
    [[ "$health" == healthy ]] && break
    [[ "$health" == unhealthy || "$health" == none ]] && break
    sleep 2
  done
  [[ "$health" == healthy ]] || { echo "$service no esta healthy: $health" >&2; exit 1; }
done
for topic in pedidos.eventos productos.eventos pedidos.eventos.DLT productos.eventos.DLT pedidos.analytics; do
  "${compose[@]}" exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --create --if-not-exists --topic "$topic" --partitions 3 --replication-factor 1
done
bash "$ROOT/scripts/kafka-status.sh"
