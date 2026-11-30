# Pruebas de Integración con Microservicios

Usar solo un broker de laboratorio aislado. Definir `RABBITMQ_ACADEMIC_PASSWORD` en la sesion local sin registrar su valor. Los ejemplos de ACK/NACK dependen de un consumidor AMQP con confirmacion manual; no se verifican mediante subcomandos `rabbitmqadmin ack` o `nack`.

## Pruebas de Conexión

### Configuración de Spring Boot

Para conectar Spring Boot al laboratorio académico, use la siguiente configuración en `application.yml`:

```yaml
spring:
  rabbitmq:
    host: 127.0.0.1
    port: 15687
    username: academic
    password: ${ACADEMIC_RABBITMQ_DEFAULT_PASS}
    virtual-host: /academico
    template:
      exchange: direct_academic
      routing-key: orders.test
      exchange-type: direct
```

### Pruebas de Conexión

1. **Iniciar laboratorio académico**: `docker compose -f docker-compose.rabbitmq-academic.yml -p pedidos360-rabbitmq-academic up -d`
2. **Verificar estado**: `curl http://localhost:15687/management/api/health`
3. **Ejecutar aplicación Spring Boot**: `./mvnw spring-boot:run -Dspring-boot.run.profiles=academic`
4. **Verificar envío**: `docker exec rabbit-node1 rabbitmqadmin list queues --vhost=/academico -u academic -p "$RABBITMQ_ACADEMIC_PASSWORD"`

### Pruebas de Envío y Recepción

1. **Enviar mensaje**: `rabbitmqadmin publish --vhost=/academico --username="$ACADEMIC_RABBITMQ_DEFAULT_USER" --password="$ACADEMIC_RABBITMQ_DEFAULT_PASS" exchange=direct_academic routing_key=orders.test payload='{"id": 1, "msg": "test-academic"}'`
2. **Consumir mensaje**: `rabbitmqadmin get queue=queue.direct.orders --vhost=/academico --username="$ACADEMIC_RABBITMQ_DEFAULT_USER" --password="$ACADEMIC_RABBITMQ_DEFAULT_PASS"`
3. **Verificar ACK/NACK**:

### Pruebas de DLQ

1. **Configurar cola con dead-letter**:
   ```bash
   rabbitmqadmin declare queue --vhost=/academico --username="$ACADEMIC_RABBITMQ_DEFAULT_USER" --password="$ACADEMIC_RABBITMQ_DEFAULT_PASS" \
     name=queue.direct.orders \
     durable=true \
     arguments='{"x-dead-letter-exchange": "dlx_academic", "x-dead-letter-routing-key": "dead.letter"}'
   ```

2. **Simular fallo de procesamiento**:
   ```bash
   ```

3. **Verificar mensaje en DLQ**:
   ```bash
   rabbitmqadmin list queues --vhost=/academico -u academic -p "$RABBITMQ_ACADEMIC_PASSWORD"
   ```

## Integración con Spring Boot

Los microservicios pueden usar el mismo patrón de configuración. El laboratorio académico permite pruebas sin afectar el clúster productivo.

## Documentación de Pruebas

Los scripts de prueba están en `scripts/rabbitmq/` y pueden ejecutarse sin afectar otros entornos.