<#
Consulta de solo lectura; no produce mensajes ni modifica offsets.
Ejemplo: ./scripts/kafka-lag.ps1 -BootstrapServer kafka:9092 -Group analytics -Topics pedidos.eventos,productos.eventos
El bootstrap debe ser accesible desde el contenedor Kafka. La salida muestra offsets,
lag y asignaciones del grupo; los valores pueden cambiar durante la consulta.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][ValidateNotNullOrEmpty()][string]$Group,
    [Parameter(Mandatory = $true)][ValidateNotNullOrEmpty()][string[]]$Topics,
    [ValidateNotNullOrEmpty()][string]$BootstrapServer = 'kafka:9092'
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    foreach ($topic in $Topics) {
        if ($topic -notmatch '^[a-zA-Z0-9._-]+$' -or $topic -in @('.', '..')) { throw "Topic invalido: $topic" }
        Write-Host "Particiones de ${topic}:"
        docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server $BootstrapServer --describe --topic $topic
        if ($LASTEXITCODE -ne 0) { throw "No se pudo consultar $topic" }
    }
    Write-Host "Offsets y lag de todo el grupo ${Group} (incluye todos sus topics):"
    docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server $BootstrapServer --describe --group $Group
    if ($LASTEXITCODE -ne 0) { throw "No se pudo consultar el grupo $Group" }
    Write-Host "Miembros y asignaciones de todo el grupo ${Group}:"
    docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server $BootstrapServer --describe --group $Group --members --verbose
    if ($LASTEXITCODE -ne 0) { throw "No se pudieron consultar las asignaciones de $Group" }
} finally { Pop-Location }
