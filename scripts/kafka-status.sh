#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
compose=(docker compose --profile kafka)
for service in kafka kafka-ui; do
  id="$("${compose[@]}" ps -q "$service")"
  [[ -n "$id" ]] || { echo "$service no esta iniciado" >&2; exit 1; }
  health="$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$id")"
  echo "$service: $health"
  [[ "$health" == healthy ]] || { echo "$service no esta healthy" >&2; exit 1; }
done
echo 'Listeners publicados:'
docker inspect -f '{{json .NetworkSettings.Ports}}' "$("${compose[@]}" ps -q kafka)"
echo 'Listeners anunciados:'
docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' "$("${compose[@]}" ps -q kafka)" | grep -i 'ADVERTISED_LISTENERS=' || { echo 'No se encontraron listeners anunciados en el entorno' >&2; exit 1; }
for topic in pedidos.eventos productos.eventos pedidos.eventos.DLT productos.eventos.DLT pedidos.analytics; do
  description="$("${compose[@]}" exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --describe --topic "$topic")"
  echo "$description"
  echo "$description" | grep -Eq 'PartitionCount:[[:space:]]*3([[:space:]]|$)' && echo "$description" | grep -Eq 'ReplicationFactor:[[:space:]]*1([[:space:]]|$)' || { echo "Configuracion incorrecta: $topic" >&2; exit 1; }
done
