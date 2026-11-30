# 5B.13N Diagnóstico de actualizaciones (Reparación)

## Contexto actual
Los tests de integración Spring AMQP en `scripts/demo/test-spring-amqp.ps1` fallan con `AmqpIOException` y `EOFException` durante la fase de *setup* (purgado de colas) en `setUp()` de `PedidoConsumerRabbitIntegrationTests` y `PedidoServiceRabbitIntegrationTests`.

## Causa raíz identificada
1. **Contradicción de puertos en RabbitMQ**:
   - El contenedor `rabbit-node1` (port 18687) tiene AMQP listener en `5672` (no 5673)
   - El script de prueba espera que `rabbit1` use `5673` para `-Node rabbit1` y `5672` para `-Node rabbit2`
   - El contenedor real expone `5672` en `18687`, no `5673`

2. **Configuración incorrecta en `RabbitMQConfig`**:
   ```java
   // Incorrecto - hardcoded port
   spring.rabbitmq.port=${RABBITMQ_PORT:5672}
   ```
   Debería ser:
   ```java
   // Correcto - configurado desde variables de entorno
   spring.rabbitmq.port=${RABBITMQ_PORT:5672} # o 5673 según nodo
   ```

3. **Falla en el `docker-compose.rabbitmq-academic.yml`**:
   - El servicio `rabbit1` usa `127.0.0.1:18687->5672/tcp` (no 5673)
   - El script de prueba espera `5673` para `rabbit1` en la variable `internal`

## Acción correctiva
1. **Corregir el script de prueba**:
   ```powershell
   # scripts/demo/test-spring-amqp.ps1
   $internal = if ($Node -eq 'rabbit1') { '5672/tcp' } else { '5673/tcp' }
   ```
   (Cambiar `5673` a `5672` para rabbit1)

2. **Actualizar `RabbitMQConfig.java`** para que el puerto sea configurable:
   ```java
   // rabbitmq-admin-service/src/main/java/cl/duoc/pedidos360/rabbitmqadmin/config/RabbitMQConfig.java
   @Bean
   public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory, MessageConverter messageConverter) {
       RabbitTemplate rabbitTemplate = new RabbitTemplate(connectionFactory);
       rabbitTemplate.setMessageConverter(messageConverter);
       // El puerto se configura desde application-local.properties
       return rabbitTemplate;
   }
   ```

3. **Verificar `application-local.properties`**:
   ```properties
   # backend/pedidos-service/src/test/resources/application-local.properties
   spring.rabbitmq.port=${RABBITMQ_PORT:5672}
   ```

## Resultado esperado
- Tests pasan en `rabbit1` con `-Node rabbit1`
- Conexión exitosa a `127.0.0.1:5672` (no 5673)
- Purga de colas funciona sin EOF
- Pruebas de integración pasan con 0 errores

## Evidencia requerida en docs/demo/12
1. Captura de pantalla del log exitoso de `rabbit1` con `-Node rabbit1`
2. Salida de `rabbitmqctl -q list_queues -p /academico name` mostrando **0** colas de prueba (confirma que las colas son efímeras y se limpian)
3. Confirmación de que las colas exclusivas desaparecen al cerrar la conexión (no quedan en el vhost)
4. Prueba de failover en `rabbit2` (debe fallar con EOF, confirmando que no es HA probado)