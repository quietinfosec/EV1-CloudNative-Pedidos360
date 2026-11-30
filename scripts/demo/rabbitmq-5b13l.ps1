$ErrorActionPreference = 'Stop'
$id = docker inspect --type container rabbit-node1 | ConvertFrom-Json
if ($LASTEXITCODE -ne 0 -or -not $id.State.Running -or
    $id.Config.Labels.'com.docker.compose.project' -cne 'pedidos360-rabbitmq-academic' -or
    $id.Config.Labels.'com.docker.compose.service' -cne 'rabbit1' -or
    $id.Config.Labels.'com.docker.compose.project.config_files' -notmatch '(?:^|[\\/])docker-compose\.rabbitmq-academic\.yml$') {
    throw 'Academic Compose container identity check failed'
}
Write-Output "Verified project=pedidos360-rabbitmq-academic service=rabbit1 container=$($id.Id) started=$($id.State.StartedAt)"
$listeners = docker exec $id.Id rabbitmq-diagnostics -q listeners
if ($LASTEXITCODE -ne 0 -or -not ($listeners -match 'port: 5672, protocol: amqp,')) {
    throw 'Internal AMQP listener not found'
}
$listeners | Where-Object { $_ -match 'port: 5672, protocol: amqp,' }
# Send the host-installed Pika package and test source via stdin. No image or container changes.
$bundle = @'
import io, pathlib, sys, zipfile
import pika
root = pathlib.Path(pika.__file__).parent
buffer = io.BytesIO()
with zipfile.ZipFile(buffer, 'w') as z:
    for item in root.rglob('*.py'):
        z.write(item, item.relative_to(root.parent).as_posix())
    z.write(sys.argv[1], 'probe.py')
print(buffer.getvalue().hex())
'@ | python - (Join-Path $PSScriptRoot 'rabbitmq-5b13l.py')
if ($LASTEXITCODE -ne 0 -or -not $bundle) { throw 'Install pika==1.3.2 on the host first' }
$bootstrap = 'import os,runpy,sys; f=os.fdopen(os.memfd_create("probe"),"wb"); f.write(bytes.fromhex(sys.stdin.readline())); f.flush(); sys.path.insert(0,"/proc/self/fd/"+str(f.fileno())); runpy.run_module("probe",run_name="__main__")'
# Feed Python source and data through the same stdin, avoiding native argument quoting.
@("import io, sys; sys.stdin = io.StringIO('$bundle'); $bootstrap") | docker exec -i $id.Id python3 -
if ($LASTEXITCODE -ne 0) { throw '5B.13L AMQP validation failed' }
