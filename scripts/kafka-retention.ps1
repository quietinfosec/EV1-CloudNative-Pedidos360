<#
Inspecciona retencion de topics existentes; por defecto no cambia configuracion.
Ejemplo: ./scripts/kafka-retention.ps1 -Topics pedidos.eventos -BootstrapServer kafka:9092
Para cambiarla, indicar al menos un limite y confirmar explicitamente:
./scripts/kafka-retention.ps1 -Topics pedidos.eventos -RetentionMs 604800000 -RetentionBytes 1073741824 -Apply
Los bytes son por particion; -1 significa ilimitado. Cambiar retencion puede causar
eliminacion irreversible de datos existentes. No crea ni borra topics, produce
mensajes ni reinicia offsets. El bootstrap debe ser accesible desde el contenedor.
#>
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][ValidateNotNullOrEmpty()][string[]]$Topics,
    [ValidateNotNullOrEmpty()][string]$BootstrapServer = 'kafka:9092',
    [ValidateRange(-1, 9223372036854775807)][long]$RetentionMs,
    [ValidateRange(-1, 9223372036854775807)][long]$RetentionBytes,
    [switch]$Apply
)
$ErrorActionPreference = 'Stop'
$changes = @()
if ($PSBoundParameters.ContainsKey('RetentionMs')) { $changes += "retention.ms=$RetentionMs" }
if ($PSBoundParameters.ContainsKey('RetentionBytes')) { $changes += "retention.bytes=$RetentionBytes" }
if ($Apply -and $changes.Count -eq 0) { throw 'Indique RetentionMs y/o RetentionBytes para aplicar.' }
if (-not $Apply -and $changes.Count -gt 0) { throw 'Se requiere -Apply para cambiar la retencion.' }
foreach ($topic in $Topics) {
    if ($topic -notmatch '^[a-zA-Z0-9._-]+$' -or $topic -in @('.', '..')) { throw "Topic invalido: $topic" }
}
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    # Verificar todos antes de modificar cualquiera; no usar --if-exists ni crear topics.
    foreach ($topic in $Topics) {
        $description = @(docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server $BootstrapServer --describe --topic $topic)
        if ($LASTEXITCODE -ne 0 -or $description.Count -eq 0) { throw "Topic inexistente o no consultable: $topic" }
        $description | Write-Output
    }
    foreach ($topic in $Topics) {
        if ($Apply) {
            Write-Warning "Aplicando $($changes -join ',') a ${topic}; puede eliminar datos."
            docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-configs.sh --bootstrap-server $BootstrapServer --entity-type topics --entity-name $topic --alter --add-config ($changes -join ',')
            if ($LASTEXITCODE -ne 0) { throw "No se pudo cambiar $topic; los cambios anteriores no se revierten automaticamente." }
        }
        Write-Host "Retencion configurada para ${topic} (overrides del topic):"
        docker compose --profile kafka exec -T kafka /opt/kafka/bin/kafka-configs.sh --bootstrap-server $BootstrapServer --entity-type topics --entity-name $topic --describe
        if ($LASTEXITCODE -ne 0) { throw "No se pudo consultar la configuracion de $topic" }
    }
} finally { Pop-Location }
