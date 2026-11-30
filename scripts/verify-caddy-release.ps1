param([Parameter(Mandatory)][string]$Directory, [switch]$Download)
$ErrorActionPreference = 'Stop'
$version = '2.10.2'
$asset = "caddy_${version}_linux_amd64.tar.gz"
$manifest = "caddy_${version}_checksums.txt"
$base = "https://github.com/caddyserver/caddy/releases/download/v$version"
$assetSha256 = '5c218bc34c9197369263da7e9317a83acdbd80ef45d94dca5eff76e727c67cdd'
$manifestSha256 = '1ed936a434758b9a54cad696be680ab8951ee4767ea8affecf4469432fbf20f9'
if ($Download) { New-Item -ItemType Directory -Path $Directory -Force | Out-Null }
$Directory = (Resolve-Path -LiteralPath $Directory).Path
foreach ($name in @($manifest, $asset)) {
    $path = Join-Path $Directory $name
    if ($Download -and !(Test-Path -LiteralPath $path)) {
        $tmp = Join-Path $Directory ([guid]::NewGuid().ToString() + '.partial')
        try {
            curl.exe --proto '=https' --proto-redir '=https' -fsSL --max-time 90 "$base/$name" -o $tmp
            if ($LASTEXITCODE) { throw "Download failed: $name" }
            Move-Item -LiteralPath $tmp -Destination $path
        } finally { if (Test-Path -LiteralPath $tmp) { Remove-Item -LiteralPath $tmp } }
    }
}
$m = Join-Path $Directory $manifest
$a = Join-Path $Directory $asset
if ((Get-FileHash -LiteralPath $m -Algorithm SHA256).Hash -ne $manifestSha256) { throw 'Manifest SHA-256 mismatch' }
$pattern = '^([0-9a-fA-F]{128})[ \t]+\*?' + [regex]::Escape($asset) + '$'
$rows = @(Get-Content -LiteralPath $m | Where-Object { $_ -match $pattern })
if ($rows.Count -ne 1) { throw 'Expected exactly one SHA-512 entry for the pinned asset' }
$expected = [regex]::Match($rows[0], $pattern).Groups[1].Value
$actual = (Get-FileHash -LiteralPath $a -Algorithm SHA512).Hash
if ($actual -ne $expected) { throw 'Asset SHA-512 mismatch' }
$actual256 = (Get-FileHash -LiteralPath $a -Algorithm SHA256).Hash
if ($actual256 -ne $assetSha256) { throw 'Asset SHA-256 mismatch' }
"Verified $asset (Linux amd64 / x86_64)"
"Expected/calculated SHA-256: $($actual256.ToLowerInvariant())"
"Expected/calculated SHA-512: $($actual.ToLowerInvariant())"
