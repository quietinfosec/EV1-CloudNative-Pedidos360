package cl.duoc.pedidos360.consumer;

import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.DelegatingByTypeSerializer;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.util.backoff.ExponentialBackOff;

@Configuration
public class KafkaConfig {
    @Bean
    public DefaultErrorHandler errorHandler(KafkaTemplate<Object, Object> template) {
        var recoverer = new DeadLetterPublishingRecoverer(template,
                (record, exception) -> new TopicPartition(record.topic() + ".DLT", record.partition()));
        // Do not consider the record recovered when the broker rejects/times out the DLT write.
        recoverer.setFailIfSendResultIsError(true);
        var backoff = new ExponentialBackOff(1000L, 2.0);
        backoff.setMaxInterval(10000L);
        backoff.setMaxElapsedTime(30000L);
        var handler = new DefaultErrorHandler(recoverer, backoff);
        handler.addNotRetryableExceptions(PermanentEventException.class);
        return handler;
    }

    @Bean
    public org.springframework.kafka.core.ProducerFactory<Object, Object> kafkaProducerFactory(
            org.springframework.boot.autoconfigure.kafka.KafkaProperties properties) {
        Map<Class<?>, org.apache.kafka.common.serialization.Serializer<?>> serializers = new LinkedHashMap<>();
        serializers.put(byte[].class, new ByteArraySerializer());
        serializers.put(String.class, new StringSerializer());
        serializers.put(PedidoEvent.class, new JsonSerializer<PedidoEvent>());
        serializers.put(ProductoEvent.class, new JsonSerializer<ProductoEvent>());
        var factory = new org.springframework.kafka.core.DefaultKafkaProducerFactory<Object, Object>(
                properties.buildProducerProperties(null));
        Map<Class<?>, org.apache.kafka.common.serialization.Serializer<?>> keySerializers = new LinkedHashMap<>();
        keySerializers.put(byte[].class, new ByteArraySerializer());
        keySerializers.put(String.class, new StringSerializer());
        factory.setKeySerializer(new DelegatingByTypeSerializer(keySerializers, true));
        factory.setValueSerializer(new DelegatingByTypeSerializer(serializers, true));
        return factory;
    }
}
