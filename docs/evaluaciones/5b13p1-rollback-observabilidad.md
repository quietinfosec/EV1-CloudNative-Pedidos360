# Cierre local: actualización y observabilidad (30-11-2026)

## Actualización de Pedidos

Desde la raíz y con Java 21 / Maven 3.9.9, se ejecutaron separadamente los dos selectores de este comando:

```powershell
mvn -o -f backend/pedidos-service/pom.xml '-Dtest=PedidoUpdateRollbackIntegrationTests,PedidoUpdateAfterCommitIntegrationTests' test
```

Cada ejecución: BUILD SUCCESS, 1 prueba, 0 fallos, 0 errores, 0 omitidas. XML en `backend/pedidos-service/target/surefire-reports/TEST-cl.duoc.pedidos360.pedidos.service.*IntegrationTests.xml`; tiempos 14.94 y 15.08 s. No se reejecutaron los 14 casos previos.

- **PASS actual, H2 aislado, Outbox activo.** Proxy Spring real, transacción explícita, `flush`, consulta JDBC y excepción intencional posterior a la escritura. Una nueva transacción verifica estado, usuario, total y los mismos IDs de Outbox iniciales. Scheduler sustituido por mock para excluir entrega asíncrona.
- **PASS actual, listener AFTER_COMMIT, Outbox desactivado.** En este modo se habilita el listener real de producción. No llama al puerto `EventPublisher` simulado al hacer rollback ni antes del commit; el control positivo sí lo llama tras confirmar. No se verifica entrega AMQP ni PostgreSQL con estos dos tests. No hay gancho en código productivo.

```text
ROLLBACK_SQL before_failure=CONFIRMADO outbox=4
ROLLBACK_SQL after_rollback=PENDIENTE outbox=2 original_ids_preserved=true
```

## Kafka

**HISTÓRICO:** [escalamiento](../kafka/35-escalamiento-horizontal.md) documenta asignación en `scale-test-group` del broker de carga: 1, 2, 3 y 4 miembros con distribución 3, 2+1, 1+1+1 y 1+1+1+0. Describe redistribución al incorporar miembros; las tablas son un resumen, no una captura temporal de revocación y reasignación tras pérdida. [Inspección de infraestructura](../kafka/evidencias-final/infra/inspeccion.md) registra grupos inactivos con offsets confirmado/final 4/4 y 2/2, lag cero en registros. Esas instantáneas no son evidencia de grupo activo. **PARTIAL:** falta una traza correlacionada de miembros, asignaciones y offsets antes/durante/después de una salida controlada, y no se creó carga nueva sobre laboratorios preexistentes.
