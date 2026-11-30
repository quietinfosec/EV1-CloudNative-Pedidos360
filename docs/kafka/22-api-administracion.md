# API de administración Kafka

La API escucha en `http://127.0.0.1:19285`. Todas las rutas requieren un bearer emitido para esta API. `KAFKA_READ` habilita consultas y `ADMIN` habilita consultas y mutaciones. No copiar tokens en evidencias ni usar ejemplos contra el clúster principal.

```powershell
# Cargar el token de prueba por un medio seguro; no escribir su valor en la consola.
$headers = @{ Authorization = 'Bearer ' + $env:KAFKA_ADMIN_TOKEN }
$base = 'http://127.0.0.1:19285/api/kafka'
Invoke-RestMethod "$base/brokers" -Headers $headers
Invoke-RestMethod "$base/topics" -Headers $headers
```

| Método | Ruta relativa a `/api/kafka` | Contrato |
|---|---|---|
| GET | `/brokers` | ID de clúster, controlador y brokers |
| GET | `/topics`, `/topics/{name}` | Inventario o descripción con líder, seguidores, réplicas e ISR por partición |
| GET | `/topics/{name}/configs`, `/topics/{name}/offsets` | Configuración permitida u offsets inicial/final |
| GET | `/groups`, `/groups/{id}`, `/groups/{id}/lag` | Grupos, coordinador, miembros y asignaciones; offsets confirmados, finales y lag (nulo si no está disponible) |
| POST | `/topics` | `{name, partitions, replicationFactor, configs?}` → `201` |
| PATCH | `/topics/{name}/configs` | `{configs: {...}}` → `204` |
| PATCH | `/topics/{name}/partitions` | `{partitions: totalNuevo}` → `204` |
| DELETE | `/topics/{name}?confirm={name}` | Confirmación exacta y borrado por ID → `204`; deshabilitado por defecto |

Sólo se admiten mutaciones sobre nombres `admin-lab-...` y con ID de clúster esperado configurado. Se permiten 1–64 particiones y RF 1–5 sujeto a la cantidad de brokers. Los valores de `configs` son cadenas; se permiten `retention.ms`, `retention.bytes` y `cleanup.policy`.

```powershell
$name = 'admin-lab-' + [guid]::NewGuid().ToString('N')
$body = @{name=$name; partitions=3; replicationFactor=3; configs=@{'retention.ms'='3600000'}} | ConvertTo-Json
Invoke-RestMethod "$base/topics" -Method Post -Headers $headers -ContentType 'application/json' -Body $body
Invoke-RestMethod "$base/topics/$name" -Headers $headers
```

Consultar el [entorno y los controles de seguridad](21-kafka-admin-service.md) antes de habilitar mutaciones. Los resultados de un consumer group describen un instante: el lag no demuestra por sí mismo que el procesamiento de negocio sea correcto.
