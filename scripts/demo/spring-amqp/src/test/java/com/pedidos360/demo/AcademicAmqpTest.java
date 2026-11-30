package com.pedidos360.demo;

import com.rabbitmq.client.GetResponse;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AcademicAmqpTest {
    @Test
    void confirmsPublishesAndVerifiesAckNackAndDeadLetter() {
        String node = System.getenv("ACADEMIC_AMQP_NODE");
        assertTrue("rabbit1".equals(node) || "rabbit2".equals(node), "Use the guarded runner");
        int port = "rabbit1".equals(node) ? 18687 : 18688;
        String id = UUID.randomUUID().toString();
        String source = "demo.spring-amqp." + id + ".source";
        String dead = "demo.spring-amqp." + id + ".dlq";
        var factory = new CachingConnectionFactory("127.0.0.1", port);
        factory.setVirtualHost("/academico");
        factory.setUsername(required("ACADEMIC_AMQP_USER"));
        factory.setPassword(required("ACADEMIC_AMQP_PASS"));
        factory.setConnectionTimeout(5000);
        factory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.SIMPLE);
        try {
            var template = new RabbitTemplate(factory);
            var admin = new RabbitAdmin(template);
            assertEquals(dead, admin.declareQueue(new Queue(dead, false, true, true)));
            assertEquals(source, admin.declareQueue(new Queue(source, false, true, true, Map.of(
                    "x-dead-letter-exchange", "", "x-dead-letter-routing-key", dead))));
            template.invoke(ops -> {
                ops.convertAndSend("", source, "ack:" + id);
                ops.convertAndSend("", source, "nack:" + id);
                ops.waitForConfirmsOrDie(5000);
                return null;
            });
            template.execute(channel -> {
                GetResponse ack = channel.basicGet(source, false);
                assertBody("ack:" + id, ack);
                channel.basicAck(ack.getEnvelope().getDeliveryTag(), false);
                GetResponse nack = channel.basicGet(source, false);
                assertBody("nack:" + id, nack);
                channel.basicNack(nack.getEnvelope().getDeliveryTag(), false, false);
                GetResponse dlq = null;
                for (int i = 0; i < 50 && dlq == null; i++) {
                    dlq = channel.basicGet(dead, false);
                    if (dlq == null) {
                        try { Thread.sleep(100); }
                        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new AssertionError(e); }
                    }
                }
                assertBody("nack:" + id, dlq);
                assertEquals("rejected", dlq.getProps().getHeaders().get("x-first-death-reason").toString());
                assertEquals(source, dlq.getProps().getHeaders().get("x-first-death-queue").toString());
                channel.basicAck(dlq.getEnvelope().getDeliveryTag(), false);
                assertNull(channel.basicGet(source, false));
                assertNull(channel.basicGet(dead, false));
                return null;
            });
        } catch (RuntimeException e) {
            // Avoid writing broker exception messages (which may identify the account).
            throw new AssertionError("AMQP operation failed: " + e.getClass().getSimpleName());
        } finally {
            // Connection-scoped exclusive queues disappear on close; no delete/purge calls.
            factory.destroy();
        }
        System.out.printf("AMQP_EVIDENCE utc=%s node=%s port=%d vhost=/academico source=%s dlq=%s confirms=2 ack_source=1 nack_requeue_false=1 dead_letter_reason=rejected ack_dlq=1 source_empty=true dlq_empty=true%n",
                Instant.now(), node, port, source, dead);
    }

    private static String required(String key) {
        String value = System.getenv(key);
        assertTrue(value != null && !value.isBlank(), "Missing required runner environment");
        return value;
    }

    private static void assertBody(String expected, GetResponse response) {
        assertNotNull(response, "Expected a delivery");
        assertEquals(expected, new String(response.getBody(), StandardCharsets.UTF_8));
    }
}
