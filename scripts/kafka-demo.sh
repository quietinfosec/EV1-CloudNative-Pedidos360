#!/usr/bin/env bash
set -Eeuo pipefail
# Git Bash must pass container paths and arguments verbatim to docker.exe.
export MSYS2_ARG_CONV_EXCL='*'
trap 'printf "Error en la demo (linea %s).\n" "$LINENO" >&2' ERR

die() { printf '%s\n' "$*" >&2; exit 1; }
usage() {
  cat <<'EOF'
Uso: kafka-demo.sh ha|zk ACCION [ARGUMENTOS]
  start | stop | health
  topics [TOPIC]                 lista o describe
  create TOPIC                   crea 3 particiones, RF=3, minISR=2
  produce TOPIC MENSAJE [KEY]    una linea, acks=all
  consume-keys TOPIC [N [GRUPO]] imprime particion, offset y key
  consume TOPIC [N [GRUPO]]      desde inicio si no hay offsets, por defecto N=1
  lag GRUPO
  keys                           verifica keys, offsets y 3 particiones
  failover --confirm             detiene solo al lider y luego lo restaura
EOF
}
if [[ ${1:-} == --ps-argv ]]; then
  [[ $# == 3 && $2 =~ ^PEDIDOS360_KAFKA_DEMO_[a-f0-9]{32}$ && $3 =~ ^(0|[1-9][0-9]?)$ ]] || die 'Argumentos internos invalidos.'
  ps_args=()
  for ((i=0;i<$3;i++)); do
    key=${2}_$i
    value=${!key}
    ps_args+=("${value:1}")
    unset "$key"
  done
  set -- "${ps_args[@]}"
fi
if [[ ${1:-} == --help ]]; then usage; exit 0; fi
root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
if [[ ${OSTYPE:-} == msys* ]]; then root=$(cygpath -am "$root"); fi
mode=${1:-}; action=${2:-}; [[ $# -ge 2 ]] || { usage >&2; exit 2; }; shift 2
case $mode in
  ha) brokers=(kafka-ha-1 kafka-ha-2 kafka-ha-3); services=("${brokers[@]}" kafka-ui); prefix=/opt/kafka/bin/; suffix=.sh ;;
  zk) brokers=(broker1 broker2 broker3); services=(zk1 zk2 zk3 "${brokers[@]}" kafka-ui); prefix=; suffix= ;;
  *) die 'Modo esperado: ha o zk.' ;;
esac
compose() {
  docker compose --project-directory "$root" -p "pedidos360-kafka-$mode" -f "$root/docker-compose.kafka-$mode.yml" "$@"
}
healthy() {
  local id
  id=$(compose ps --status running -q "$1") && [[ -n $id ]] &&
    [[ $(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{end}}' "$id") == healthy ]]
}
select_client() {
  local service
  for service in "${brokers[@]}"; do
    if healthy "$service"; then client=$service; return; fi
  done
  die 'Sin broker sano; ejecute start o revise health.'
}
kafka() {
  local tool=$1; shift
  compose exec -T -e 'KAFKA_HEAP_OPTS=-Xms32m -Xmx192m' "$client" "${prefix}kafka-${tool}${suffix}" --bootstrap-server 127.0.0.1:9092 "$@"
}
name() { [[ $1 =~ ^[a-zA-Z0-9][a-zA-Z0-9._-]{0,248}$ ]] || die "Nombre invalido: $1"; }
count_args() { (( $1 >= $2 && $1 <= $3 )) || { usage >&2; exit 2; }; }
create() { kafka topics --create --if-not-exists --topic "$1" --partitions "$2" --replication-factor 3 --config min.insync.replicas=2 --config unclean.leader.election.enable=false; }
produce() {
  [[ $2 && $2 != *$'\n'* && $2 != *$'\r'* ]] || die 'Se requiere un mensaje no vacio de una sola linea.'
  local record=$2 parser=()
  if (( $# == 3 )); then
    [[ $3 && $3 != *$'\t'* && $3 != *$'\n'* && $3 != *$'\r'* ]] || die 'Key no vacia, sin tabuladores ni saltos de linea.'
    record=$3$'\t'$2
    parser=(--property parse.key=true)
  fi
  printf '%s\n' "$record" | kafka console-producer "${parser[@]}" --topic "$1" --sync --producer-property acks=all --producer-property enable.idempotence=true --producer-property max.block.ms=15000 --producer-property request.timeout.ms=10000 --producer-property delivery.timeout.ms=20000
}
consume() {
  local topic_name=$1 limit=$2 group=$3; shift 3
  kafka console-consumer --topic "$topic_name" --group "$group" --from-beginning --max-messages "$limit" --timeout-ms 30000 --consumer-property auto.commit.interval.ms=100 "$@"
}
health() {
  compose ps -a "${services[@]}"
  local service
  for service in "${services[@]}"; do
    if [[ $service == kafka-ui ]]; then
      local id status
      id=$(compose ps --status running -q "$service")
      [[ -n $id ]] || die "Servicio no iniciado: $service"
      status=$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$id")
      [[ $status == healthy || $status == none ]] || die "Servicio no sano: $service ($status)"
    else
      healthy "$service" || die "Servicio no sano: $service"
    fi
  done
  select_client
  kafka topics --list >/dev/null
  printf 'Consulta Kafka OK; tres brokers con healthcheck sano.\n'
  if [[ $mode == ha ]]; then kafka metadata-quorum describe --status; fi
}
# Read the partition row, not the topic header. Require exactly one matching row.
partition_state() {
  kafka topics --describe --topic "$topic" | awk '
    {l=""; r=""; s=""; for(i=1;i<NF;i++) {
      if($i=="Leader:") l=$(i+1); if($i=="Replicas:") r=$(i+1); if($i=="Isr:") s=$(i+1)
    } if(l!="" && r!="" && s!="") {print l, r, s; n++}}
    END {exit n != 1}'
}
wait_partition() {
  local required=$1 excluded=${2:-} snapshot leader replicas isr i
  for ((i=1;i<=20;i++)); do
    if snapshot=$(partition_state); then
      read -r leader replicas isr <<< "$snapshot"
      if [[ $leader =~ ^[123]$ && $leader != "$excluded" && $replicas =~ ^[123],[123],[123]$ && ",$isr," == *",$leader,"* ]]; then
        if [[ $required == 3 && ",$isr," == *,1,* && ",$isr," == *,2,* && ",$isr," == *,3,* ]] ||
           [[ $required == 2 && $isr =~ ^[123],[123]$ && ",$isr," != *",$excluded,"* ]]; then
          printf 'Leader=%s Replicas=%s ISR=%s\n' "$leader" "$replicas" "$isr"
          return
        fi
      fi
    fi
    sleep 2
  done
  die "No se alcanzo ISR=$required para $topic."
}
restore() {
  if [[ -n ${victim:-} ]]; then
    printf 'Restaurando %s...\n' "$victim" >&2
    compose start "$victim" || { printf 'Recuperacion manual: kafka-demo.sh %s start\n' "$mode" >&2; return 1; }
    victim=
  fi
}
failover() {
  health
  local token="$(date -u +%Y%m%dT%H%M%S)-$$-$RANDOM" before leader survivor received
  topic="demo-failover-$token"
  victim=
  trap 'rc=$?; restore || rc=1; exit "$rc"' EXIT
  trap 'exit 130' INT
  trap 'exit 143' TERM
  create "$topic" 1
  printf 'Topic: %s\nAntes:\n' "$topic"
  before=$(wait_partition 3)
  printf '%s\n' "$before"
  leader=${before#Leader=}; leader=${leader%% *}
  produce "$topic" "antes-$token"
  # Initialize __consumer_offsets while all three brokers are available.
  received=$(consume "$topic" 1 "demo-prime-$token")
  [[ $received == "antes-$token" ]] || die 'No se verifico el marcador inicial.'
  survivor=${brokers[$((leader % 3))]}
  for broker in "${brokers[@]}"; do healthy "$broker" || die "Failover cancelado: $broker no sano."; done
  victim=${brokers[$((leader - 1))]}
  printf 'Deteniendo solo %s; cliente en %s.\n' "$victim" "$survivor"
  compose stop -t 10 "$victim"
  client=$survivor
  printf 'Durante:\n'
  wait_partition 2 "$leader"
  produce "$topic" "durante-$token"
  received=$(consume "$topic" 2 "demo-$token")
  printf '%s\n' "$received"
  [[ $received == "antes-$token"$'\n'"durante-$token" ]] || die 'No se verificaron ambos mensajes en orden.'
  kafka consumer-groups --describe --group "demo-$token"
  restore
  printf 'Despues:\n'
  wait_partition 3
  printf 'Failover verificado: dos mensajes, ISR restaurado; topic conservado.\n'
}
case $action in
  start) count_args "$#" 0 0; compose up -d --no-recreate --wait --wait-timeout 420 "${services[@]}"; health ;;
  stop) count_args "$#" 0 0; compose stop "${services[@]}" ;;
  health) count_args "$#" 0 0; health ;;
  topics) count_args "$#" 0 1; select_client; if (( $# )); then name "$1"; kafka topics --describe --topic "$1"; else kafka topics --list; fi ;;
  create) count_args "$#" 1 1; name "$1"; select_client; create "$1" 3; kafka topics --describe --topic "$1" ;;
  produce) count_args "$#" 2 3; name "$1"; select_client; produce "$@" ;;
  consume|consume-keys)
    count_args "$#" 1 3; name "$1"; n=${2:-1}; group=${3:-demo-read-$(date +%s)-$$}; name "$group"
    [[ $n =~ ^[1-9][0-9]{0,3}$ ]] || die 'N debe ser 1..9999.'
    select_client; format=()
    if [[ $action == consume-keys ]]; then format=(--property print.partition=true --property print.offset=true --property print.key=true); fi
    consume "$1" "$n" "$group" "${format[@]}" ;;
  lag) count_args "$#" 1 1; name "$1"; select_client; kafka consumer-groups --describe --group "$1" ;;
  keys) count_args "$#" 0 0; bash "$(dirname -- "${BASH_SOURCE[0]}")/kafka-demo-keys.sh" "$mode" ;;
  failover) [[ $# == 1 && $1 == --confirm ]] || die 'Use failover --confirm solo en este cluster de demo.'; failover ;;
  *) usage >&2; exit 2 ;;
esac
