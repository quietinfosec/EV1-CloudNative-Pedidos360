package cl.duoc.pedidos360.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.KafkaStreams;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

// Disposable broker only: Streams also creates internal topics for its unique application ID.
@EnabledIfEnvironmentVariable(named = "ANALYTICS_E2E", matches = "true")
class KafkaE2ETest {
    @Test
    void processesRealKafkaRecordWithoutPii() throws Exception {
        String bootstrap = System.getenv().getOrDefault("KAFKA_BOOTSTRAP_SERVERS", "localhost:9094");
        String id = UUID.randomUUID().toString();
        String app = "analytics-e2e-" + id;
        String input = app + "-input";
        String output = app + "-output";
        Properties common = new Properties();
        common.put("bootstrap.servers", bootstrap);
        try (AdminClient admin = AdminClient.create(common)) {
            try {
                admin.createTopics(List.of(new NewTopic(input, 1, (short) 1), new NewTopic(output, 1, (short) 1))).all().get();
                StreamsBuilder builder = new StreamsBuilder();
                new AnalyticsTopology().build(builder, input, output);
                Properties streamsConfig = new Properties();
                streamsConfig.putAll(common);
                streamsConfig.put(StreamsConfig.APPLICATION_ID_CONFIG, app);
                streamsConfig.put(StreamsConfig.STATESTORE_CACHE_MAX_BYTES_CONFIG, 0);
                streamsConfig.put(StreamsConfig.PROCESSING_GUARANTEE_CONFIG, StreamsConfig.EXACTLY_ONCE_V2);
                streamsConfig.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
                Properties consumerConfig = new Properties();
                consumerConfig.putAll(common);
                consumerConfig.put(ConsumerConfig.GROUP_ID_CONFIG, app + "-consumer");
                consumerConfig.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
                consumerConfig.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");
                try (KafkaStreams streams = new KafkaStreams(builder.build(), streamsConfig);
                     KafkaConsumer<String, String> consumer = new KafkaConsumer<>(consumerConfig, new StringDeserializer(), new StringDeserializer());
                     KafkaProducer<String, String> producer = new KafkaProducer<>(common, new StringSerializer(), new StringSerializer())) {
                    consumer.subscribe(List.of(output));
                    streams.start();
                    String json = "{\"eventId\":\"" + id + "\",\"eventType\":\"pedido.creado\",\"eventVersion\":1,"
                            + "\"occurredAt\":[2026,1,1,12,0],\"pedidoId\":123,\"estado\":\"PENDIENTE\","
                            + "\"usuarioId\":\"private-user\",\"correlationId\":\"corr-e2e\",\"total\":12}";
                    producer.send(new ProducerRecord<>(input, "123", json)).get();
                    long deadline = System.nanoTime() + Duration.ofSeconds(45).toNanos();
                    boolean found = false;
                    while (System.nanoTime() < deadline && !found) {
                        for (var record : consumer.poll(Duration.ofMillis(500))) {
                            if (record.value() != null && record.value().contains(id)) {
                                assertThat(record.value()).contains("\"eventId\":\"" + id + "\"", "corr-e2e", "occurredAt")
                                        .doesNotContain("usuarioId", "private-user");
                                found = true;
                            }
                        }
                    }
                    assertThat(found).isTrue();
                }
            } finally {
                // Preserve all test and Streams internal topics; deleting data is prohibited.
            }
        }
    }
}
