param([Parameter(Mandatory)][string]$VerifiedDirectory)
$ErrorActionPreference = 'Stop'
$verify = Join-Path $PSScriptRoot 'verify-caddy-release.ps1'
$asset = 'caddy_2.10.2_linux_amd64.tar.gz'
$manifest = 'caddy_2.10.2_checksums.txt'
& $verify -Directory $VerifiedDirectory
$scratch = Join-Path ([IO.Path]::GetTempPath()) ('caddy-test-' + [guid]::NewGuid())
New-Item -ItemType Directory -Path $scratch | Out-Null
try {
    foreach ($case in @(
        @{ File = $asset; Error = 'Asset SHA-512 mismatch' },
        @{ File = $manifest; Error = 'Manifest SHA-256 mismatch' }
    )) {
        foreach ($file in @($asset, $manifest)) {
            Copy-Item -LiteralPath (Join-Path $VerifiedDirectory $file) -Destination $scratch -Force
        }
        [IO.File]::AppendAllText((Join-Path $scratch $case.File), 'corruption test')
        try {
            & $verify -Directory $scratch
            throw 'Verifier unexpectedly accepted modified bytes'
        } catch {
            if ($_.Exception.Message -ne $case.Error) { throw }
            "PASS: rejected modified $($case.File)"
        }
    }
} finally {
    Remove-Item -LiteralPath $scratch -Recurse -Force
}
