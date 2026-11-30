package cl.duoc.pedidos360.kafkaadmin;

import java.util.Map;
import org.apache.kafka.clients.admin.Admin;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class KafkaAdminApplication {
    public static void main(String[] args) {
        SpringApplication.run(KafkaAdminApplication.class, args);
    }

    @Bean(destroyMethod = "close")
    Admin admin(@Value("${kafka.admin.bootstrap-servers}") String bootstrap) {
        return Admin.create(Map.of("bootstrap.servers", bootstrap, "client.id", "pedidos360-kafka-admin",
                "request.timeout.ms", 4000, "default.api.timeout.ms", 8000));
    }
}
