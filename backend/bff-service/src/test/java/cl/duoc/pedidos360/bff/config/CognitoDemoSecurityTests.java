package cl.duoc.pedidos360.bff.config;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("cognito-demo")
class CognitoDemoSecurityTests {
    static final RSAKey KEY;
    static final HttpServer JWKS;
    static final String ISSUER;
    static {
        try {
            KEY = new RSAKeyGenerator(2048).keyID("test").generate();
            JWKS = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            JWKS.createContext("/.well-known/jwks.json", exchange -> {
                byte[] body = ("{\"keys\":[" + KEY.toPublicJWK().toJSONString() + "]}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var out = exchange.getResponseBody()) { out.write(body); }
            });
            JWKS.createContext("/api/productos", exchange -> {
                byte[] body = "[]".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var out = exchange.getResponseBody()) { out.write(body); }
            });
            JWKS.start();
            ISSUER = "http://127.0.0.1:" + JWKS.getAddress().getPort();
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("productos-service.url", () -> ISSUER);
        r.add("demo.jwt.issuer", () -> ISSUER);
        r.add("demo.jwt.client-id", () -> "demo-client");
        r.add("demo.jwt.read-scope", () -> "pedidos360/read");
    }

    @AfterAll static void stop() { JWKS.stop(0); }
    @Autowired MockMvc mvc;
    // The upstream stub only registers the path with the /api prefix.

    private String token(String issuer, String client, String use, String scope, long seconds, RSAKey key) throws Exception {
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test").build(),
                new JWTClaimsSet.Builder().issuer(issuer).subject("test-user").expirationTime(Date.from(Instant.now().plusSeconds(seconds)))
                        .claim("client_id", client).claim("token_use", use).claim("scope", scope).build());
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    @Test void rejectsAbsentMalformedAndInvalidClaims() throws Exception {
        mvc.perform(get("/api/productos")).andExpect(status().isUnauthorized());
        for (String jwt : new String[] {"invalid",
                token("https://wrong.invalid", "demo-client", "access", "pedidos360/read", 600, KEY),
                token(ISSUER, "wrong", "access", "pedidos360/read", 600, KEY),
                token(ISSUER, "demo-client", "id", "pedidos360/read", 600, KEY),
                token(ISSUER, "demo-client", "access", "pedidos360/read", -600, KEY),
                token(ISSUER, "demo-client", "access", "pedidos360/read", 600, new RSAKeyGenerator(2048).generate())}) {
            mvc.perform(get("/api/productos").header("Authorization", "Bearer " + jwt)).andExpect(status().isUnauthorized());
        }
    }

    @Test void enforcesScopeAndExactBusinessPath() throws Exception {
        var jwt = token(ISSUER, "demo-client", "access", "pedidos360/read", 600, KEY);
        mvc.perform(get("/api/productos").header("Authorization", "Bearer " + token(ISSUER, "demo-client", "access", "other", 600, KEY)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/productos").header("Authorization", "Bearer " + jwt)).andExpect(status().isForbidden());
        mvc.perform(get("/api/productos").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk());
    }
}
