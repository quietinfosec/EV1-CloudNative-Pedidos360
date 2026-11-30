$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$compose = Join-Path $root 'docker-compose.kafka-load.yml'
Push-Location $root
try {
    $id = docker compose -p pedidos360-kafka-load -f $compose --profile test ps -q kafka-load
    if ($LASTEXITCODE -ne 0 -or -not $id) { throw 'Kafka de carga no esta iniciado' }
    $health = docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' $id
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo inspeccionar Kafka de carga' }
    Write-Host "kafka-load: $health"
    if ($health -ne 'healthy') { throw 'Kafka de carga no esta healthy' }
    foreach ($topic in @('lab.load.pedidos.eventos', 'lab.load.productos.eventos', 'lab.load.pedidos.eventos.DLT', 'lab.load.productos.eventos.DLT', 'lab.load.pedidos.analytics')) {
        $description = docker compose -p pedidos360-kafka-load -f $compose --profile test exec -T kafka-load /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka-load:9092 --describe --topic $topic
        if ($LASTEXITCODE -ne 0) { throw "No se pudo describir $topic" }
        $text = $description -join "`n"
        Write-Host $text
        if ($text -notmatch 'PartitionCount:\s*3(?:\s|$)' -or $text -notmatch 'ReplicationFactor:\s*1(?:\s|$)') { throw "Configuracion incorrecta: $topic" }
    }
} finally { Pop-Location }
