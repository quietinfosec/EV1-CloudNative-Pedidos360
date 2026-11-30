param([switch]$RunReadOnly, [DateTimeOffset]$Starts, [DateTimeOffset]$Ends)

function Assert-A2Window($Starts, $Ends, $Now) {
    if (!$Starts -or !$Ends -or $Ends -le $Starts -or ($Ends-$Starts).TotalHours -gt 4 -or
        $Now -lt $Starts -or $Now.AddMinutes(15) -ge $Ends) { throw 'A2 window closed or insufficient rollback margin' }
}

function Assert-A2Target($Eni, $DemoAttachments) {
    if (@($Eni).Count -ne 1 -or $Eni.Instance -ne 'i-003c43af8dfb9a3c5' -or
        $Eni.VPC -ne 'vpc-091400dfac7e47849' -or ($Eni.Groups -join ',') -ne 'sg-000542deedef64065') {
        throw 'Unexpected instance, VPC or baseline groups'
    }
    if (@($DemoAttachments | Where-Object { $_ }).Count -gt 0) { throw 'Unexpected demo SG attachment' }
}

# Offline preflight cannot establish effective rollback permissions. Never enable writes here.
function Assert-A2Activation { throw 'Activation blocked: rollback permissions not independently confirmed' }

function Invoke-A2Native {
    param([string]$Executable, [string[]]$Arguments)
    # Capture stderr without logging the principal, authorization IDs or raw output.
    $ErrorActionPreference = 'Continue'
    $output = & $Executable @Arguments 2>&1
    $code = $LASTEXITCODE
    if ($code -ne 0) {
        $reason = if (($output -join "`n") -match 'UnauthorizedOperation|AccessDenied|explicit deny') { 'IAM denied' } else { 'native command failed' }
        throw "$reason (exit=$code)"
    }
    $output
}

function Invoke-A2ReadChecks {
    param([scriptblock]$Read)
    & $Read @('sts','get-caller-identity','--query','length(Account)')
    $eni = & $Read @('ec2','describe-network-interfaces','--network-interface-ids','eni-099522ce35b9d0089','--query','NetworkInterfaces[].{Instance:Attachment.InstanceId,VPC:VpcId,Groups:Groups[].GroupId}')
    Assert-A2Target ($eni | ConvertFrom-Json) @()
    $eni
    & $Read @('ec2','describe-security-groups','--group-ids','sg-000542deedef64065','--query','SecurityGroups[].{Group:GroupId,VPC:VpcId}')
    & $Read @('ec2','describe-network-interfaces','--filters','Name=group-id,Values=sg-000542deedef64065','--query','NetworkInterfaces[].{ENI:NetworkInterfaceId,Instance:Attachment.InstanceId}')
    $demo = & $Read @('ec2','describe-security-groups','--filters','Name=vpc-id,Values=vpc-091400dfac7e47849','Name=group-name,Values=pedidos360-https-demo','--query','SecurityGroups[].GroupId')
    foreach ($group in ($demo | ConvertFrom-Json)) {
        if (!$group) { continue }
        $attachments = & $Read @('ec2','describe-network-interfaces','--filters',"Name=group-id,Values=$group",'--query','NetworkInterfaces[].NetworkInterfaceId')
        Assert-A2Target ($eni | ConvertFrom-Json) ($attachments | ConvertFrom-Json)
        throw 'Residual demo SG: stop and review'
    }
    Assert-A2Activation
}

if ($RunReadOnly) {
    $ErrorActionPreference = 'Stop'
    Assert-A2Window $Starts $Ends ([DateTimeOffset]::UtcNow)
    $cli = (Get-Command aws.exe -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
    Invoke-A2ReadChecks { param($arguments) Invoke-A2Native $cli ($arguments + @('--region','us-east-1','--no-cli-pager','--cli-connect-timeout','5','--cli-read-timeout','15')) }
}
