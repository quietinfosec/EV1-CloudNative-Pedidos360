$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/a2-aws-preflight.ps1"
function aws { throw 'Ambiguous command invoked' }
$native = (Get-Command cmd.exe -CommandType Application).Source
if ((Invoke-A2Native $native @('/d','/c','echo ok')) -ne 'ok') { throw 'Wrong executable or output' }
try { Invoke-A2Native $native @('/d','/c','exit 7'); throw 'Unexpected success' }
catch { if ($_.Exception.Message -notmatch 'exit=7') { throw } }
'PASS: explicit executable and exit propagation'
function Assert-Stops([scriptblock]$Check, [string]$Expected) {
    try { & $Check; throw 'Unexpected success' }
    catch { if ($_.Exception.Message -ne $Expected) { throw } }
}
$start = [DateTimeOffset]'2026-11-29T20:00:00-03:00'
$end = $start.AddHours(2)
Assert-A2Window $start $end ($start.AddMinutes(20))
foreach ($now in @($start.AddMinutes(-1), $end.AddMinutes(-10), $end.AddMinutes(1))) {
    Assert-Stops { Assert-A2Window $start $end $now } 'A2 window closed or insufficient rollback margin'
}
$target = @{ Instance='i-003c43af8dfb9a3c5'; VPC='vpc-091400dfac7e47849'; Groups=@('sg-000542deedef64065') }
Assert-A2Target $target @()
Assert-Stops { Assert-A2Target $target @('eni-unexpected') } 'Unexpected demo SG attachment'
$target.Instance = 'i-unexpected'
Assert-Stops { Assert-A2Target $target @() } 'Unexpected instance, VPC or baseline groups'
Assert-Stops { Assert-A2Activation } 'Activation blocked: rollback permissions not independently confirmed'
'PASS: window, target, attachment and rollback guards'
foreach ($denied in 'describe-network-interfaces','describe-security-groups') {
    $calls = [System.Collections.Generic.List[string]]::new()
    $mock = { param($arguments) $calls.Add($arguments[1]); if ($arguments[1] -eq $denied) { throw 'UnauthorizedOperation' }; if ($arguments[1] -eq 'describe-network-interfaces') { '[{"Instance":"i-003c43af8dfb9a3c5","VPC":"vpc-091400dfac7e47849","Groups":["sg-000542deedef64065"]}]' } }
    $continued = $false
    try { Invoke-A2ReadChecks $mock; $continued = $true }
    catch { if ($_.Exception.Message -ne 'UnauthorizedOperation') { throw } }
    if ($continued -or $calls[-1] -ne $denied) { throw 'Preflight did not stop' }
    "PASS: stopped after $denied denial"
}
