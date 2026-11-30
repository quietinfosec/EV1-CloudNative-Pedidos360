# Entry point for PowerShell 5.1+; Git Bash on Windows, Bash on Unix.
$ErrorActionPreference = 'Stop'
$bash = $null
if ($env:OS -eq 'Windows_NT') {
    $git = Get-Command git.exe -ErrorAction SilentlyContinue
    $candidates = @()
    if ($git) {
        $candidates += Join-Path (Split-Path (Split-Path $git.Source)) 'bin\bash.exe'
    }
    $candidates += Join-Path $env:ProgramFiles 'Git\bin\bash.exe'
    $bash = $candidates | Where-Object { Test-Path -LiteralPath $_ -PathType Leaf } | Select-Object -First 1
} else {
    $bash = (Get-Command bash -CommandType Application -ErrorAction SilentlyContinue).Source
}
if (-not $bash) { throw 'Bash no encontrado. En Windows instale Git for Windows.' }

# Pass arguments via environment variables: native argv quoting differs in PS 5.1.
$prefix = 'PEDIDOS360_KAFKA_DEMO_' + [Guid]::NewGuid().ToString('N')
Push-Location -LiteralPath $PSScriptRoot
try {
    for ($i = 0; $i -lt $args.Count; $i++) {
        [Environment]::SetEnvironmentVariable("${prefix}_$i", ('v' + [string]$args[$i]), 'Process')
    }
    & $bash ./kafka-demo.sh --ps-argv $prefix $args.Count
    $code = $LASTEXITCODE
} finally {
    for ($i = 0; $i -lt $args.Count; $i++) {
        [Environment]::SetEnvironmentVariable("${prefix}_$i", $null, 'Process')
    }
    Pop-Location
}
exit $code
