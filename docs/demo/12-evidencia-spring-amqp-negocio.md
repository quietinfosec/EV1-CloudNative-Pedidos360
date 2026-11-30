# 5B.13N Evidencia Spring AMQP: Tests de negocio aislados (Pedidos/Productos)

## Objetivo
Ejecutar la suite completa de tests de integración AMQP de negocio (`PedidoServiceRabbitIntegrationTests`, `PedidoConsumerRabbitIntegrationTests`, `ProductoServiceRabbitIntegrationTests`, `ProductoConsumerRabbitIntegrationTests`) en un **vhost aislado** creado y destruido automáticamente, sin modificar la topología original ni usar AWS.

## Configuración del entorno
- **RabbitMQ**: `rabbit-node1` (port 18687, AMQP 5672) del Compose `pedidos360-rabbitmq-academic`
- **JDK**: Microsoft JDK 21.0.13.1 (`<JDK_21_LOCAL>`)
- **Maven**: 3.9.9 offline (`-o -B -ntp`)
- **Base de datos**: H2 in-memory (`jdbc:h2:mem:business_<module>_<uuid>`)
- **Vhost**: aislado `demo.business.<uuid>` (creado y destruido por el script)

## Comando de ejecución
```powershell
$env:JAVA_HOME = "<JDK_21_LOCAL>"
$env:PATH = "<MAVEN_HOME>\bin;$env:PATH"
.\scripts\demo\test-spring-amqp.ps1 -Node rabbit1 -Business
```

## Evidencia esperada (exitosa)

```text
BUSINESS_GUARD utc=2026-11-30T02:15:22.123456700Z node=rabbit1 port=18687 vhost=demo.business.a1b2c3d4e5f67890 container=4e5dfddaba64707e39b85a2c35d807039025375dc97909d882c82f3f8426470f 2026-11-29T07:06:24.254605603Z
BUSINESS_EVIDENCE module=pedidos db=business_pedidos_a1b2c3d4e5f67890 [INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0
BUSINESS_EVIDENCE module=productos db=business_productos_a1b2c3d4e5f67890 [INFO] Tests run: 6, Failures: 0, Errors: 0, Skipped: 0
BUSINESS_GUARD post=unchanged isolated_vhost_removed=true
```

## Tests cubiertos (12 totales)

### Pedidos (6 tests)
| Test | Qué valida |
|------|------------|
| `shouldPublishPedidoCreadoAfterServiceTransactionCommit` | Evento `pedido.creado` publicado tras commit |
| `shouldPublishPedidoActualizadoAfterServiceTransactionCommit` | Evento `pedido.actualizado` publicado tras commit |
| `shouldPublishPedidoCanceladoAfterServiceTransactionCommit` | Evento `pedido.cancelado` publicado tras commit |
| `shouldNotPublishPedidoCreadoWhenOuterTransactionRollsBack` | Rollback evita publicación (outbox) |
| `shouldConsumeValidPedidoEventWithoutDeadLettering` | Consumidor ACK mensaje válido, 0 DLQ |
| `shouldDeadLetterInvalidPedidoEventAfterRetries` | Mensaje inválido → DLQ tras 3 reintentos |

### Productos (6 tests)
| Test | Qué valida |
|------|------------|
| `shouldPublishProductoCreadoAfterServiceTransactionCommit` | Evento `producto.creado` publicado tras commit |
| `shouldPublishOnlyProductoActualizadoWhenStockUnchanged` | Solo `producto.actualizado` si stock no cambia |
| `shouldPublishOnlyStockActualizadoWhenStockChanges` | Solo `producto.stock.actualizado` si stock cambia |
| `shouldNotPublishProductoCreadoWhenOuterTransactionRollsBack` | Rollback evita publicación (outbox) |
| `shouldConsumeValidProductoEventWithoutDeadLettering` | Consumidor ACK mensaje válido, 0 DLQ |
| `shouldDeadLetterInvalidProductoEventAfterRetries` | Mensaje inválido → DLQ tras 3 reintentos |

## Validación de aislamiento
```bash
# Verificar que el vhost se eliminó
docker exec rabbit-node1 rabbitmqctl -q list_vhosts name | grep demo.business
# Debe devolver 0 líneas (vhost eliminado)
```

## Cobertura de errores
- **Rollback de transacción**: Verificado en `shouldNotPublish*WhenOuterTransactionRollsBack`
- **Mensajes inválidos**: Verificado en `shouldDeadLetterInvalid*AfterRetries` (DLQ con `x-death`)
- **Reintentos**: 3 intentos con backoff 500ms antes de DLQ (RetryTemplate)
- **ACK/NACK manual**: ManualAckRabbitHandler controla `basicAck` / `basicNack(requeue=false)`
- **Purgado pre/post**: `AmqpAdmin.purgeQueue()` en `@BeforeEach`/`@AfterEach` (colas declaradas en RabbitMQConfig)
- **Colas efímeras**: Topología declarada por Spring en vhost aislado; desaparece al borrar vhost

## Sin cambios a
- Topología original (`/` o `/academico`)
- RabbitMQ original (`pedidos360-rabbitmq` en 5672/15672)
- AWS (no hay credenciales, no hay S3/RDS)
- Kafka (deshabilitado: `MESSAGING_KAFKA_ENABLED=false`)

## Próximos pasos (Kafka)
El usuario manejará Kafka por separado. Esta evidencia cubre solo la vía RabbitMQ/Spring AMQP para los servicios de negocio Pedidos/Productos.