package cl.duoc.pedidos360.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.kafka.streams.KafkaStreamsMicrometerListener;

class ObservabilityTest {
    @Test
    void registersKafkaStreamsMetricsListener() {
        var registry = new SimpleMeterRegistry();
        var factory = new StreamsBuilderFactoryBean();
        new AnalyticsApplication().streamsMetricsConfigurer(registry).configure(factory);
        assertThat(factory.getListeners()).hasSize(1)
                .first().isInstanceOf(KafkaStreamsMicrometerListener.class);
        registry.close();
    }
}
