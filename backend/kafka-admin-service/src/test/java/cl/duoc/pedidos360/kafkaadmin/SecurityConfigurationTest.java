package cl.duoc.pedidos360.kafkaadmin;

import java.util.List;
import org.apache.kafka.clients.admin.Admin;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityConfigurationTest {
    @Autowired MockMvc mvc;
    @MockBean JwtDecoder decoder;
    @MockBean Admin admin;

    @Test void invalidBearerIsRejectedBeforeKafka() throws Exception {
        when(decoder.decode("invalid")).thenThrow(new BadJwtException("invalid"));
        mvc.perform(get("/api/kafka/topics").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(admin);
    }

    @Test void readerCannotMutate() throws Exception {
        when(decoder.decode("reader")).thenReturn(Jwt.withTokenValue("reader").header("alg", "RS256")
                .subject("reader").claim("roles", List.of("KAFKA_READ")).build());
        mvc.perform(delete("/api/kafka/topics/admin-lab-test").header("Authorization", "Bearer reader"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(admin);
    }

    @Test void brokerTimeoutIsMappedWithoutLeakingDetails() throws Exception {
        when(decoder.decode("reader")).thenReturn(Jwt.withTokenValue("reader").header("alg", "RS256")
                .subject("reader").claim("roles", List.of("KAFKA_READ")).build());
        when(admin.describeCluster(any(org.apache.kafka.clients.admin.DescribeClusterOptions.class))).thenThrow(new org.apache.kafka.common.errors.TimeoutException("fixture detail"));
        mvc.perform(get("/api/kafka/brokers").header("Authorization", "Bearer reader"))
                .andExpect(status().isGatewayTimeout())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.detail")
                        .value("Kafka operation timed out"));
    }

    @Test void invalidPayloadNeverReachesKafka() throws Exception {
        when(decoder.decode("admin")).thenReturn(Jwt.withTokenValue("admin").header("alg", "RS256")
                .subject("admin").claim("roles", List.of("ADMIN")).build());
        mvc.perform(post("/api/kafka/topics").header("Authorization", "Bearer admin")
                .contentType("application/json").content("{\"name\":\"admin-lab-test\",\"partitions\":0,\"replicationFactor\":3}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(admin);
    }

    @Test void missingBearerIsRejected() throws Exception {
        mvc.perform(get("/api/kafka/brokers")).andExpect(status().isUnauthorized());
        verifyNoInteractions(admin);
    }
}
