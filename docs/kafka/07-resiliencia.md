# Resiliencia Kafka: implementación parcial y límites

## Estado

Se añadió `backend/pedidos-kafka-consumer`, un consumidor **independiente, opt-in y desactivado por defecto**, que registra una auditoría idempotente en una base dedicada. No modifica pedidos ni la arquitectura RabbitMQ. **No constituye resiliencia completa del pipeline existente**: no sustituye ni intercepta `pedidos-analytics-service`, que usa Kafka Streams y todavía descarta registros inválidos y no deduplica eventos. Tampoco existe inspección o replay administrativo seguro. No habilitarlo para producción hasta resolver las brechas de esta página.

## Diseño implementado

- `PedidoEvent`: DTO tipado con Jakarta Bean Validation; `eventId`, `occurredAt`, `eventType`, versión 1, `pedidoId` positivo y estado requeridos. El `correlationId` opcional se restringe a caracteres seguros.
- `ErrorHandlingDeserializer` con delegate JSON del valor y deserializador de clave; los errores de deserialización llegan al error handler con contexto, sin registrar el payload en el listener.
- `PedidoListener`: validación, `PermanentEventException` para datos inválidos, MDC con correlationId saneado y eliminación del MDC al finalizar.
- `DefaultErrorHandler` con `ExponentialBackOff` de 1 s, multiplicador 2, máximo 10 s e intervalo máximo acumulado 30 s. Errores permanentes se declaran no reintentables; otros errores se reintentan y, al agotarse, se intentan enviar a DLT. Un fallo de infraestructura prolongado también puede terminar en DLT: requiere alerta y tratamiento operativo; no garantiza procesamiento posterior automático.
- `DeadLetterPublishingRecoverer` dirige al topic `<origen>.DLT` con la misma partición y headers estándar de fallo/origen de Spring Kafka. Los serializadores aceptan DTO/bytes y claves string/bytes. `setFailIfSendResultIsError(true)` evita considerar exitosa una recuperación cuando el envío a DLT falla; el offset problemático no debe avanzar sin recuperación. Asegurar que DLT tenga al menos las mismas particiones. `acks=all` e idempotencia configurados para el productor DLT.
- Auto-commit desactivado; modo `record`, consumidor `read_committed`. El registro exitoso retorna tras transacción local de JPA; la recuperación DLT espera el resultado del envío antes de tratar el fallo como recuperado. BD y offset no son una transacción distribuida: puede haber redelivery después de commit y antes de confirmación del offset.
- `AuditService` persiste el efecto de auditoría en tabla `consumer_event_audit` con PK `eventId`, en transacción local. Un mismo evento secuencial no genera otra fila. La unicidad protege duplicados concurrentes, pero la carrera entre consulta e inserción y la recuperación del conflicto en PostgreSQL real no se han probado. No detecta `eventId` reutilizado con otro payload. No elimina ni cambia pedidos.
- El `correlationId` forma parte del DTO y registro de auditoría si existe. Los headers de excepción/origen los aporta el recoverer; **no se ha probado que el correlationId dentro del JSON se copie como header DLT**. Un JSON ilegible solo permite conservar bytes/headers originales. DLT puede contener PII y trazas: aplicar ACL y retención restringida, nunca publicar su contenido en logs abiertos.

## Aislamiento y configuración

El módulo exige configuración de datasource explícita; `schema.sql` se ejecuta **solo** en una BD PostgreSQL dedicada y aprobada, nunca en la BD de pedidos. `ddl-auto=validate`; no se aplica migración automática. Establecer `CONSUMER_DB_URL`, `CONSUMER_DB_USER`, `CONSUMER_DB_PASSWORD`, `CONSUMER_KAFKA_BOOTSTRAP` y grupo propio. El listener se habilita expresamente con `--consumer.kafka.enabled=true`; el topic se selecciona con `--consumer.kafka.topic=...`. La base no viene embebida en runtime; H2 solo se usa en tests. El broker local de Compose normal es `localhost:9094`.

## Resultados de pruebas verificables

Fecha 2026-11-09. JDK 21.0.12.1, wrapper desde `backend/pedidos-service`. Se utilizó el broker de laboratorio `localhost:29094`, verificado con cluster ID `TG9hZFRlc3RDbHVzdGVyMQ`, y una H2 efímera. El test crea topic y DLT nuevos con prefijo `lab.resilience.<UUID>` y no los elimina; no usa topics del dominio.

```powershell
.\mvnw.cmd -f ..\pedidos-kafka-consumer\pom.xml '-DrealBrokerTest=true' test
```

La ejecución terminó con **2 pruebas, 0 fallos, 0 errores y 0 omitidas** (`BUILD SUCCESS`).

| Escenario | Evidencia y alcance |
|---|---|
| Duplicado secuencial | `AuditServiceTest`: misma ID produce una fila en H2. |
| JSON malformado y payload inválido | `RealBrokerIntegrationTest`: broker real de laboratorio, ambos observados en DLT. |
| Duplicado en Kafka | Mismo test broker: dos registros válidos con mismo eventId y una sola fila H2. |
| Error temporal, permanente de negocio y retry agotado | **No verificados** por pruebas específicas de inyección de fallo y temporización. |
| DLT inaccesible, offset tras fallo y caída de broker | **No verificados** contra broker. |
| Reinicio del consumer | **No probado**. |
| Replay administrativo y replay sin duplicar efectos | **No implementado ni probado**. |
| Concurrencia PostgreSQL real, ACL, TLS/SASL, comprobación JWT | **No probados**. |

El test de integración verifica recepción DLT por clave, no todas las cabeceras, la confirmación del offset ni recuperación tras reinicio. Revisar informes `backend/pedidos-kafka-consumer/target/surefire-reports/` tras ejecutar: son artefactos locales y no una evidencia permanente del repositorio.

## Bloqueos antes de habilitar replay y afirmar resiliencia completa

1. Implementar el manejo equivalente en **Kafka Streams**; `DefaultErrorHandler` de Spring Kafka solo gestiona listeners de contenedor, no la topología Streams. Diseñar DLT transaccional para bytes inválidos y pruebas de fallos.
2. Deduplicar y reconciliar la agregación Streams por `eventId`, o hacer replay en un pipeline y topic aislados: reinyectar en `pedidos.eventos` hoy puede inflar `pedidos.analytics`. El replay agrega al final y no restablece el orden histórico.
3. Crear un servicio administrativo con JWT de issuer/audience obligatorios y rol dedicado, autorización, allowlist estricta DLT→origen, inspección limitada sin exposición de PII, dry-run, límites, idempotencia de solicitud, trazabilidad de actor y auditoría durable. Garantizar política de reintentos y evitar bucles DLT. **No se expuso ningún endpoint inseguro como sustituto.**
4. Probar fallo/recuperación de envío DLT y offsets, retry recuperado y agotado, reinicio, replays duplicados, duplicados concurrentes con PostgreSQL real y cambios del contrato. Agregar métricas/alertas de DLT y lag.
5. Implementar outbox en pedidos para cerrar la ventana existente entre commit PostgreSQL y publicación Kafka; la DLT no recupera eventos que nunca llegaron al broker.

La implementación es una base acotada, no una garantía de entrega exactly-once ni una funcionalidad de replay. El clúster de laboratorio permanece con sus topics de prueba; no se eliminaron datos.
