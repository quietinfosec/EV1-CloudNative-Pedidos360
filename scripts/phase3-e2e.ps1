param([string]$Java = 'java', [ValidateRange(1024,65535)][int]$BffPort = 28080, [int]$OrdersPort = 28081, [int]$ProductsPort = 28082)
$ports = @($BffPort,$OrdersPort,$ProductsPort,28180,56432,25672,39094)
if (@($ports | Sort-Object -Unique).Count -ne $ports.Count -or ($ports | Where-Object { $_ -lt 1024 -or $_ -gt 65535 })) { throw 'Invalid or overlapping lab ports.' }
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$run = [guid]::NewGuid().ToString('N').Substring(0,8)
$project = "pedidos360-phase3-$run"
$dir = Join-Path ([IO.Path]::GetTempPath()) $project
$issuer = 'http://localhost:28180/realms/pedidos360'
$products = "lab.phase3.$run.productos"
$orders = "lab.phase3.$run.pedidos"
$children = @()
$correlation = @{productos=[guid]::NewGuid().ToString(); pedidos=[guid]::NewGuid().ToString()}
$Java = (Get-Command $Java -CommandType Application).Source
$context = docker context show
if ($LASTEXITCODE -or !$context) { throw 'Cannot determine Docker context' }
$endpoint = docker context inspect $context --format '{{.Endpoints.docker.Host}}'
if ($LASTEXITCODE -or $endpoint -notmatch '^npipe:////\./pipe/(dockerDesktopLinuxEngine|docker_engine)$') {
    throw 'The phase 3 lab requires a local Docker engine over a Windows named pipe.'
}
# Refuse to connect to an unrelated listener even if it responds like this lab.
foreach ($port in $ports) {
    if (Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue) {
        throw "Port $port already in use; this isolated lab requires all its ports to be free."
    }
}
function Compose { & docker --context $context compose --env-file "$dir/empty.env" -p $project -f "$root/docker-compose.phase3-e2e.yml" @args; if ($LASTEXITCODE) { throw "Compose command failed: $args" } }
function Await($label, [scriptblock]$test) {
    $deadline = (Get-Date).AddSeconds(240)
    do {
        try { if (& $test) { return } } catch { $last = $_.Exception.Message }
        Start-Sleep -Seconds 2
    } while ((Get-Date) -lt $deadline)
    throw "Timeout: $label ($last). Logs: $dir"
}
function Sql($db,$query) { Compose exec -T postgres psql -XAt -U phase3 -d $db -v ON_ERROR_STOP=1 -c $query }
function Migration($db,$file) { Sql $db (Get-Content "$root/$file" -Raw) }
function Service($name, $options) {
    $jar = Join-Path $dir "$name.jar"
    Copy-Item $jars[$name].FullName $jar
    $environment = @(Get-ChildItem Env: | Where-Object Name -Match '^(SPRING_|JAVA_TOOL_OPTIONS$|JDK_JAVA_OPTIONS$|_JAVA_OPTIONS$|AWS_|SQS_|KAFKA_|RABBITMQ_|MESSAGING_|PEDIDOS360_|PRODUCTOS_|CONSUMER_|DB_|.*_PROXY$)')
    try {
        foreach ($item in $environment) { Remove-Item "Env:$($item.Name)" }
        if ($name -ne 'bff-service') { $env:SPRING_DATASOURCE_PASSWORD = $phase3DbPassword }
        Start-Process $Java -WorkingDirectory $dir -PassThru -ArgumentList (@('-XX:ActiveProcessorCount=2','-Xmx384m','-jar',"`"$jar`"") + $options) -RedirectStandardOutput "$dir/$name.log" -RedirectStandardError "$dir/$name.err"
    } finally {
        Remove-Item Env:SPRING_DATASOURCE_PASSWORD -ErrorAction SilentlyContinue
        foreach ($item in $environment) { Set-Item "Env:$($item.Name)" $item.Value }
    }
}
function NoToken($url) {
    $status = & curl.exe -sS -o NUL -w '%{http_code}' $url
    if ($status -ne '401') { throw "$url expected 401, got $status" }
    Write-Host "GET $url -> $status"
}
function Api($kind,$method,$path,$body) {
    $headers = @{Authorization="Bearer $token"; 'X-Correlation-ID'="$($correlation[$kind])"}
    try {
        $response = Invoke-WebRequest -UseBasicParsing -Uri "http://localhost:${BffPort}/api/$kind$path" -Method $method -Headers $headers -ContentType 'application/json' -Body $(if ($null -ne $body) { $body | ConvertTo-Json -Compress })
    } catch { throw "$method /api/$kind$path failed: $($_.Exception.Message) $($_.ErrorDetails.Message)" }
    if (($response.Headers['X-Correlation-ID'] -join ',') -ne $correlation[$kind]) { throw "$method /api/$kind$path did not return the submitted correlation ID" }
    Write-Host "$method /api/$kind$path -> $($response.StatusCode) $($response.Content)"
    $response
}
function Create($kind,$body) {
    $response = Api $kind Post '' $body
    if ($response.StatusCode -ne 201) { throw "POST /api/$kind -> $($response.StatusCode)" }
    ($response.Content | ConvertFrom-Json).id
}
function Publish($topic,$key,$payload) {
    "$key`t$payload" | & docker --context $context compose --env-file "$dir/empty.env" -p $project -f "$root/docker-compose.phase3-e2e.yml" exec -T kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 --topic $topic --property parse.key=true --producer-property acks=all
    if ($LASTEXITCODE) { throw "Lab publish failed for $topic" }
}
function DltValue($topic,$offset) {
    (Compose exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic "$topic.DLT" --partition 0 --offset $offset --max-messages 1 --timeout-ms 10000 --property print.key=true --property print.offset=true) -join "`n"
}
$jars = @{}
foreach ($name in 'bff-service','productos-service','pedidos-service','pedidos-kafka-consumer') {
    $jars[$name] = Get-ChildItem "$root/backend/$name/target/$name-*.jar" | Select-Object -First 1
    if (!$jars[$name]) { throw "Build $name first: Maven -DskipTests package" }
}
New-Item -ItemType Directory $dir | Out-Null
New-Item -ItemType File "$dir/empty.env" | Out-Null
Write-Host "Isolated project: $project; local logs: $dir"
$phase3DbPassword = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
$previousPhase3DbPassword = $env:PHASE3_DB_PASSWORD
$env:PHASE3_DB_PASSWORD = $phase3DbPassword
try {
    Compose up -d
    Await 'Postgres' { (Sql phase3 'SELECT 1') -eq '1' }
    Await 'Keycloak OIDC' { (Invoke-RestMethod "$issuer/.well-known/openid-configuration" -TimeoutSec 5).issuer -eq $issuer }
    Compose exec -T postgres createdb -U phase3 phase3_audit
    Migration phase3_audit 'backend/pedidos-kafka-consumer/schema.sql'
    Migration phase3_audit 'backend/pedidos-kafka-consumer/src/main/resources/product-audit-schema.sql'
    foreach ($path in @('backend/pedidos-service/src/main/resources/db/migration/manual','backend/productos-service/src/main/resources/db/productos')) {
        Get-ChildItem "$root/$path/*.sql" | Sort-Object Name | ForEach-Object { Migration phase3 "$path/$($_.Name)" }
    }
    foreach ($topic in @($products,$orders,"$products.DLT","$orders.DLT")) {
        Compose exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --create --topic $topic --partitions 1 --replication-factor 1
    }
    $jwt = @("--spring.security.oauth2.resourceserver.jwt.jwk-set-uri=$issuer/protocol/openid-connect/certs")
    $domain = $jwt + @('--spring.profiles.active=local','--server.address=127.0.0.1','--pedidos360.security.require-auth=true','--spring.datasource.url=jdbc:postgresql://localhost:56432/phase3','--spring.datasource.username=phase3','--messaging.provider=rabbitmq','--spring.rabbitmq.addresses=127.0.0.1:25672','--spring.rabbitmq.host=127.0.0.1','--spring.rabbitmq.port=25672','--spring.rabbitmq.username=phase3','--spring.rabbitmq.password=phase3','--spring.rabbitmq.publisher-confirm-type=correlated','--spring.rabbitmq.publisher-returns=true','--spring.kafka.bootstrap-servers=localhost:39094')
    $children += Service 'productos-service' ($domain + @("--server.port=$ProductsPort",'--productos.outbox.enabled=true','--productos.outbox.kafka.enabled=true',"--productos.outbox.kafka.topic=$products"))
    $children += Service 'pedidos-service' ($domain + @("--server.port=$OrdersPort",'--messaging.outbox.enabled=true','--messaging.kafka.enabled=true',"--messaging.kafka.topic=$orders"))
    $children += Service 'bff-service' ($jwt + @('--spring.profiles.active=local','--server.address=127.0.0.1',"--server.port=$BffPort","--pedidos360.security.issuer-uri=$issuer","--productos-service.url=http://localhost:${ProductsPort}","--pedidos-service.url=http://localhost:${OrdersPort}"))
    $consumerOptions = @('--spring.datasource.url=jdbc:postgresql://localhost:56432/phase3_audit','--spring.datasource.username=phase3','--spring.kafka.bootstrap-servers=localhost:39094',"--spring.kafka.consumer.group-id=phase3-$run-orders",'--consumer.kafka.enabled=true',"--consumer.kafka.topic=$orders",'--consumer.kafka.product.enabled=true',"--consumer.kafka.product.topic=$products", "--consumer.kafka.product.group-id=phase3-$run-products")
    $consumer = Service 'pedidos-kafka-consumer' $consumerOptions
    $children += $consumer
    foreach ($port in @($BffPort,$OrdersPort,$ProductsPort)) { Await "HTTP $port" { (Invoke-WebRequest -UseBasicParsing "http://localhost:$port/api/health").StatusCode -eq 200 } }
    NoToken "http://localhost:${BffPort}/api/productos"
    NoToken "http://localhost:${BffPort}/api/pedidos"
    NoToken "http://localhost:${ProductsPort}/api/productos"
    NoToken "http://localhost:${OrdersPort}/api/pedidos"
    $token = (Invoke-RestMethod "$issuer/protocol/openid-connect/token" -Method Post -ContentType 'application/x-www-form-urlencoded' -Body @{grant_type='password';client_id='pedidos360-web';username='demo';password='Demo1234!'}).access_token
    $productId = Create 'productos' @{nombre="Phase3 $run";descripcion='E2E';precio=12.34;stock=20}
    $orderId = Create 'pedidos' @{usuario='phase3-demo';total=12.34;estado='PENDIENTE'}
    if ((Sql phase3 "SELECT count(*) FROM productos WHERE id=$productId AND stock=20 AND precio=12.34") -ne '1' -or
        (Sql phase3 "SELECT count(*) FROM pedidos WHERE id=$orderId AND estado='PENDIENTE' AND total=12.34") -ne '1') { throw 'Business rows not persisted as expected' }
    $pq = "SELECT event_id FROM product_event_audit WHERE producto_id=$productId AND kafka_topic='$products' AND kafka_key='$productId' AND outcome='PROCESSED' AND correlation_id='$($correlation.productos)'"
    $oq = "SELECT event_id FROM consumer_event_audit WHERE pedido_id=$orderId AND estado='PENDIENTE' AND correlation_id='$($correlation.pedidos)'"
    Await 'matching Kafka audits' { (Sql phase3_audit $pq) -and (Sql phase3_audit $oq) }
    $pidEvent = Sql phase3_audit $pq
    $oidEvent = Sql phase3_audit $oq
    if (@($pidEvent).Count -ne 1 -or @($oidEvent).Count -ne 1) { throw 'Expected one audit row per created aggregate' }
    $outProduct = "SELECT destination,status,attempts FROM producto_outbox_events WHERE event_id='$pidEvent' ORDER BY destination"
    $outOrder = "SELECT destination,status,attempts FROM pedidos_outbox WHERE event_id='$oidEvent' ORDER BY destination"
    Await 'outbox confirms' {
        $p = (Sql phase3 $outProduct) -join ','
        $o = (Sql phase3 $outOrder) -join ','
        $p -cmatch '^KAFKA\|SENT\|\d+,RABBIT_DIRECT\|SENT\|\d+,RABBIT_TOPIC\|SENT\|\d+$' -and
        $o -cmatch '^kafka\|DELIVERED\|\d+,rabbit-direct\|DELIVERED\|\d+,rabbit-topic\|DELIVERED\|\d+$'
    }
    Write-Host "Products event: $pidEvent; Orders event: $oidEvent"
    Sql phase3 $outProduct
    Sql phase3 $outOrder
    Sql phase3_audit "SELECT event_id,producto_id,event_type,event_version,correlation_id,kafka_topic,kafka_partition,kafka_offset,kafka_key FROM product_event_audit WHERE event_id='$pidEvent'"
    Sql phase3_audit "SELECT event_id,pedido_id,event_type,estado,correlation_id FROM consumer_event_audit WHERE event_id='$oidEvent'"
    foreach ($flow in @(@{Topic=$products; Id=$pidEvent; Key=$productId},@{Topic=$orders; Id=$oidEvent; Key=$orderId})) {
        $record = (Compose exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic $flow.Topic --partition 0 --offset earliest --max-messages 1 --timeout-ms 10000 --property print.key=true --property print.partition=true --property print.offset=true) -join "`n"
        if ($record -notmatch [regex]::Escape($flow.Id) -or $record -notmatch "\t$($flow.Key)\t") { throw "Kafka record mismatch for $($flow.Topic): $record" }
        Write-Host "$($flow.Topic) -> $record"
    }
    $flows = @(@{Topic=$products; Group="phase3-$run-products"},@{Topic=$orders; Group="phase3-$run-orders"})
    function AwaitOffset($flow,$offset) {
        Await "committed offset $offset for $($flow.Group)" {
            $rows = Compose exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server localhost:9092 --describe --group $flow.Group
            $prefix = [regex]::Escape($flow.Group) + '\s+' + [regex]::Escape($flow.Topic)
            $match = $rows | Where-Object { $_ -match "^$prefix\s+0\s+$offset\s+$offset\s+0\s+" }
            if ($match) { $match | Write-Host; return $true }
            $false
        }
    }
    foreach ($flow in $flows) { AwaitOffset $flow 1 }
    Write-Host 'PASS authenticated products and orders: business rows, confirmed outbox, Kafka, audits and group offsets'

    $productSnapshot = Sql phase3_audit "SELECT consumer_name,event_id,event_type,event_version,occurred_at,producto_id,outcome,correlation_id,processed_at,kafka_topic,kafka_partition,kafka_offset,kafka_key FROM product_event_audit WHERE event_id='$pidEvent'"
    $orderSnapshot = Sql phase3_audit "SELECT event_id,event_type,pedido_id,estado,occurred_at,processed_at,correlation_id FROM consumer_event_audit WHERE event_id='$oidEvent'"
    if (@($productSnapshot).Count -ne 1 -or @($orderSnapshot).Count -ne 1) { throw 'Expected exactly one original audit row per flow' }
    $productRecord = (Compose exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic $products --partition 0 --offset 0 --max-messages 1 --timeout-ms 10000) -join "`n"
    $orderRecord = (Compose exec -T kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 --topic $orders --partition 0 --offset 0 --max-messages 1 --timeout-ms 10000) -join "`n"
    if ($productRecord -notmatch [regex]::Escape($pidEvent) -or $orderRecord -notmatch [regex]::Escape($oidEvent)) { throw 'Could not read the original committed Kafka records' }

    # Republish the same eventId at the next offset. Do not reset either group.
    Publish $products $productId $productRecord
    Publish $orders $orderId $orderRecord
    foreach ($flow in $flows) { AwaitOffset $flow 2 }
    if ((Sql phase3_audit "SELECT consumer_name,event_id,event_type,event_version,occurred_at,producto_id,outcome,correlation_id,processed_at,kafka_topic,kafka_partition,kafka_offset,kafka_key FROM product_event_audit WHERE event_id='$pidEvent'") -ne $productSnapshot) { throw 'Republish changed original product audit metadata' }
    if ((Sql phase3_audit "SELECT event_id,event_type,pedido_id,estado,occurred_at,processed_at,correlation_id FROM consumer_event_audit WHERE event_id='$oidEvent'") -ne $orderSnapshot) { throw 'Republish changed original order audit metadata' }
    if ((Sql phase3_audit 'SELECT count(*) FROM product_event_audit') -ne '1' -or (Sql phase3_audit 'SELECT count(*) FROM consumer_event_audit') -ne '1') { throw 'Republish inserted another audit row' }
    $duplicateLogged = Select-String -Path "$dir/pedidos-kafka-consumer.log" -Pattern 'DUPLICATE' -Quiet
    Write-Host "Diagnostic only: DUPLICATE log present=$duplicateLogged"
    Write-Host 'PASS persisted replay: each audit table before=1 after=1; original audit snapshots unchanged; offsets advanced to 2'

    $consumer.Kill()
    if (!$consumer.WaitForExit(10000)) { throw 'Consumer process did not exit' }
    $restarted = Service 'pedidos-kafka-consumer' $consumerOptions
    $children += $restarted
    if ($restarted.Id -eq $consumer.Id) { throw 'Restart did not produce a new consumer PID' }
    foreach ($flow in $flows) { AwaitOffset $flow 2 }
    if ((Sql phase3_audit 'SELECT count(*) FROM product_event_audit') -ne '1' -or (Sql phase3_audit 'SELECT count(*) FROM consumer_event_audit') -ne '1') { throw 'Consumer restart changed audit counts' }
    Write-Host "PASS consumer process restart PID $($consumer.Id) -> $($restarted.Id): committed offsets stayed at 2 and no audit was replayed"

    $updatedProduct = Api 'productos' Put "/$productId" @{nombre="Phase3 $run updated";descripcion='E2E';precio=12.34;stock=21}
    if ($updatedProduct.StatusCode -ne 200 -or ($updatedProduct.Content | ConvertFrom-Json).stock -ne 21) { throw 'Authenticated product update failed' }
    $updatedOrder = Api 'pedidos' Put "/$orderId" @{usuario='phase3-demo';total=12.34;estado='CONFIRMADO'}
    if ($updatedOrder.StatusCode -ne 200 -or ($updatedOrder.Content | ConvertFrom-Json).estado -ne 'CONFIRMADO') { throw 'Authenticated order update failed' }
    $deletedProduct = Api 'productos' Delete "/$productId" $null
    $deletedOrder = Api 'pedidos' Delete "/$orderId" $null
    if ($deletedProduct.StatusCode -ne 204 -or $deletedOrder.StatusCode -ne 204) { throw 'Authenticated delete did not return 204' }
    if ((Sql phase3 "SELECT activo::text FROM productos WHERE id=$productId") -ne 'false' -or (Sql phase3 "SELECT count(*) FROM pedidos WHERE id=$orderId") -ne '0') { throw 'Delete persistence mismatch' }
    $updateProductQuery = "SELECT event_id FROM product_event_audit WHERE producto_id=$productId AND event_type='producto.stock.actualizado' AND event_id<>'$pidEvent'"
    $updateOrderQuery = "SELECT event_id FROM consumer_event_audit WHERE pedido_id=$orderId AND estado='CONFIRMADO' AND event_id<>'$oidEvent'"
    Await 'update audits' { (Sql phase3_audit $updateProductQuery) -and (Sql phase3_audit $updateOrderQuery) }
    $updatedProductEvent = Sql phase3_audit $updateProductQuery
    $updatedOrderEvent = Sql phase3_audit $updateOrderQuery
    if (@($updatedProductEvent).Count -ne 1 -or @($updatedOrderEvent).Count -ne 1) { throw 'Expected one new audit event per update' }
    foreach ($flow in $flows) { AwaitOffset $flow 3 }
    if ((Sql phase3_audit "SELECT consumer_name,event_id,event_type,event_version,occurred_at,producto_id,outcome,correlation_id,processed_at,kafka_topic,kafka_partition,kafka_offset,kafka_key FROM product_event_audit WHERE event_id='$pidEvent'") -ne $productSnapshot) { throw 'New product event changed original audit metadata' }
    if ((Sql phase3_audit "SELECT event_id,event_type,pedido_id,estado,occurred_at,processed_at,correlation_id FROM consumer_event_audit WHERE event_id='$oidEvent'") -ne $orderSnapshot) { throw 'New order event changed original audit metadata' }
    if ((Sql phase3_audit 'SELECT count(*) FROM product_event_audit') -ne '2' -or (Sql phase3_audit 'SELECT count(*) FROM consumer_event_audit') -ne '2') { throw 'Delete unexpectedly produced an audit event' }
    Write-Host "PASS new events after restart: product $updatedProductEvent and order $updatedOrderEvent; deletes produced no events; offsets advanced to 3"

    foreach ($flow in $flows) {
        Publish $flow.Topic "phase31-poison-$run" '{invalid-json'
        AwaitOffset $flow 4
        $dlt = DltValue $flow.Topic 0
        if ($dlt -notmatch ([regex]::Escape("phase31-poison-$run") + '\t\{invalid-json')) { throw "DLT record mismatch for $($flow.Topic): $dlt" }
        Write-Host "PASS DLT $($flow.Topic): $dlt"
    }
    if ((Sql phase3_audit 'SELECT count(*) FROM product_event_audit') -ne '2' -or (Sql phase3_audit 'SELECT count(*) FROM consumer_event_audit') -ne '2') { throw 'Malformed records changed audit counts' }
    Write-Host 'PASS DLT advanced both groups from 3 to 4 without changing either audit table'
} catch {
    try { Compose logs --no-color | Set-Content "$dir/compose.log" } catch { Write-Warning 'Could not collect lab Compose logs' }
    throw
} finally {
    foreach ($child in $children) {
        try {
            if (!$child.HasExited) {
                $child.Kill()
                if (!$child.WaitForExit(10000)) { throw "PID $($child.Id) did not exit" }
            }
        } catch { Write-Warning "Lab process cleanup failed: $($_.Exception.Message)" }
    }
    Get-ChildItem "$dir/*.jar" | Remove-Item -ErrorAction SilentlyContinue
    try { Compose stop } finally { $env:PHASE3_DB_PASSWORD = $previousPhase3DbPassword }
}
