# RESUMEN DE MI TRABAJO — PEDIDOS360

Estuve trabajando en la consolidación de la entrega EP5/EP6. Me encargué de revisar qué afirmaciones estaban realmente respaldadas por Surefire, SQL y los registros de los brokers, y de separar las pruebas actuales de las evidencias históricas del equipo.

En Spring Boot revisé el caso que se presentaba como rollback: mantener el estado anterior no bastaba para probar que se revirtió una escritura. Dejé documentadas dos pruebas separadas: una fuerza el fallo después de `flush` con Outbox activo en H2; la otra verifica que `AFTER_COMMIT` no llama al puerto de publicación tras revertir, pero sí al confirmar. No equivalen a una prueba sobre RDS.

Para RabbitMQ consolidé la evidencia de cuatro rutas DLQ en un vhost temporal, con comparación de cuerpo y `x-death`. Los listeners de eventos hicieron tres intentos totales, con dos pausas cercanas a 500 ms. Las rutas de dominio utilizaron listeners de prueba. En Kafka dejé el ensayo reproducible de rebalanceo 3 → 2 → 3 y su registro: 12 producidos y 12 consumidos en el laboratorio RF1, no en el broker base. Los laboratorios RF3, el failover, la auditoría persistente, JWT y Angular incluyen trabajo previo del equipo; no me atribuyo su autoría exclusiva.

Dejé el informe y las matrices como punto de partida para la evaluación. Quedaron fuera del alcance la DLQ de auditoría, el rebalanceo de réplicas de negocio y la puerta cloud A2. Antes de continuar, revisen la rama y el estado de publicación, usen exclusivamente laboratorios aislados y no compartan credenciales, tokens ni reportes crudos que los contengan.
