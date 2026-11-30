package cl.duoc.pedidos360.analytics;

import java.time.LocalDateTime;
import java.util.UUID;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.kafka.common.serialization.Serde;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.Grouped;
import org.apache.kafka.streams.kstream.Materialized;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.kstream.Repartitioned;
import org.apache.kafka.streams.kstream.ValueTransformerWithKey;
import org.apache.kafka.streams.processor.ProcessorContext;
import org.apache.kafka.streams.state.KeyValueStore;
import org.apache.kafka.streams.state.Stores;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AnalyticsTopology {
    static final String INPUT = "pedidos.eventos";
    static final String OUTPUT = "pedidos.analytics";
    static final String STORE = "eventos-por-estado";
    static final String DEDUP_STORE = "eventos-procesados";
    private static final Logger LOG = LoggerFactory.getLogger(AnalyticsTopology.class);
    private static final ObjectMapper MAPPER = JsonMapper.builder().findAndAddModules()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();

    // Only fields needed for the aggregation are mandatory; other PedidoEvent fields are accepted.
    public record PedidoEvent(UUID eventId, String eventType, Integer eventVersion,
                              LocalDateTime occurredAt, Long pedidoId, String estado, String correlationId) { }
    public record AnalyticsEvent(String estado, long cantidadEventos, UUID eventId,
                                 Long pedidoId, String eventType, LocalDateTime occurredAt, String correlationId) { }

    static <T> Serde<T> jsonSerde(Class<T> type) {
        return Serdes.serdeFrom((topic, value) -> {
            if (value == null) return null;
            try { return MAPPER.writeValueAsBytes(value); }
            catch (Exception e) { throw new IllegalArgumentException("Cannot serialize " + type.getSimpleName(), e); }
        }, (topic, bytes) -> {
            if (bytes == null) return null;
            try { return MAPPER.readValue(bytes, type); }
            catch (Exception e) {
                LOG.warn("Ignoring invalid {} JSON on topic {}", type.getSimpleName(), topic);
                return null;
            }
        });
    }

    static boolean valid(PedidoEvent event) {
        return event != null && event.eventId() != null && event.eventVersion() != null
                && event.eventVersion() == 1 && event.occurredAt() != null
                && event.pedidoId() != null && event.pedidoId() > 0
                && event.estado() != null && java.util.Set.of("PENDIENTE", "CONFIRMADO", "EN_PROCESO", "COMPLETADO", "CANCELADO").contains(event.estado())
                && ("pedido.creado".equals(event.eventType()) || "pedido.actualizado".equals(event.eventType()));
    }

    public void build(StreamsBuilder builder) {
        build(builder, INPUT, OUTPUT);
    }

    public void build(StreamsBuilder builder, String input, String output) {
        Serde<PedidoEvent> eventSerde = jsonSerde(PedidoEvent.class);
        Serde<AnalyticsEvent> analyticsSerde = jsonSerde(AnalyticsEvent.class);
        builder.addStateStore(Stores.keyValueStoreBuilder(Stores.persistentKeyValueStore(DEDUP_STORE),
                Serdes.String(), Serdes.String()));
        builder.stream(input, Consumed.with(Serdes.String(), eventSerde))
                .filter((key, event) -> {
                    boolean accepted = valid(event) && event.pedidoId().toString().equals(key);
                    if (!accepted) LOG.warn("Ignoring invalid event or source key on topic {}", input);
                    return accepted;
                })
                // A physical repartition is required before accessing the task-local store.
                .selectKey((key, event) -> event.eventId().toString())
                .repartition(Repartitioned.<String, PedidoEvent>as("eventos-por-id")
                        .withKeySerde(Serdes.String()).withValueSerde(eventSerde))
                .transformValues(() -> new ValueTransformerWithKey<String, PedidoEvent, PedidoEvent>() {
                    private KeyValueStore<String, String> seen;
                    @Override public void init(ProcessorContext context) {
                        seen = context.getStateStore(DEDUP_STORE);
                    }
                    @Override public PedidoEvent transform(String id, PedidoEvent event) {
                        if (seen.get(id) != null) return null;
                        seen.put(id, "1");
                        return event;
                    }
                    @Override public void close() { }
                }, DEDUP_STORE)
                .filter((key, event) -> event != null)
                .groupBy((key, event) -> event.estado(), Grouped.with(Serdes.String(), eventSerde))
                .aggregate(() -> new AnalyticsEvent("", 0, null, null, "", null, null),
                        (estado, event, aggregate) -> new AnalyticsEvent(estado, aggregate.cantidadEventos() + 1,
                                event.eventId(), event.pedidoId(), event.eventType(), event.occurredAt(), event.correlationId()),
                        Materialized.<String, AnalyticsEvent, org.apache.kafka.streams.state.KeyValueStore<org.apache.kafka.common.utils.Bytes, byte[]>>as(STORE)
                                .withKeySerde(Serdes.String()).withValueSerde(analyticsSerde))
                .toStream().to(output, Produced.with(Serdes.String(), analyticsSerde));
    }
}
