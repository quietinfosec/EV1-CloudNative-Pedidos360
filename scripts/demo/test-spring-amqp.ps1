param(
    [ValidateSet('rabbit1', 'rabbit2')][string]$Node = 'rabbit1',
    [string]$Maven = 'mvn.cmd',
    [switch]$Business,
    [switch]$DlqRetry
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$compose = Join-Path $repo 'docker-compose.rabbitmq-academic.yml'
$container = if ($Node -eq 'rabbit1') { 'rabbit-node1' } else { 'rabbit-node2' }
$internal = if ($Node -eq 'rabbit1') { '5672/tcp' } else { '5673/tcp' }
$port = if ($Node -eq 'rabbit1') { '18687' } else { '18688' }

function Get-GuardedIdentity([hashtable]$Credentials) {
    $raw = docker container inspect $container 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'Academic container unavailable; no AMQP attempted.' }
    $item = $raw | ConvertFrom-Json | Select-Object -First 1
    $labels = $item.Config.Labels
    $binding = @($item.NetworkSettings.Ports.$internal)
    if ($item.Name -cne "/$container" -or !$item.State.Running -or
        $labels.'com.docker.compose.project' -cne 'pedidos360-rabbitmq-academic' -or
        $labels.'com.docker.compose.service' -cne $Node -or
        $labels.'com.docker.compose.project.config_files' -ne $compose -or
        $binding.Count -ne 1 -or $binding[0].HostIp -cne '127.0.0.1' -or $binding[0].HostPort -cne $port) {
        throw 'Academic Compose identity or localhost port binding mismatch; refusing AMQP.'
    }
    if ($null -ne $Credentials) {
        foreach ($entry in $item.Config.Env) {
            $key, $value = $entry -split '=', 2
            if ($key -cin 'RABBITMQ_DEFAULT_USER','RABBITMQ_DEFAULT_PASS') { $Credentials[$key] = $value }
        }
    }
    return "$($item.Id) $($item.State.StartedAt)"
}

