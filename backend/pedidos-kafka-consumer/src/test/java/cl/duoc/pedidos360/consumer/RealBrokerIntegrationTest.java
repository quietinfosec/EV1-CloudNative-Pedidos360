package cl.duoc.pedidos360.consumer;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

/** Opt in with -DrealBrokerTest=true. Never deletes broker resources. */
@EnabledIfSystemProperty(named = "realBrokerTest", matches = "true")
class RealBrokerIntegrationTest {
    private static final String BOOTSTRAP = "localhost:29094";
    private static final String CLUSTER = "TG9hZFRlc3RDbHVzdGVyMQ";

    @Test
    void auditsDuplicatesAndRoutesInvalidRecordsToDlt() throws Exception {
        String id = UUID.randomUUID().toString();
        String topic = "lab.resilience." + id;
        String dlt = topic + ".DLT";
        try (AdminClient admin = AdminClient.create(Map.of(
                "bootstrap.servers", BOOTSTRAP, "request.timeout.ms", "5000",
                "default.api.timeout.ms", "10000"))) {
            assertEquals(CLUSTER, admin.describeCluster().clusterId().get(10, TimeUnit.SECONDS),
                    "Refusing to create topics on an unexpected cluster");
            admin.createTopics(List.of(new NewTopic(topic, 1, (short) 1),
                    new NewTopic(dlt, 1, (short) 1))).all().get(10, TimeUnit.SECONDS);
        }

        Properties producerProperties = new Properties();
        producerProperties.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, BOOTSTRAP);
        producerProperties.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        producerProperties.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        Properties consumerProperties = new Properties();
        consumerProperties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, BOOTSTRAP);
        consumerProperties.put(ConsumerConfig.GROUP_ID_CONFIG, "lab-resilience-check-" + id);
        consumerProperties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        consumerProperties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        consumerProperties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class);

        SpringApplication app = new SpringApplication(ConsumerApplication.class);
        try (ConfigurableApplicationContext context = app.run(
                "--spring.datasource.url=jdbc:h2:mem:consumer_" + id.replace('-', '_') + ";DB_CLOSE_DELAY=-1",
                "--spring.datasource.driver-class-name=org.h2.Driver",
                "--spring.datasource.username=sa", "--spring.datasource.password=",
                "--spring.jpa.hibernate.ddl-auto=create-drop",
                "--spring.kafka.bootstrap-servers=" + BOOTSTRAP,
                "--spring.kafka.consumer.group-id=lab-resilience-consumer-" + id,
                "--spring.kafka.consumer.properties.allow.auto.create.topics=false",
                "--consumer.kafka.enabled=true", "--consumer.kafka.topic=" + topic);
             KafkaProducer<String, String> producer = new KafkaProducer<>(producerProperties);
             KafkaConsumer<String, byte[]> dltConsumer = new KafkaConsumer<>(consumerProperties)) {
            dltConsumer.subscribe(List.of(dlt));
            UUID eventId = UUID.randomUUID();
            String valid = "{\"eventId\":\"" + eventId + "\",\"occurredAt\":\"2026-01-01T12:00:00\","
                    + "\"eventVersion\":1,\"eventType\":\"pedido.creado\",\"pedidoId\":1,\"estado\":\"PENDIENTE\"}";
            producer.send(new ProducerRecord<>(topic, "valid", valid)).get(10, TimeUnit.SECONDS);
            producer.send(new ProducerRecord<>(topic, "valid", valid)).get(10, TimeUnit.SECONDS);
            producer.send(new ProducerRecord<>(topic, "invalid", "{\"eventId\":\"" + UUID.randomUUID()
                    + "\",\"occurredAt\":\"2026-01-01T12:00:00\",\"eventVersion\":1,\"eventType\":\"\",\"pedidoId\":1,\"estado\":\"PENDIENTE\"}"))
                    .get(10, TimeUnit.SECONDS);
            producer.send(new ProducerRecord<>(topic, "malformed", "{not-json"))
                    .get(10, TimeUnit.SECONDS);

            int invalid = 0;
            int malformed = 0;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
            while (System.nanoTime() < deadline && (invalid == 0 || malformed == 0)) {
                for (var record : dltConsumer.poll(Duration.ofMillis(500))) {
                    if ("invalid".equals(record.key())) invalid++;
                    if ("malformed".equals(record.key())) malformed++;
                }
            }
            assertTrue(invalid > 0, "Validation failure must reach DLT");
            assertTrue(malformed > 0, "Deserialization failure must reach DLT");
            AuditRepository repository = context.getBean(AuditRepository.class);
            assertTrue(repository.existsById(eventId));
            assertEquals(1, repository.count(), "Duplicate event must not create another audit row");
        }
    }
}
