# Exchanges, Colas y DLQ - Laboratorio Académico

Usar solo un broker de laboratorio aislado. Definir `RABBITMQ_ACADEMIC_PASSWORD` en la sesion local sin registrar su valor. Los ejemplos de ACK/NACK dependen de un consumidor AMQP con confirmacion manual; no se verifican mediante subcomandos `rabbitmqadmin ack` o `nack`.

## Topología Implementada

### Exchanges

| Exchange | Tipo | Durabilidad | Uso |
|----------|------|-------------|-----|
| direct_academic | direct | true | Mensajes de orden directos |
| topic_academic | topic | true | Mensajes de notificaciones temáticos |
| dlx_academic | direct | true | Dead Letter Exchange |

### Colas Principales

| Cola | Exchange | Routing Key | Propósito |
|------|----------|-------------|-----------|
| queue.direct.orders | direct_academic | orders.* | Procesamiento de órdenes directas |
| queue.topic.notifications | topic_academic | notifications.* | Procesamiento de notificaciones |
| queue.fallback.events | fallback (default) | # | Eventos de respaldo |

### Dead Letter Queues (DLQ)

| Cola DLQ | Uso |
|----------|-----|
| dlq.direct.orders | Mensajes no procesados de órdenes directas |
| dlq.topic.notifications | Mensajes no procesados de notificaciones |
| dlq.fallback.events | Mensajes no procesados de eventos fallback |

## Configuración

### Bindings Activos

1. `direct_academic` → `queue.direct.orders` con routing key `orders.*`
2. `topic_academic` → `queue.topic.notifications` con routing key `notifications.*`
3. `direct_academic` → `dlq.direct.orders` con routing key `dead.letter`
4. `topic_academic` → `dlq.topic.notifications` con routing key `dead.letter`

### Vhost

- **Nombre**: /academico
- **Propósito**: Aislamiento del laboratorio académico del entorno productivo

## Pruebas Realizadas

### Publicación Direct

```bash
docker exec rabbit-node1 rabbitmqadmin publish \
  --vhost=/academico \
  --username=admin \
  --password="$RABBITMQ_ACADEMIC_PASSWORD" \
  exchange=direct_academic \
  routing_key=orders.test \
  payload='{"id": 1, "msg": "test-direct"}'
```

### Publicación Topic

```bash
docker exec rabbit-node1 rabbitmqadmin publish \
  --vhost=/academico \
  --username=admin \
  --password="$RABBITMQ_ACADEMIC_PASSWORD" \
  exchange=topic_academic \
  routing_key=notifications.order \
  payload='{"id": 1, "msg": "test-topic"}'
```

### Resultado de Colas

| Cola | Mensajes |
|------|----------|
| queue.direct.orders | 0 |
| queue.topic.notifications | 1 (mensaje recibido) |
| dlq.direct.orders | 0 |
| dlq.topic.notifications | 0 |

## Consideraciones Técnicas

### Tipo de Colas

Las colas utilizadas son de **tipo classic** (clásicas) por defecto, lo que permite:

- Menor número de nodos requerido (mínimo 1)
- Compatibilidad con características avanzadas
- Menor overhead en memoria

### Límites de HA

Con un clúster de 2 nodos:
- Las colas classic no están replicadas por defecto
- No hay tolerancia automática a la caída de nodos para datos de cola
- El equilibrio de carga se maneja entre consumidores, no replicación de datos

### Routing Keys

Las routing keys utilizan patrones:
- `orders.*` - coincide con orders.test, orders.create, etc.
- `notifications.*` - para notificaciones

### DLQ Strategy

Los mensajes no enrutados o rechazados pueden ser configurados para:
- Publicar automáticamente al DLQ
- Configuración mediante `x-dead-letter-exchange` en las colas

## Documentación Relacionada

- `docs/rabbitmq/01-laboratorio-academico.md`
- `docs/rabbitmq/02-arquitectura-dos-nodos.md`
- `docs/rabbitmq/05-limitaciones-ha.md`