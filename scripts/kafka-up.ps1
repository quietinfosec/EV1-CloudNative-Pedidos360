$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    docker network inspect pedidos360-network *> $null
    if ($LASTEXITCODE -ne 0) {
        docker network create pedidos360-network
        if ($LASTEXITCODE -ne 0) {
            docker network inspect pedidos360-network *> $null
            if ($LASTEXITCODE -ne 0) { throw 'No se pudo crear la red pedidos360-network' }
        }
    }
    docker compose --profile kafka up -d --no-deps kafka kafka-ui
    if ($LASTEXITCODE -ne 0) { throw 'No se pudieron iniciar los servicios Kafka' }
    foreach ($service in @('kafka', 'kafka-ui')) {
        $id = docker compose --profile kafka ps -q $service
        if ($LASTEXITCODE -ne 0 -or -not $id) { throw "$service no fue iniciado" }
        $health = 'unknown'
        for ($i = 0; $i -lt 90; $i++) {
            $health = docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' $id
            if ($LASTEXITCODE -ne 0) { throw "No se pudo inspeccionar $service" }
            if ($health -in @('healthy', 'unhealthy', 'none')) { break }
            Start-Sleep -Seconds 2
        }
        if ($health -ne 'healthy') { throw "${service} no esta healthy: $health" }
    }
    foreach ($topic in @('pedidos.eventos', 'productos.eventos', 'pedidos.eventos.DLT', 'productos.eventos.DLT', 'pedidos.analytics')) {
        docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --create --if-not-exists --topic $topic --partitions 3 --replication-factor 1
        if ($LASTEXITCODE -ne 0) { throw "No se pudo crear $topic" }
    }
    & "$PSScriptRoot/kafka-status.ps1"
} finally { Pop-Location }
