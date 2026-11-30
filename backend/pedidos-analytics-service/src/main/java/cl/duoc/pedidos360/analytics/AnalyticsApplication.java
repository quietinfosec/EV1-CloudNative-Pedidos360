package cl.duoc.pedidos360.analytics;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.annotation.EnableKafkaStreams;
import org.springframework.kafka.config.StreamsBuilderFactoryBeanConfigurer;
import org.springframework.kafka.streams.KafkaStreamsMicrometerListener;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.streams.StreamsBuilder;

@SpringBootApplication
@EnableKafkaStreams
public class AnalyticsApplication {
    public static void main(String[] args) {
        SpringApplication.run(AnalyticsApplication.class, args);
    }

    @Bean
    StreamsBuilderFactoryBeanConfigurer streamsMetricsConfigurer(MeterRegistry registry) {
        return factory -> factory.addListener(new KafkaStreamsMicrometerListener(registry));
    }

    @Bean
    AnalyticsTopology analyticsTopology(StreamsBuilder builder) {
        AnalyticsTopology topology = new AnalyticsTopology();
        topology.build(builder);
        return topology;
    }
}
