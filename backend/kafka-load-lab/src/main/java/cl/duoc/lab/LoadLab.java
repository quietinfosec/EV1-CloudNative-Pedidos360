package cl.duoc.lab;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;

/** Local-only synthetic load generator. Never provisions Kafka resources. */
public final class LoadLab {
    record Config(String bootstrap, String lab, String topic, int count, String mode, Path csv, Path markdown, long delayMs) {
        static Config parse(String[] args) {
            if (args.length % 2 != 0) throw new IllegalArgumentException("Expected --name value pairs");
            Map<String, String> values = new HashMap<>();
            Set<String> allowed = Set.of("bootstrap", "lab", "topic", "count", "mode", "csv", "markdown", "delay-ms");
            for (int i = 0; i < args.length; i += 2) {
                if (!args[i].startsWith("--") || !allowed.contains(args[i].substring(2)) || values.putIfAbsent(args[i].substring(2), args[i + 1]) != null)
                    throw new IllegalArgumentException("Unknown or duplicate option: " + args[i]);
            }
            for (String key : allowed) if (!values.containsKey(key) || values.get(key).isBlank()) throw new IllegalArgumentException("Missing --" + key);
            String bootstrap = values.get("bootstrap");
            if (!bootstrap.equals("localhost:29094") && !bootstrap.equals("127.0.0.1:29094"))
                throw new IllegalArgumentException("Bootstrap must be exactly localhost:29094 or 127.0.0.1:29094");
            String lab = values.get("lab"), topic = values.get("topic");
            if (!lab.matches("[a-zA-Z0-9_-]{1,40}") || !topic.matches("lab\\.load\\.[a-zA-Z0-9_-]+(?:\\.[a-zA-Z0-9_-]+)*"))
                throw new IllegalArgumentException("Invalid lab identifier or topic (must start lab.load.)");
            int count = Integer.parseInt(values.get("count"));
            long delay = Long.parseLong(values.get("delay-ms"));
            if (count < 100 || count > 100000 || delay < 0 || delay > 60000 || !Set.of("baseline", "optimized").contains(values.get("mode")))
                throw new IllegalArgumentException("Invalid count, delay or mode");
            Path csv = Path.of(values.get("csv")), markdown = Path.of(values.get("markdown"));
            if (csv.toAbsolutePath().normalize().equals(markdown.toAbsolutePath().normalize())) throw new IllegalArgumentException("Output paths must differ");
            return new Config(bootstrap, lab, topic, count, values.get("mode"), csv, markdown, delay);
        }
    }
    static Properties producerProperties(Config c) {
        Properties p = new Properties();
        p.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, c.bootstrap());
        p.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        p.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        p.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        p.put(ProducerConfig.ACKS_CONFIG, "all");
        p.put(ProducerConfig.BATCH_SIZE_CONFIG, c.mode().equals("optimized") ? 32768 : 16384);
        p.put(ProducerConfig.LINGER_MS_CONFIG, c.mode().equals("optimized") ? 20 : 0);
        p.put(ProducerConfig.COMPRESSION_TYPE_CONFIG, c.mode().equals("optimized") ? "snappy" : "none");
        return p;
    }
    static double percentile(List<Long> nanos, double p) {
        if (nanos.isEmpty()) return Double.NaN;
        List<Long> sorted = new ArrayList<>(nanos); Collections.sort(sorted);
        return sorted.get((int) Math.ceil(p * sorted.size()) - 1) / 1_000_000.0;
    }
    public static void main(String[] args) throws Exception {
        Config c = Config.parse(args);
        Properties adminProps = new Properties(); adminProps.put("bootstrap.servers", c.bootstrap()); adminProps.put("request.timeout.ms", "10000");
        try (AdminClient admin = AdminClient.create(adminProps)) {
            if (!"TG9hZFRlc3RDbHVzdGVyMQ".equals(admin.describeCluster().clusterId().get(15, TimeUnit.SECONDS))) throw new IllegalArgumentException("Unexpected cluster ID; refusing to write");
            if (!admin.listTopics().names().get(15, TimeUnit.SECONDS).contains(c.topic())) throw new IllegalArgumentException("Topic must already exist: " + c.topic());
            // Kafka brokers may advertise remote addresses even when bootstrap is local. Reject them before producer/consumer start.
            for (var node : admin.describeCluster().nodes().get(15, TimeUnit.SECONDS))
                if (!Set.of("localhost", "127.0.0.1", "::1", "[::1]").contains(node.host().toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("Non-local advertised broker: " + node.host());
        }
        String run = UUID.randomUUID().toString();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch ready = new CountDownLatch(1);
        CountDownLatch producerDone = new CountDownLatch(1);
        Future<Long> lag = executor.submit(() -> consume(c, run, ready, producerDone));
        List<Long> latencies = Collections.synchronizedList(new ArrayList<>());
        AtomicLong errors = new AtomicLong(); CountDownLatch callbacks = new CountDownLatch(c.count());
        long start = 0, end = 0;
        try {
            if (!ready.await(30, TimeUnit.SECONDS)) { if (lag.isDone()) lag.get(); throw new IllegalStateException("Consumer did not become ready"); }
            try (KafkaProducer<String, String> producer = new KafkaProducer<>(producerProperties(c))) {
                start = System.nanoTime();
                for (int i = 0; i < c.count(); i++) {
                    long sent = System.nanoTime();
                    String payload = "{\"kind\":\"synthetic-order\",\"lab\":\"" + c.lab() + "\",\"run\":\"" + run + "\",\"sequence\":" + i + ",\"items\":[{\"sku\":\"LAB-001\",\"quantity\":2,\"unitPrice\":1250}],\"currency\":\"CLP\"}";
                    try { producer.send(new ProducerRecord<>(c.topic(), "synthetic-" + (i % 1000), payload), (metadata, error) -> {
                        if (error == null) latencies.add(System.nanoTime() - sent); else errors.incrementAndGet();
                        callbacks.countDown();
                    }); } catch (Exception ex) { errors.incrementAndGet(); callbacks.countDown(); }
                }
                if (!callbacks.await(180, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting for all producer callbacks; results unavailable");
                end = System.nanoTime();
            }
            producerDone.countDown();
            long remainingLag = lag.get(90, TimeUnit.SECONDS);
            double seconds = (end - start) / 1_000_000_000.0;
            String csv = "lab,run,topic,mode,count,success,errors,duration_seconds,throughput_per_second,p50_ms,p95_ms,p99_ms,consumer_lag\n" +
                    String.format(Locale.ROOT, "%s,%s,%s,%s,%d,%d,%d,%.6f,%.3f,%.3f,%.3f,%.3f,%d%n", c.lab(), run, c.topic(), c.mode(), c.count(), latencies.size(), errors.get(), seconds, latencies.size() / seconds, percentile(latencies, .50), percentile(latencies, .95), percentile(latencies, .99), remainingLag);
            Files.writeString(c.csv(), csv, StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE_NEW);
            String markdown = String.format(Locale.ROOT, "# Kafka load lab%n%n- Lab: %s%n- Run: %s%n- Topic: %s%n- Mode: %s%n- Count: %d%n- Success: %d%n- Errors: %d%n- Duration: %.6f s%n- Throughput: %.3f records/s%n- Callback latency p50/p95/p99: %.3f / %.3f / %.3f ms%n- Slow consumer group: lab-load-%s%n- Consumer delay: %d ms/record%n- Consumer lag at producer completion: %d records (all topic partitions, includes unrelated traffic)%n", c.lab(), run, c.topic(), c.mode(), c.count(), latencies.size(), errors.get(), seconds, latencies.size() / seconds, percentile(latencies, .50), percentile(latencies, .95), percentile(latencies, .99), run, c.delayMs(), remainingLag);
            Files.writeString(c.markdown(), markdown, StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE_NEW);
            System.out.print(csv);
            if (errors.get() > 0) throw new IllegalStateException("Producer callbacks reported errors: " + errors.get());
        } finally { lag.cancel(true); executor.shutdownNow(); }
    }
    private static long consume(Config c, String run, CountDownLatch ready, CountDownLatch producerDone) {
        Properties p = new Properties(); p.put("bootstrap.servers", c.bootstrap()); p.put("group.id", "lab-load-" + run);
        p.put("key.deserializer", StringDeserializer.class.getName()); p.put("value.deserializer", StringDeserializer.class.getName());
        p.put("auto.offset.reset", "latest"); p.put("enable.auto.commit", "false"); p.put("allow.auto.create.topics", "false"); p.put("max.poll.records", "1");
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(p)) {
            consumer.subscribe(List.of(c.topic()));
            while (consumer.assignment().isEmpty()) consumer.poll(Duration.ofMillis(200));
            // Resolve latest offsets before announcing readiness.
            for (TopicPartition partition : consumer.assignment()) consumer.position(partition);
            ready.countDown();
            while (producerDone.getCount() > 0 && !Thread.currentThread().isInterrupted()) {
                ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(200));
                for (var ignored : records) if (c.delayMs() > 0) try { Thread.sleep(c.delayMs()); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            }
            Map<TopicPartition, Long> ends = consumer.endOffsets(consumer.assignment());
            long lag = 0; for (TopicPartition partition : consumer.assignment()) lag += Math.max(0, ends.get(partition) - consumer.position(partition));
            return lag;
        }
    }
}