# Only a local Docker daemon can establish the identity of our localhost endpoint.
if ($env:DOCKER_HOST -or $env:DOCKER_CONTEXT) { throw 'Unset DOCKER_HOST and DOCKER_CONTEXT before running.' }
$context = docker context show
if ($LASTEXITCODE -ne 0) { throw 'Cannot determine Docker context.' }
$endpoint = docker context inspect $context --format '{{.Endpoints.docker.Host}}'
if ($LASTEXITCODE -ne 0 -or $endpoint -notmatch '^npipe:////\./pipe/(dockerDesktopLinuxEngine|docker_engine)$') {
    throw 'Expected a local Windows Docker engine.'
}
if (!$env:JAVA_HOME -or !(Test-Path (Join-Path $env:JAVA_HOME 'bin/java.exe'))) { throw 'Set JAVA_HOME to JDK 21.' }
$version = Get-Content (Join-Path $env:JAVA_HOME 'release') | Where-Object { $_ -match '^JAVA_VERSION="21([."]|$)' }
if (!$version) { throw 'Set JAVA_HOME to JDK 21.' }
$previous = @{}
foreach ($key in 'ACADEMIC_AMQP_NODE','ACADEMIC_AMQP_USER','ACADEMIC_AMQP_PASS') {
    $previous[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
}
try {
    $settings = @{}
    $before = Get-GuardedIdentity $settings
    if (!$settings.RABBITMQ_DEFAULT_USER -or !$settings.RABBITMQ_DEFAULT_PASS) { throw 'Missing credentials in academic container configuration.' }
    $env:ACADEMIC_AMQP_NODE = $Node
    $env:ACADEMIC_AMQP_USER = $settings.RABBITMQ_DEFAULT_USER
    $env:ACADEMIC_AMQP_PASS = $settings.RABBITMQ_DEFAULT_PASS
    if ($Business -or $DlqRetry) {
        if ($Node -cne 'rabbit1') { throw 'Business suite validated only on rabbit1.' }
        $id = [guid]::NewGuid().ToString('N')
        $vhost = "demo.business.$id"
        $holder = ($before -split ' ')[0]
        if ((Get-GuardedIdentity) -cne $before) { throw 'Academic container changed before provisioning.' }
        docker exec $holder rabbitmqctl -q add_vhost $vhost | Out-Null
        if ($LASTEXITCODE -ne 0) { throw 'Could not create isolated vhost.' }
        $overrides = @{
            SPRING_RABBITMQ_ADDRESSES = "127.0.0.1:$port"
            SPRING_RABBITMQ_VIRTUAL_HOST = $vhost
            SPRING_RABBITMQ_USERNAME = $settings.RABBITMQ_DEFAULT_USER
            SPRING_RABBITMQ_PASSWORD = $settings.RABBITMQ_DEFAULT_PASS
            MESSAGING_PROVIDER = 'rabbitmq'
            MESSAGING_KAFKA_ENABLED = 'false'
        }
        try {
            docker exec $holder rabbitmqctl -q set_permissions -p $vhost $settings.RABBITMQ_DEFAULT_USER '.*' '.*' '.*' *> $null
            if ($LASTEXITCODE -ne 0) { throw 'Could not grant isolated vhost permissions.' }
            foreach ($key in $overrides.Keys) {
                $previous[$key] = [Environment]::GetEnvironmentVariable($key, 'Process')
                [Environment]::SetEnvironmentVariable($key, $overrides[$key], 'Process')
            }
            $previous['SPRING_DATASOURCE_URL'] = $env:SPRING_DATASOURCE_URL
            Write-Output "BUSINESS_GUARD utc=$([DateTime]::UtcNow.ToString('o')) node=$Node port=$port vhost=$vhost container=$before"
            foreach ($module in 'pedidos', 'productos') {
                if ((Get-GuardedIdentity) -cne $before) { throw 'Academic container changed before Maven.' }
                $db = "business_${module}_$id"
                $env:SPRING_DATASOURCE_URL = "jdbc:h2:mem:$db;MODE=PostgreSQL;DB_CLOSE_ON_EXIT=FALSE"
                $pom = Join-Path $repo "backend/$module-service/pom.xml"
                $prefix = if ($module -eq 'pedidos') { 'Pedido' } else { 'Producto' }
                $tests = "${prefix}ServiceRabbitIntegrationTests,${prefix}ConsumerRabbitIntegrationTests"
                $expected = 6
                if ($DlqRetry) {
                    $tests += ",${prefix}DlqIntegrationTests"
                    $expected = 7
                }
                # Windows PowerShell 5 treats redirected JVM warnings as errors.
                $ErrorActionPreference = 'Continue'
                $output = & $Maven -o -B -ntp "-Dstyle.color=never" -f $pom "-Dtest=$tests" "-Dspring.profiles.active=local" "-Dspring.datasource.driver-class-name=org.h2.Driver" "-Dspring.datasource.username=sa" "-Dspring.datasource.password=" "-Dspring.rabbitmq.listener.simple.auto-startup=false" test 2>$null
                $exitCode = $LASTEXITCODE
                $summary = @($output | Where-Object { $_ -match "^\[INFO\] Tests run: $expected, Failures: 0, Errors: 0, Skipped: 0$" })
                $output | Where-Object { $_ -match '^DLQ_RETRY_EVIDENCE ' }
                if ($exitCode -ne 0 -or $summary.Count -ne 1) { throw "Business suite $module failed (exit=$exitCode); see local Surefire reports." }
                Write-Output "BUSINESS_EVIDENCE module=$module db=$db $summary"
            }
        } finally {
            docker exec $holder rabbitmqctl -q delete_vhost $vhost | Out-Null
            if ($LASTEXITCODE -ne 0) { throw "Could not clean up isolated vhost $vhost." }
            $remaining = docker exec $holder rabbitmqctl -q list_vhosts name
            if ($LASTEXITCODE -ne 0 -or $remaining -contains $vhost) { throw "Could not verify cleanup for $vhost." }
            if ((Get-GuardedIdentity) -cne $before) { throw 'Academic container changed during run; discard evidence.' }
            Write-Output 'BUSINESS_GUARD post=unchanged isolated_vhost_removed=true'
        }
        return
    }
    $pom = Join-Path $PSScriptRoot 'spring-amqp/pom.xml'
    if ((Get-GuardedIdentity) -cne $before) { throw 'Academic container changed before the run.' }
    Write-Output "COMPOSE_GUARD project=pedidos360-rabbitmq-academic service=$Node host=127.0.0.1 port=$port container=$before"
    # Do not echo Maven diagnostics: an unexpected exception can contain account details.
    $output = & $Maven -o -B -ntp "-Dstyle.color=never" -f $pom test 2>$null
    $exitCode = $LASTEXITCODE
    if ((Get-GuardedIdentity) -cne $before) { throw 'Academic container changed during run; discard evidence.' }
    $evidence = @($output | Where-Object { $_ -match '^AMQP_EVIDENCE utc=[0-9T:.Z-]+ node=rabbit[12] port=18(687|688) vhost=/academico source=demo\.spring-amqp\.[0-9a-f-]{36}\.source dlq=demo\.spring-amqp\.[0-9a-f-]{36}\.dlq confirms=2 ack_source=1 nack_requeue_false=1 dead_letter_reason=rejected ack_dlq=1 source_empty=true dlq_empty=true$' })
    if ($exitCode -ne 0 -or $evidence.Count -ne 1) { throw "Offline Maven integration test failed (exit=$exitCode); raw output suppressed." }
    $evidence
    $output | Where-Object { $_ -match '^\[INFO\] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0$' }
    Write-Output 'COMPOSE_GUARD post=unchanged'
} finally {
    foreach ($key in $previous.Keys) { [Environment]::SetEnvironmentVariable($key, $previous[$key], 'Process') }
}
