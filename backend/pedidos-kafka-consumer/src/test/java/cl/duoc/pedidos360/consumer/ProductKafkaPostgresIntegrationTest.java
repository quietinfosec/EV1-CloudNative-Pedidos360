package cl.duoc.pedidos360.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/** Opt in with -DproductKafkaPostgresTest=true on the dedicated Docker test network. */
@EnabledIfSystemProperty(named = "productKafkaPostgresTest", matches = "true")
class ProductKafkaPostgresIntegrationTest {
    private static final String BOOTSTRAP = "p3-product-test-kafka:9092";
    private static final String CLUSTER = "UHJvZHVjdFRlc3RDbHVzdA";
    private static final String DB = "product_consumer_test";
    private static final String DB_URL = "jdbc:postgresql://p3-product-test-pg:5432/" + DB;
    private static final String DB_PASSWORD = "test-only";

    @Test
    void retainsProductAuditOnRestartDeduplicatesReplayAndRoutesPoisonRecordsToProductDlt() throws Exception {
        String id = UUID.randomUUID().toString();
        String productTopic = "lab.product-consumer." + id;
        String orderTopic = "lab.order-consumer." + id;
        String group = "lab.consumer." + id;
        String schema = "test_" + id.replace('-', '_');
        String dlt = productTopic + ".DLT";
        var productPartition = new TopicPartition(productTopic, 0);
        var orderPartition = new TopicPartition(orderTopic, 0);
        UUID eventId = UUID.randomUUID();
        UUID nextEventId = UUID.randomUUID();
        String original = event(eventId, "producto.creado", 42);
        String invalid = event(UUID.randomUUID(), "", 42);
        String malformed = "{not-json";

        try (var admin = AdminClient.create(Map.of("bootstrap.servers", BOOTSTRAP,
                     "request.timeout.ms", 5000, "default.api.timeout.ms", 10000));
             var db = DriverManager.getConnection(DB_URL, DB, DB_PASSWORD);
             var sql = db.createStatement()) {
            assertThat(admin.describeCluster().clusterId().get(10, TimeUnit.SECONDS)).isEqualTo(CLUSTER);
            assertThat(db.getCatalog()).isEqualTo(DB);
            admin.createTopics(List.of(productTopic, dlt, orderTopic, orderTopic + ".DLT").stream()
                    .map(topic -> new NewTopic(topic, 1, (short) 1)).toList()).all().get(10, TimeUnit.SECONDS);
            sql.execute("CREATE SCHEMA " + schema);
            try {
                sql.execute("SET search_path TO " + schema);
                sql.execute(Files.readString(Path.of("schema.sql")));
                try (var productSchema = getClass().getResourceAsStream("/product-audit-schema.sql")) {
                    sql.execute(new String(productSchema.readAllBytes(), StandardCharsets.UTF_8));
                }
                try (var producer = new KafkaProducer<String, String>(Map.of(
                             "bootstrap.servers", BOOTSTRAP, "max.block.ms", 10000,
                             "key.serializer", StringSerializer.class, "value.serializer", StringSerializer.class));
                     var dlts = new KafkaConsumer<String, byte[]>(Map.of(
                             "bootstrap.servers", BOOTSTRAP, "enable.auto.commit", false,
                             "key.deserializer", StringDeserializer.class,
                             "value.deserializer", ByteArrayDeserializer.class))) {
                    var productDlt = new TopicPartition(dlt, 0);
                    var orderDlt = new TopicPartition(orderTopic + ".DLT", 0);
                    dlts.assign(List.of(productDlt, orderDlt));
                    dlts.seekToBeginning(dlts.assignment());
                    try (var first = start(schema, group, orderTopic, productTopic)) {
                        send(producer, productTopic, "42", original);
                        awaitOffset(admin, group + "-products", productPartition, 1);
                        assertProductAudit(first, productTopic, eventId, 42, "producto.creado", 0);
                        assertThat(productCount(first)).isEqualTo(1);
                    }

                    // Keep the DB schema and consumer group. Deliver a second Kafka record with the same eventId.
                    send(producer, productTopic, "42", original);
                    send(producer, productTopic, "invalid", invalid);
                    send(producer, productTopic, "malformed", malformed);
                    send(producer, productTopic, "43", event(nextEventId, "producto.actualizado", 43));
                    UUID orderId = UUID.randomUUID();
                    send(producer, orderTopic, "17", """
                            {"eventId":"%s","eventType":"pedido.creado","eventVersion":1,
                             "occurredAt":"2026-01-01T12:00:00","pedidoId":17,"estado":"PENDIENTE"}
                            """.formatted(orderId));
                    try (var restarted = start(schema, group, orderTopic, productTopic)) {
                        awaitOffset(admin, group + "-products", productPartition, 5);
                        awaitOffset(admin, group, orderPartition, 1);
                        assertProductAudit(restarted, productTopic, eventId, 42, "producto.creado", 0);
                        assertProductAudit(restarted, productTopic, nextEventId, 43, "producto.actualizado", 4);
                        assertThat(productCount(restarted)).isEqualTo(2);
                        assertThat(restarted.getBean(AuditRepository.class).existsById(orderId)).isTrue();
                        assertThat(restarted.getBean(AuditRepository.class).count()).isEqualTo(1);

                        Map<String, String> messages = new HashMap<>();
                        // The source offset is committed only after recovery. Read exactly the DLT records produced.
                        var ends = dlts.endOffsets(dlts.assignment(), Duration.ofSeconds(10));
                        assertThat(ends).containsEntry(productDlt, 2L).containsEntry(orderDlt, 0L);
                        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
                            dlts.poll(Duration.ofMillis(250)).forEach(record -> {
                                assertThat(record.topic()).isEqualTo(dlt);
                                assertThat(messages.put(record.key(), new String(record.value(), StandardCharsets.UTF_8)))
                                        .as("duplicate DLT record for %s", record.key()).isNull();
                            });
                            assertThat(messages).containsOnlyKeys("invalid", "malformed");
                        });
                        assertThat(messages.get("malformed")).isEqualTo(malformed);
                        assertThat(messages.get("invalid")).contains("\"productoId\":42", "\"eventType\":\"\"");
                    }
                }
            } finally {
                sql.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    private static ConfigurableApplicationContext start(String schema, String group, String orders, String products) {
        return SpringApplication.run(ConsumerApplication.class,
                "--spring.datasource.url=" + DB_URL + "?currentSchema=" + schema,
                "--spring.datasource.username=" + DB, "--spring.datasource.password=" + DB_PASSWORD,
                "--spring.jpa.hibernate.ddl-auto=validate", "--spring.kafka.bootstrap-servers=" + BOOTSTRAP,
                "--spring.kafka.consumer.group-id=" + group,
                "--spring.kafka.consumer.properties.allow.auto.create.topics=false",
                "--consumer.kafka.enabled=true", "--consumer.kafka.topic=" + orders,
                "--consumer.kafka.product.enabled=true", "--consumer.kafka.product.topic=" + products,
                "--consumer.kafka.product.group-id=" + group + "-products",
                "--consumer.kafka.product.consumer-name=" + group);
    }

    private static String event(UUID eventId, String type, long productId) {
        return """
                {"eventId":"%s","eventType":"%s","eventVersion":1,"occurredAt":"2026-01-01T12:00:00",
                 "productoId":%d,"nombre":"Test product","stock":11,"precio":10.25,"correlationId":"integration-test"}
                """.formatted(eventId, type, productId);
    }

    private static void send(KafkaProducer<String, String> producer, String topic, String key, String value) throws Exception {
        producer.send(new ProducerRecord<>(topic, key, value)).get(10, TimeUnit.SECONDS);
    }

    private static void awaitOffset(AdminClient admin, String group, TopicPartition partition, long expected) {
        await().atMost(Duration.ofSeconds(40)).untilAsserted(() -> {
            var offsets = admin.listConsumerGroupOffsets(group).partitionsToOffsetAndMetadata().get(5, TimeUnit.SECONDS);
            assertThat(offsets).containsKey(partition);
            assertThat(offsets.get(partition).offset()).isEqualTo(expected);
        });
    }

    private static void assertProductAudit(ConfigurableApplicationContext context, String topic, UUID eventId,
                                           long productId, String type, long offset) {
        var row = context.getBean(JdbcTemplate.class).queryForMap("""
                SELECT producto_id, event_type, event_version, correlation_id, outcome,
                       kafka_topic, kafka_partition, kafka_offset, kafka_key
                FROM product_event_audit WHERE event_id = ?
                """, eventId);
        assertThat(row).containsEntry("producto_id", productId).containsEntry("event_type", type)
                .containsEntry("event_version", 1).containsEntry("correlation_id", "integration-test")
                .containsEntry("outcome", "PROCESSED").containsEntry("kafka_topic", topic)
                .containsEntry("kafka_partition", 0).containsEntry("kafka_offset", offset)
                .containsEntry("kafka_key", Long.toString(productId));
    }

    private static long productCount(ConfigurableApplicationContext context) {
        return context.getBean(JdbcTemplate.class).queryForObject("SELECT count(*) FROM product_event_audit", Long.class);
    }
}
