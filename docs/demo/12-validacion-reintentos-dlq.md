# 5B.13N — Validación de Reintentos y DLQ

## Resultado: NO PROBADO

Debido a la imposibilidad de ejecutar los tests de negocio reales contra el clúster académico (puerto bloqueado, cf. doc 11), no se ha podido verificar:

1. El comportamiento de los `@RabbitListener` reales ante errores de negocio.
2. El conteo de reintentos de aplicación.
3. El rechazo manual y envío a la cola DLQ (`x-death`).

Se confirma que el clúster académico tiene la infraestructura (exchanges, colas, DLQ) configurada correctamente, tal como se demostró en el test aislado (`AcademicAmqpTest`).
