#!/usr/bin/env bash
set -euo pipefail
mode=${1:-}
[[ $# == 1 && ( $mode == ha || $mode == zk ) ]] || { echo 'Uso: kafka-demo-keys.sh ha|zk' >&2; exit 2; }
demo() { bash "$(dirname -- "${BASH_SOURCE[0]}")/kafka-demo.sh" "$mode" "$@"; }
token=$(date -u +%Y%m%dT%H%M%S)-$$-$RANDOM
topic=demo-keys-$token
group=demo-read-$token
demo create "$topic"
demo produce "$topic" primero f
demo produce "$topic" segundo a
demo produce "$topic" tercero b
demo produce "$topic" cuarto f
rows=$(demo consume-keys "$topic" 4 "$group")
printf '%s\n' "$rows"
awk -F '\t' '
  $1=="Partition:0" && $2=="Offset:0" && $3=="f" && $4=="primero" {a++}
  $1=="Partition:1" && $2=="Offset:0" && $3=="a" && $4=="segundo" {b++}
  $1=="Partition:2" && $2=="Offset:0" && $3=="b" && $4=="tercero" {c++}
  $1=="Partition:0" && $2=="Offset:1" && $3=="f" && $4=="cuarto" {d++}
  END {exit !(NR==4 && a==1 && b==1 && c==1 && d==1)}' <<< "$rows"
demo lag "$group"
printf '\nKeys verificadas en tres particiones; key f conserva orden en particion 0.\n'
