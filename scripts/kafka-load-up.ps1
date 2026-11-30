$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$compose = Join-Path $root 'docker-compose.kafka-load.yml'
Push-Location $root
try {
    docker compose -p pedidos360-kafka-load -f $compose --profile test up -d kafka-load
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo iniciar Kafka de carga' }
    $id = docker compose -p pedidos360-kafka-load -f $compose --profile test ps -q kafka-load
    if ($LASTEXITCODE -ne 0 -or -not $id) { throw 'Kafka de carga no esta iniciado' }
    $health = 'unknown'
    for ($i = 0; $i -lt 90; $i++) {
        $health = docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' $id
        if ($LASTEXITCODE -ne 0) { throw 'No se pudo inspeccionar Kafka de carga' }
        if ($health -in @('healthy', 'unhealthy', 'none')) { break }
        Start-Sleep -Seconds 2
    }
    if ($health -ne 'healthy') { throw "Kafka de carga no esta healthy: $health" }
    # --if-not-exists evita cambiar configuracion o retencion de topics existentes.
    foreach ($topic in @('lab.load.pedidos.eventos', 'lab.load.productos.eventos', 'lab.load.pedidos.eventos.DLT', 'lab.load.productos.eventos.DLT', 'lab.load.pedidos.analytics')) {
        docker compose -p pedidos360-kafka-load -f $compose --profile test exec -T kafka-load /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-load:9092 --create --if-not-exists --topic $topic --partitions 3 --replication-factor 1 --config retention.ms=86400000 --config retention.bytes=1073741824
        if ($LASTEXITCODE -ne 0) { throw "No se pudo crear o comprobar $topic" }
    }
    & "$PSScriptRoot/kafka-load-status.ps1"
} finally { Pop-Location }
