# Validación del outbox de Productos

`ProductoOutboxPostgresIntegrationTests` prueba el listener real de Spring, repositorios JPA y relay con PostgreSQL. Usa las migraciones V1/V2 reales del outbox y una tabla `productos` de prueba. No levanta el servicio completo ni su scheduler: cada prueba invoca el relay explícitamente.

- **Commit y rollback:** el producto y sus tres filas de outbox se confirman juntos; tras forzar una excepción se verifica que no persista el producto ni ninguna de las tres filas vistas dentro de la transacción. El UUID de la columna coincide con el del JSON en todos los destinos.
- **Retry:** con un fallo de transporte inyectado, se comprueba `PENDING`, `attempts=1`, disponibilidad futura y el mismo UUID al reintentar. La cabeza pendiente bloquea a su sucesora del mismo producto y destino, pero no a otro destino. La prueba adelanta la disponibilidad mediante SQL en su propia base, sin esperar el backoff.
- **Concurrencia:** dos transacciones reales solapadas; la segunda procesa otro producto mientras la primera mantiene la cabeza bloqueada. La sucesora sólo se entrega después de confirmar la cabeza y no se repite ninguna fila en este escenario.
- **Brokers (opt-in):** Rabbit directo y topic, más Kafka. Un envío Rabbit obligatorio sin binding se devuelve y queda `PENDING`; luego se declara el binding y se procesa el retry. Se leen las dos colas y la partición Kafka para verificar el UUID y, en Kafka, la clave `productoId`.

Esto no demuestra entrega exactamente una vez ante una caída entre el ACK y el commit de `SENT`. Tampoco prueba SQS, consumidores de producción ni failover.

## Evidencia de ejecución — 2026-11-23

JDK 21.0.13.1 (`%TEMP%\opencode\pedidos-jdk21`), PostgreSQL 16, Kafka 3.9.1 y RabbitMQ 4.2. La suite de integración obtuvo **4 pruebas, 0 fallos, 0 errores, 0 omitidas** (`BUILD SUCCESS`): base `lab_producto_outbox_tests_a9c827e631`, topic y vhost `lab_producto_outbox_a9c827e631`. Sólo se crearon recursos aislados; no se reiniciaron servicios ni se modificaron sus configuraciones o datos preexistentes. El intento preliminar falló en el arranque por el driver H2 heredado de las propiedades de prueba; la suite ahora selecciona explícitamente el driver y dialecto PostgreSQL.

La segunda ejecución obtuvo **6 pruebas, 0 fallos, 0 errores, 0 omitidas** (`BUILD SUCCESS`): 5 unitarias y 1 de migración en `lab_producto_outbox_tests_mig_9ca75556b2`, con backfill de una fila legada y comprobación de `aggregate_id` obligatorio.

## Reproducción (PowerShell, desde `backend/productos-service`)

Usar JDK 21 (`JAVA_HOME`); PostgreSQL local en `localhost:55432`. Provisionar **una base nueva y vacía por invocación** con prefijo `lab_producto_outbox_tests_`, asignar su nombre a `PRODUCTO_OUTBOX_TEST_DB` y exportar `DB_USERNAME` y `DB_PASSWORD` sin registrar secretos. El test rechaza otro prefijo o una base con tablas públicas y no borra datos.

```powershell
.\mvnw.cmd -B test '-Dtest=ProductoOutboxPostgresIntegrationTests' '-Dsurefire.excludedGroups=' '-Dgroups=postgres'
```

Para ejecutar también los brokers, exportar `PRODUCTO_OUTBOX_BROKER_RUN` con 10 hexadecimales minúsculas únicos, crear un vhost nuevo `lab_producto_outbox_<id>` en Rabbit local (`5673`) y configurar `PRODUCTO_OUTBOX_RABBIT_USER` y `PRODUCTO_OUTBOX_RABBIT_PASSWORD` de un usuario limitado a ese vhost. La prueba crea un topic nuevo con ese mismo nombre en Kafka local (`9094`); si ya existe, falla. Sin el identificador el caso de brokers se omite. No usar los vhosts/topics existentes. Las bases y namespaces de laboratorio permanecen después de la prueba.

Para probar el backfill y la restricción de V2, usar otra base nueva y ejecutar:

```powershell
.\mvnw.cmd -B test '-Dtest=ProductoOutboxPostgresMigrationTests,OutboxTests' '-Dsurefire.excludedGroups='
```
