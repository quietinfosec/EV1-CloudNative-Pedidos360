package cl.duoc.pedidos360.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Properties;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TopologyTestDriver;
import org.junit.jupiter.api.Test;

class AnalyticsTopologyTest {
    private static final String ID = "13f7243b-134b-4d96-8ebd-a4df3d820ae1";
    private String event(String type, long pedido, String estado) {
        return event(ID, type, pedido, estado);
    }
    private String event(String id, String type, long pedido, String estado) {
        return "{\"eventId\":\"" + id + "\",\"eventType\":\"" + type + "\",\"eventVersion\":1,"
                + "\"occurredAt\":\"2026-01-01T12:00:00\",\"pedidoId\":" + pedido
                + ",\"estado\":\"" + estado + "\",\"usuarioId\":\"u\",\"total\":12.5}";
    }

    @Test
    void deduplicatesByIdAfterRepartitionAndRejectsUnsupportedVersion() {
        StreamsBuilder builder = new StreamsBuilder();
        new AnalyticsTopology().build(builder);
        var topology = builder.build();
        assertThat(topology.describe().toString()).contains("eventos-por-id-repartition", AnalyticsTopology.DEDUP_STORE);
        Properties props = new Properties();
        props.put(StreamsConfig.APPLICATION_ID_CONFIG, "dedup-test");
        props.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092");
        props.put(StreamsConfig.STATESTORE_CACHE_MAX_BYTES_CONFIG, 0);
        try (TopologyTestDriver driver = new TopologyTestDriver(topology, props)) {
            var input = driver.createInputTopic(AnalyticsTopology.INPUT, Serdes.String().serializer(), Serdes.String().serializer());
            var output = driver.createOutputTopic(AnalyticsTopology.OUTPUT, Serdes.String().deserializer(), AnalyticsTopology.jsonSerde(AnalyticsTopology.AnalyticsEvent.class).deserializer());
            String first = event("pedido.creado", 1, "PENDIENTE");
            input.pipeInput("1", first.replace("\"eventVersion\":1", "\"eventVersion\":2"));
            input.pipeInput("1", first);
            input.pipeInput("1", first);
            // Different source keys can map to different source partitions; same ID is still suppressed.
            input.pipeInput("2", event(ID, "pedido.actualizado", 2, "CONFIRMADO"));
            assertThat(output.readKeyValuesToList()).hasSize(1);
            assertThat(driver.<String, String>getKeyValueStore(AnalyticsTopology.DEDUP_STORE).get(ID)).isEqualTo("1");
            assertThat(driver.<String, AnalyticsTopology.AnalyticsEvent>getKeyValueStore(AnalyticsTopology.STORE).get("PENDIENTE").cantidadEventos()).isEqualTo(1);
            assertThat(driver.<String, AnalyticsTopology.AnalyticsEvent>getKeyValueStore(AnalyticsTopology.STORE).get("CONFIRMADO")).isNull();
        }
    }

    @Test
    void countsEventsPerStateWithTraceabilityAndSkipsBadRecords() {
        StreamsBuilder builder = new StreamsBuilder();
        new AnalyticsTopology().build(builder);
        Properties props = new Properties();
        props.put(StreamsConfig.APPLICATION_ID_CONFIG, "analytics-test");
        props.put(StreamsConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:9092");
        props.put(StreamsConfig.STATESTORE_CACHE_MAX_BYTES_CONFIG, 0);
        try (TopologyTestDriver driver = new TopologyTestDriver(builder.build(), props)) {
            var input = driver.createInputTopic(AnalyticsTopology.INPUT, Serdes.String().serializer(), Serdes.String().serializer());
            var output = driver.createOutputTopic(AnalyticsTopology.OUTPUT, Serdes.String().deserializer(), AnalyticsTopology.jsonSerde(AnalyticsTopology.AnalyticsEvent.class).deserializer());
            input.pipeInput("wrong-key", "not json");
            input.pipeInput("key", "null");
            input.pipeInput("key", "{}");
            input.pipeInput("1", event("pedido.eliminado", 1, "PENDIENTE"));
            input.pipeInput("wrong-key", event("pedido.creado", 1, "PENDIENTE"));
            input.pipeInput("1", event("pedido.creado", 1, "INVALIDO"));
            input.pipeInput("1", event("pedido.creado", 1, "PENDIENTE"));
            input.pipeInput("1", event("23f7243b-134b-4d96-8ebd-a4df3d820ae1", "pedido.actualizado", 1, "PENDIENTE"));
            input.pipeInput("1", event("33f7243b-134b-4d96-8ebd-a4df3d820ae1", "pedido.actualizado", 1, "CONFIRMADO"));
            var results = output.readKeyValuesToList();
            assertThat(results).hasSize(3);
            assertThat(results.get(0).key).isEqualTo("PENDIENTE");
            assertThat(results.get(1).value.cantidadEventos()).isEqualTo(2);
            assertThat(results.get(0).value.eventId().toString()).isEqualTo(ID);
            assertThat(results.get(1).value.pedidoId()).isEqualTo(1L);
            assertThat(results.get(2).key).isEqualTo("CONFIRMADO");
            assertThat(results.get(2).value.cantidadEventos()).isEqualTo(1);
            assertThat(driver.<String, AnalyticsTopology.AnalyticsEvent>getKeyValueStore(AnalyticsTopology.STORE).get("PENDIENTE").cantidadEventos()).isEqualTo(2);
        }
    }
}
