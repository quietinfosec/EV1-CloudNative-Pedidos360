$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    docker compose --profile kafka stop kafka kafka-ui
    if ($LASTEXITCODE -ne 0) { throw 'No se pudieron detener los servicios Kafka' }
} finally { Pop-Location }
