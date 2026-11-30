# Kafka load lab (CLI aislada)

Genera únicamente pedidos sintéticos sin PII; no usa servicios ni datos de pedidos reales. No crea, modifica ni borra topics. Requiere topic `lab.load.*` preexistente, bootstrap exactamente `localhost:29094` o `127.0.0.1:29094` y cluster ID `TG9hZFRlc3RDbHVzdGVyMQ`. También rechaza brokers anunciados no locales. **Estas comprobaciones reducen el riesgo, pero localhost/puerto y cluster ID no prueban que el entorno no sea producción**: verifique manualmente el entorno y el topic antes de ejecutar. El identificador de laboratorio es obligatorio.

Desde `backend/pedidos-service`, con JDK 21:

```powershell
.\mvnw.cmd -f ..\kafka-load-lab\pom.xml test package
cd ..\kafka-load-lab
java -jar target\kafka-load-lab-1.0.0.jar --bootstrap localhost:29094 --lab ensayo1 --topic lab.load.test --count 1000 --mode baseline --csv baseline.csv --markdown baseline.md --delay-ms 10
java -jar target\kafka-load-lab-1.0.0.jar --bootstrap localhost:29094 --lab ensayo1 --topic lab.load.test --count 1000 --mode optimized --csv optimized.csv --markdown optimized.md --delay-ms 10
```

Todas las opciones son obligatorias; rutas de salida explícitas distintas, archivos nuevos (no se sobrescriben). `count`: 100–100000; `delay-ms`: 0–60000. Baseline: batch 16384, linger 0, sin compresión; optimizado: batch 32768, linger 20 ms, snappy. Ambos usan idempotencia y acks=all. Comparar usando idénticos N, topic, delay y condiciones del broker, preferiblemente topic exclusivo y sin tráfico externo. Cada ejecución usa grupo consumidor único, desde latest, y mide lag agregado tras completar callbacks del productor; puede incluir tráfico ajeno y no es medida exclusiva de la ejecución. La latencia comprende desde send hasta callback exitoso; percentiles nearest-rank; throughput = callbacks exitosos / duración de envío hasta el último callback. El lag usa la posición local del consumidor, no offsets confirmados; el consumidor no confirma offsets. Si falla el consumidor o no se puede medir lag la ejecución falla; no se debe interpretar como lag cero. Los errores de envío se cuentan y provocan salida fallida después de escribir resultados.
