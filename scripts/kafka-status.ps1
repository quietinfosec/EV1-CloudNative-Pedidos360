$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    foreach ($service in @('kafka', 'kafka-ui')) {
        $id = docker compose --profile kafka ps -q $service
        if ($LASTEXITCODE -ne 0 -or -not $id) { throw "$service no esta iniciado" }
        $health = docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' $id
        if ($LASTEXITCODE -ne 0) { throw "No se pudo inspeccionar $service" }
        Write-Host "${service}: $health"
        if ($health -ne 'healthy') { throw "$service no esta healthy" }
    }
    $id = docker compose --profile kafka ps -q kafka
    if ($LASTEXITCODE -ne 0 -or -not $id) { throw 'Kafka no esta iniciado' }
    Write-Host 'Listeners publicados:'
    docker inspect -f '{{json .NetworkSettings.Ports}}' $id
    if ($LASTEXITCODE -ne 0) { throw 'No se pudieron consultar los puertos' }
    $listeners = docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' $id
    if ($LASTEXITCODE -ne 0) { throw 'No se pudieron consultar los listeners' }
    $advertised = @($listeners | Where-Object { $_ -match 'ADVERTISED_LISTENERS=' })
    if ($advertised.Count -eq 0) { throw 'No se encontraron listeners anunciados en el entorno' }
    Write-Host 'Listeners anunciados:'
    $advertised | ForEach-Object { Write-Host $_ }
    foreach ($topic in @('pedidos.eventos', 'productos.eventos', 'pedidos.eventos.DLT', 'productos.eventos.DLT', 'pedidos.analytics')) {
        $description = docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server kafka:9092 --describe --topic $topic
        if ($LASTEXITCODE -ne 0) { throw "No se pudo describir $topic" }
        $text = $description -join "`n"
        Write-Host $text
        if ($text -notmatch 'PartitionCount:\s*3(?:\s|$)' -or $text -notmatch 'ReplicationFactor:\s*1(?:\s|$)') { throw "Configuracion incorrecta: $topic" }
    }
} finally { Pop-Location }
