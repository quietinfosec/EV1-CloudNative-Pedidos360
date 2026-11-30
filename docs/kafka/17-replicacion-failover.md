# Replicación y failover de Kafka

Dos laboratorios Compose aislados: `ha` (KRaft, tres brokers/controladores `kafka-ha-1..3`, puertos de host `19094–19096`, Kafka UI en `http://localhost:19085`) y `zk` (tres ZooKeeper `zk1..3`, brokers `broker1..3`, puertos `19194–19196`, Kafka UI en `http://localhost:19185`). Los clientes de la demo usan el listener interno del cluster seleccionado. No mezclar estos archivos con el Compose de la aplicación.

## Operación

Requiere Docker Compose v2 con `up --wait`, Bash y Docker en el PATH. El script PowerShell reutiliza Bash: en Windows requiere Git for Windows (no WSL); en Linux/macOS usa el Bash del PATH. `start` no recrea contenedores existentes; `stop` solo detiene la lista explícita de servicios del proyecto seleccionado y conserva volúmenes, contenedores y topics.

```powershell
.\scripts\kafka-demo.ps1 ha start
.\scripts\kafka-demo.ps1 ha health
.\scripts\kafka-demo.ps1 ha create demo-replicacion
.\scripts\kafka-demo.ps1 ha topics demo-replicacion
.\scripts\kafka-demo.ps1 ha produce demo-replicacion 'mensaje de prueba'
.\scripts\kafka-demo.ps1 ha consume demo-replicacion 1 lectores-demo
.\scripts\kafka-demo.ps1 ha lag lectores-demo
.\scripts\kafka-demo.ps1 ha failover --confirm
# Solo si desea apagar este laboratorio:
.\scripts\kafka-demo.ps1 ha stop
```

```bash
bash scripts/kafka-demo.sh zk start
bash scripts/kafka-demo.sh zk health
bash scripts/kafka-demo.sh zk topics
bash scripts/kafka-demo.sh zk failover --confirm
# Solo si desea apagar este laboratorio:
bash scripts/kafka-demo.sh zk stop
```

Los comandos sirven en ambos modos. Use un topic y grupo nuevos para repetir la práctica: `create` no altera un topic existente y `consume` retoma offsets del grupo si ya existen. `health` exige los servicios esperados, verifica que los tres brokers estén sanos y que Kafka responda a una consulta de topics y, en KRaft, muestra el estado del quorum de metadata. Para Kafka UI el comando exige que esté en ejecución y que su estado sea `healthy` cuando Compose define un healthcheck.

## Keys y tres particiones

Ejecute `.\scripts\kafka-demo.ps1 ha keys` o `bash scripts/kafka-demo.sh zk keys`. La prueba crea un topic de tres particiones con RF=3, publica cuatro registros y comprueba partición, offset y key. Con el particionador por defecto, `f`, `a` y `b` se asignan a las particiones 0, 1 y 2; `f` aparece dos veces en la partición 0 con offsets 0 y 1. Esto demuestra orden dentro de una partición, no entre particiones. Para probar manualmente utilice `produce TOPIC MENSAJE KEY` y `consume-keys TOPIC N GRUPO`.

## Qué demuestra el failover

1. Valida el cluster y crea un topic único de **una partición**, RF=3, `min.insync.replicas=2` y elección de líder fuera del ISR deshabilitada. Una sola partición permite verificar orden y asociar la prueba a un único líder.
2. Exige ISR completo, publica el primer marcador con `acks=all`, y detiene únicamente al líder de esa partición (no necesariamente al controlador). No detiene miembros ZooKeeper.
3. Desde un broker superviviente, espera un líder diferente e ISR=2. Publica un segundo marcador con `acks=all`, consume y verifica ambos mensajes en orden, y muestra el lag del grupo.
4. Reinicia el mismo broker y espera ISR=3. El topic y el grupo quedan como evidencia. Error normal, `INT` o `TERM` intentan restaurar el broker; si se interrumpe Docker o se mata el proceso sin manejo de señales, ejecutar `start` para recuperarlo y comprobar el ISR con `topics TOPIC`.

## Resultados observados (25 de noviembre de 2026)

- **KRaft, keys:** [ejecución real desde PowerShell](evidencia-demo-ha-zk/ha-keys.txt). Tres particiones con RF=3 e ISR completo, cuatro registros verificados y lag 0 en cada partición. `f` conservó el orden en la partición 0.
- **KRaft, failover:** [ejecución real desde PowerShell](evidencia-demo-ha-zk/ha-failover-current.txt). Los tres brokers y Kafka UI estaban `healthy`. Al detener solo `kafka-ha-3`, el líder pasó de 3 a 1 e ISR de 3 a 2; se leyeron ambos marcadores en orden con lag 0. Se reinició el mismo broker y se confirmó la recuperación de ISR=3.
- **ZooKeeper, primeros intentos:** [arranque](evidencia-demo-ha-zk/zk-start.txt) y [estado](evidencia-demo-ha-zk/zk-health.txt) registraron brokers `unhealthy`. La prueba de [keys](evidencia-demo-ha-zk/zk-keys.txt) no encontró un broker sano y el [failover](evidencia-demo-ha-zk/zk-failover.txt) abortó antes de detener servicios. Estos intentos iniciales no constituyen una validación de failover ZK.
- **ZooKeeper, reintento (cuando brokers `healthy`):** [keys](evidencia-demo-ha-zk/zk-keys-retry.txt) y [failover](evidencia-demo-ha-zk/zk-failover-retry.txt). Se repitieron con todos los brokers `healthy`. 4 mensajes con offsets y lag 0; ISR restaurado al broker detenido. En estos casos el failover de una sola partición funcionó como en KRaft.

## Límites y recuperación

Ejecutar solo en el laboratorio, sin operación concurrente de `stop` ni otra prueba de failover en el mismo cluster. Es una detención controlada de un broker, no una prueba de partición de red ni una garantía de disponibilidad durante toda la elección. Con menos de dos réplicas sincronizadas no se contempla continuar escribiendo con `acks=all`.
