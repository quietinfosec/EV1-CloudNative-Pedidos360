package cl.duoc.pedidos360.kafkaadmin;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.DescribeTopicsOptions;
import org.apache.kafka.common.Uuid;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Run with {@code mvn -Dtest=RealKafkaAdminTest test} and explicitly set:
 * KAFKA_ADMIN_IT_ISOLATED=true, KAFKA_ADMIN_IT_BOOTSTRAP_SERVERS, and
 * KAFKA_ADMIN_IT_EXPECTED_CLUSTER_ID (from trusted provisioning metadata).
 * Use a disposable Kafka cluster that supports topic IDs and topic deletion.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "KAFKA_ADMIN_IT_ISOLATED", matches = "true")
class RealKafkaAdminTest {
    private static final String ISSUER = "https://kafka-admin-it.invalid";
    private static final String AUDIENCE = "kafka-admin-integration-test";
    private static HttpServer jwks;
    private static RSAKey signingKey;

    @Autowired MockMvc mvc;

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) throws IOException, JOSEException {
        String bootstrap = requiredEnv("KAFKA_ADMIN_IT_BOOTSTRAP_SERVERS");
        String expectedId = requiredEnv("KAFKA_ADMIN_IT_EXPECTED_CLUSTER_ID");
        signingKey = new RSAKeyGenerator(2048).keyID("kafka-admin-it").generate();
        byte[] body = ("{\"keys\":[" + signingKey.toPublicJWK().toJSONString() + "]}")
                .getBytes(StandardCharsets.UTF_8);
        jwks = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        jwks.createContext("/jwks", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        jwks.start();
        registry.add("kafka.admin.bootstrap-servers", () -> bootstrap);
        registry.add("kafka.admin.expected-cluster-id", () -> expectedId);
        registry.add("kafka.admin.delete-enabled", () -> true);
        registry.add("kafka.admin.issuer", () -> ISSUER);
        registry.add("kafka.admin.audience", () -> AUDIENCE);
        registry.add("kafka.admin.jwk-set-uri", () -> "http://127.0.0.1:" + jwks.getAddress().getPort() + "/jwks");
    }

    @AfterAll
    static void stopJwks() {
        if (jwks != null) jwks.stop(0);
    }

    @Test
    void signedRolesAndTopicLifecycleAgainstIsolatedKafka() throws Throwable {
        String name = "admin-lab-it-" + UUID.randomUUID();
        String topicPath = "/api/kafka/topics/" + name;
        String reader = bearer("KAFKA_READ", AUDIENCE);
        String operator = bearer("ADMIN", AUDIENCE);
        String createBody = """
                {"name":"%s","partitions":1,"replicationFactor":1,"configs":{"retention.ms":"60000"}}
                """.formatted(name);
        try (Admin probe = Admin.create(Map.of(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, requiredEnv("KAFKA_ADMIN_IT_BOOTSTRAP_SERVERS"),
                AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, 5000,
                AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, 4000))) {
            verifyCluster(probe);
            assertThat(probe.listTopics().names().get(6, TimeUnit.SECONDS)).doesNotContain(name);
            mvc.perform(get("/api/kafka/brokers")).andExpect(status().isUnauthorized());
            mvc.perform(get("/api/kafka/brokers").header("Authorization", bearer("ADMIN", "wrong-audience")))
                    .andExpect(status().isUnauthorized());
            mvc.perform(get("/api/kafka/brokers").header("Authorization", reader))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.clusterId").value(requiredEnv("KAFKA_ADMIN_IT_EXPECTED_CLUSTER_ID")));
            mvc.perform(post("/api/kafka/topics").header("Authorization", reader)
                            .contentType(MediaType.APPLICATION_JSON).content(createBody))
                    .andExpect(status().isForbidden());
            assertThat(probe.listTopics().names().get(6, TimeUnit.SECONDS)).doesNotContain(name);

            Uuid fixtureId = null;
            Throwable failure = null;
            try {
                verifyCluster(probe);
                mvc.perform(post("/api/kafka/topics").header("Authorization", operator)
                                .contentType(MediaType.APPLICATION_JSON).content(createBody))
                        .andExpect(status().isCreated());
                fixtureId = await().atMost(Duration.ofSeconds(20)).ignoreException(java.util.concurrent.ExecutionException.class)
                        .until(() -> topicId(probe, name), id -> id != null && !Uuid.ZERO_UUID.equals(id));
                String expectedTopicId = fixtureId.toString();
                mvc.perform(get("/api/kafka/topics").header("Authorization", reader))
                        .andExpect(status().isOk()).andExpect(jsonPath("$[*].name", hasItem(name)));
                mvc.perform(get(topicPath).header("Authorization", reader))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.topicId").value(expectedTopicId));
                verifyCluster(probe);
                mvc.perform(patch(topicPath + "/configs").header("Authorization", operator)
                                .contentType(MediaType.APPLICATION_JSON).content("{\"configs\":{\"retention.ms\":\"120000\"}}"))
                        .andExpect(status().isNoContent());
                verifyCluster(probe);
                mvc.perform(patch(topicPath + "/partitions").header("Authorization", operator)
                                .contentType(MediaType.APPLICATION_JSON).content("{\"partitions\":2}"))
                        .andExpect(status().isNoContent());
                await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> {
                    mvc.perform(get(topicPath + "/configs").header("Authorization", reader))
                            .andExpect(status().isOk()).andExpect(jsonPath("$['retention.ms']").value("120000"));
                    mvc.perform(get("/api/kafka/groups").header("Authorization", reader)).andExpect(status().isOk());
                    mvc.perform(get(topicPath + "/offsets").header("Authorization", reader))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                            .andExpect(jsonPath("$[0].beginningOffset").value(0))
                            .andExpect(jsonPath("$[0].endOffset").value(0));
                });
            } catch (Throwable problem) {
                failure = problem;
                throw problem;
            } finally {
                // Never delete by prefix, guess ownership after a failed create, or bypass the API.
                if (fixtureId != null) {
                    try {
                        verifyCluster(probe);
                        assertThat(topicId(probe, name)).isEqualTo(fixtureId);
                        mvc.perform(delete(topicPath).param("confirm", name).header("Authorization", operator))
                                .andExpect(status().isNoContent());
                        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                                assertThat(probe.listTopics().names().get(6, TimeUnit.SECONDS)).doesNotContain(name));
                    } catch (Throwable cleanupFailure) {
                        if (failure == null) throw cleanupFailure;
                        failure.addSuppressed(cleanupFailure);
                    }
                }
            }
        }
    }

    private static void verifyCluster(Admin probe) throws Exception {
        assertThat(probe.describeCluster().clusterId().get(6, TimeUnit.SECONDS))
                .as("independent Kafka cluster ID check before mutation")
                .isEqualTo(requiredEnv("KAFKA_ADMIN_IT_EXPECTED_CLUSTER_ID"));
    }

    private static Uuid topicId(Admin probe, String name) throws Exception {
        return probe.describeTopics(List.of(name), new DescribeTopicsOptions().timeoutMs(2000))
                .topicNameValues().get(name).get(3, TimeUnit.SECONDS).topicId();
    }

    private static String requiredEnv(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) throw new IllegalStateException(key + " must be explicitly set");
        return value.strip();
    }

    private static String bearer(String role, String audience) throws JOSEException {
        Instant now = Instant.now();
        var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256)
                .type(JOSEObjectType.JWT).keyID(signingKey.getKeyID()).build(),
                new JWTClaimsSet.Builder().issuer(ISSUER).audience(audience).subject("admin-lab-it")
                        .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300)))
                        .claim("roles", List.of(role)).build());
        token.sign(new RSASSASigner(signingKey));
        return "Bearer " + token.serialize();
    }
}
