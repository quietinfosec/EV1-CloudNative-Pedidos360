package cl.duoc.pedidos360.kafkaadmin;

import static cl.duoc.pedidos360.kafkaadmin.KafkaAdminController.*;
import static org.springframework.http.HttpStatus.*;

import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.kafka.clients.admin.*;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicCollection;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.Uuid;
import org.apache.kafka.common.config.ConfigResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class KafkaAdminService {
    private static final Logger AUDIT = LoggerFactory.getLogger("kafka.admin.audit");
    private static final int TIMEOUT_MS = 5_000;
    private static final int MAX_PARTITIONS = 64;
    private static final int MAX_REPLICATION = 5;
    private static final String PREFIX = "admin-lab-";
    private static final Pattern TOPIC_NAME = Pattern.compile("[A-Za-z0-9._-]{1,249}");
    private static final Comparator<TopicPartition> PARTITION_ORDER = Comparator.comparing(TopicPartition::topic)
            .thenComparingInt(TopicPartition::partition);
    private static final Set<String> ALLOWED_CONFIGS = Set.of("retention.ms", "retention.bytes", "cleanup.policy");
    private final Admin admin;
    private final String expectedClusterId;
    private final boolean deleteEnabled;

    KafkaAdminService(Admin admin, @Value("${kafka.admin.expected-cluster-id:}") String expectedClusterId,
                      @Value("${kafka.admin.delete-enabled:false}") boolean deleteEnabled) {
        this.admin = admin;
        this.expectedClusterId = expectedClusterId;
        this.deleteEnabled = deleteEnabled;
    }

    Cluster brokers() {
        var result = admin.describeCluster(new DescribeClusterOptions().timeoutMs(TIMEOUT_MS));
        return new Cluster(await(result.clusterId()), nodeId(await(result.controller())), await(result.nodes()).stream()
                .sorted(Comparator.comparingInt(Node::id))
                .map(n -> new Broker(n.id(), n.host(), n.port(), n.rack())).toList());
    }

    List<TopicSummary> topics() {
        return await(admin.listTopics(new ListTopicsOptions().listInternal(true).timeoutMs(TIMEOUT_MS)).listings())
                .stream().sorted(Comparator.comparing(TopicListing::name))
                .map(t -> new TopicSummary(t.name(), topicId(t.topicId()), t.isInternal())).toList();
    }

    Topic topic(String name) {
        var t = describeTopic(name);
        return new Topic(t.name(), topicId(t.topicId()), t.isInternal(), t.partitions().stream()
                .sorted(Comparator.comparingInt(p -> p.partition()))
                .map(p -> new Partition(p.partition(), nodeId(p.leader()), p.replicas().stream().map(Node::id).toList(),
                        p.isr().stream().map(Node::id).toList())).toList());
    }

    Map<String, String> configs(String name) {
        validateTopicName(name);
        var resource = topicResource(name);
        var config = await(admin.describeConfigs(List.of(resource), new DescribeConfigsOptions().timeoutMs(TIMEOUT_MS))
                .values().get(resource));
        Map<String, String> result = new TreeMap<>();
        for (var entry : config.entries()) {
            if (ALLOWED_CONFIGS.contains(entry.name()) && !entry.isSensitive() && entry.value() != null) {
                result.put(entry.name(), entry.value());
            }
        }
        return result;
    }

    List<Offsets> offsets(String name) {
        var partitions = describeTopic(name).partitions().stream().map(p -> new TopicPartition(name, p.partition()))
                .sorted(PARTITION_ORDER).toList();
        var earliest = requestOffsets(partitions, OffsetSpec.earliest());
        var latest = requestOffsets(partitions, OffsetSpec.latest());
        var beginnings = earliest == null ? Map.<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo>of() : await(earliest.all());
        var ends = latest == null ? Map.<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo>of() : await(latest.all());
        return partitions.stream().map(p -> new Offsets(p.partition(), offset(beginnings.get(p)), offset(ends.get(p)))).toList();
    }

    List<GroupSummary> groups() {
        return await(admin.listConsumerGroups(new ListConsumerGroupsOptions().timeoutMs(TIMEOUT_MS)).all()).stream()
                .sorted(Comparator.comparing(ConsumerGroupListing::groupId))
                .map(g -> new GroupSummary(g.groupId(), g.state().map(Object::toString).orElse(null),
                        g.isSimpleConsumerGroup())).toList();
    }

    Group group(String id) {
        var g = describeGroup(id);
        return new Group(g.groupId(), g.state().toString(), nodeId(g.coordinator()), g.partitionAssignor(),
                g.members().stream().sorted(Comparator.comparing(MemberDescription::consumerId))
                        .map(m -> new Member(m.consumerId(), m.clientId(), m.host(), m.assignment().topicPartitions().stream()
                                .sorted(PARTITION_ORDER).map(p -> new Assignment(p.topic(), p.partition())).toList())).toList());
    }

    List<Lag> lag(String id) {
        var group = describeGroup(id);
        var committed = await(admin.listConsumerGroupOffsets(id, new ListConsumerGroupOffsetsOptions().timeoutMs(TIMEOUT_MS))
                .partitionsToOffsetAndMetadata());
        Set<TopicPartition> union = new TreeSet<>(PARTITION_ORDER);
        union.addAll(committed.keySet());
        group.members().forEach(m -> union.addAll(m.assignment().topicPartitions()));
        var latest = requestOffsets(union, OffsetSpec.latest());
        return union.stream().map(p -> {
            OffsetAndMetadata commit = committed.get(p);
            Long committedOffset = commit == null || commit.offset() < 0 ? null : commit.offset();
            Long end;
            try {
                end = offset(await(latest.partitionResult(p)));
            } catch (ResponseStatusException e) {
                if (e.getStatusCode() != NOT_FOUND) throw e;
                end = null; // A committed offset may outlive its topic/partition.
            }
            return new Lag(p.topic(), p.partition(), committedOffset, end,
                    committedOffset == null || end == null ? null : Math.max(0L, end - committedOffset));
        }).toList();
    }

    void create(CreateTopic request) {
        mutate("create", request.name(), () -> {
            bounds("partitions", request.partitions(), 1, MAX_PARTITIONS);
            bounds("replicationFactor", request.replicationFactor(), 1, MAX_REPLICATION);
            var configs = request.configs() == null ? Map.<String, String>of() : validateConfigs(request.configs());
            var topic = new NewTopic(request.name(), request.partitions(), request.replicationFactor().shortValue()).configs(configs);
            await(admin.createTopics(List.of(topic), new CreateTopicsOptions().timeoutMs(TIMEOUT_MS)).all());
        });
    }

    void updateConfigs(String name, Map<String, String> configs) {
        mutate("update-configs", name, () -> {
            var values = validateConfigs(configs);
            if (values.isEmpty()) throw bad("configs must not be empty");
            var operations = values.entrySet().stream()
                    .map(e -> new AlterConfigOp(new ConfigEntry(e.getKey(), e.getValue()), AlterConfigOp.OpType.SET)).toList();
            await(admin.incrementalAlterConfigs(Map.of(topicResource(name), operations),
                    new AlterConfigsOptions().timeoutMs(TIMEOUT_MS)).all());
        });
    }

    void increasePartitions(String name, Integer count) {
        mutate("increase-partitions", name, () -> {
            bounds("partitions", count, 1, MAX_PARTITIONS);
            if (count <= describeTopic(name).partitions().size()) {
                throw bad("partitions must exceed the current partition count");
            }
            await(admin.createPartitions(Map.of(name, NewPartitions.increaseTo(count)),
                    new CreatePartitionsOptions().timeoutMs(TIMEOUT_MS)).all());
        });
    }

    void delete(String name, String confirmation) {
        mutate("delete", name, () -> {
            if (!deleteEnabled) throw new ResponseStatusException(FORBIDDEN, "Topic deletion is disabled");
            if (!name.equals(confirmation)) throw bad("confirm must exactly match the topic name");
            var id = describeTopic(name).topicId();
            if (topicId(id) == null) throw new ResponseStatusException(CONFLICT, "Topic ID is unavailable; deletion refused");
            await(admin.deleteTopics(TopicCollection.ofTopicIds(List.of(id)), new DeleteTopicsOptions().timeoutMs(TIMEOUT_MS)).all());
        });
    }

    private void mutate(String action, String name, Runnable operation) {
        String target = isTopicName(name) ? name : "<invalid>";
        String requestId = UUID.randomUUID().toString();
        AUDIT.info("requestId={} action={} topic={} outcome=attempt", requestId, action, target);
        try {
            validateTopicName(name);
            if (!name.startsWith(PREFIX) || name.length() == PREFIX.length()) {
                throw new ResponseStatusException(FORBIDDEN, "Only admin-lab-* topics may be modified");
            }
            if (expectedClusterId.isBlank()) {
                throw new ResponseStatusException(CONFLICT, "Expected Kafka cluster ID is not configured");
            }
            var actual = await(admin.describeCluster(new DescribeClusterOptions().timeoutMs(TIMEOUT_MS)).clusterId());
            if (!expectedClusterId.equals(actual)) {
                throw new ResponseStatusException(CONFLICT, "Kafka cluster ID does not match");
            }
            operation.run();
            AUDIT.info("requestId={} action={} topic={} outcome=success", requestId, action, target);
        } catch (RuntimeException ex) {
            var failure = ex instanceof org.apache.kafka.common.errors.ApiException ? KafkaAdminAdvice.translate(ex) : ex;
            int status = failure instanceof ResponseStatusException r ? r.getStatusCode().value() : 500;
            AUDIT.warn("requestId={} action={} topic={} outcome={} status={}", requestId, action, target,
                    status >= 500 ? "unconfirmed" : "rejected", status);
            throw failure;
        }
    }

    private TopicDescription describeTopic(String name) {
        validateTopicName(name);
        return await(admin.describeTopics(List.of(name), new DescribeTopicsOptions().timeoutMs(TIMEOUT_MS))
                .topicNameValues().get(name));
    }

    private ConsumerGroupDescription describeGroup(String id) {
        if (id.isBlank() || id.length() > 255 || id.chars().anyMatch(Character::isISOControl)) throw bad("Invalid group ID");
        return await(admin.describeConsumerGroups(List.of(id), new DescribeConsumerGroupsOptions().timeoutMs(TIMEOUT_MS))
                .describedGroups().get(id));
    }

    private ListOffsetsResult requestOffsets(Collection<TopicPartition> partitions, OffsetSpec spec) {
        if (partitions.isEmpty()) return null;
        return admin.listOffsets(partitions.stream().collect(Collectors.toMap(p -> p, p -> spec)),
                new ListOffsetsOptions().timeoutMs(TIMEOUT_MS));
    }

    private static ConfigResource topicResource(String name) { return new ConfigResource(ConfigResource.Type.TOPIC, name); }
    private static Integer nodeId(Node n) { return n == null || n.isEmpty() ? null : n.id(); }
    private static String topicId(Uuid id) { return id == null || Uuid.ZERO_UUID.equals(id) ? null : id.toString(); }
    private static Long offset(ListOffsetsResult.ListOffsetsResultInfo entry) {
        return entry == null || entry.offset() < 0 ? null : entry.offset();
    }

    private static boolean isTopicName(String name) {
        return name != null && TOPIC_NAME.matcher(name).matches() && !name.equals(".") && !name.equals("..");
    }

    private static void validateTopicName(String name) {
        if (!isTopicName(name)) throw bad("Invalid topic name");
    }

    private static void bounds(String field, Integer value, int min, int max) {
        if (value == null || value < min || value > max) throw bad(field + " must be between " + min + " and " + max);
    }

    private static Map<String, String> validateConfigs(Map<String, String> input) {
        if (input == null || input.size() > ALLOWED_CONFIGS.size()) throw bad("Invalid configs map");
        Map<String, String> result = new TreeMap<>();
        input.forEach((key, value) -> {
            if (key == null || !ALLOWED_CONFIGS.contains(key) || value == null) throw bad("Unsupported topic config");
            switch (key) {
                case "retention.ms" -> decimalBounds(value, 1_000, 604_800_000);
                case "retention.bytes" -> decimalBounds(value, 1_048_576, 1_073_741_824);
                case "cleanup.policy" -> {
                    if (!Set.of("delete", "compact", "compact,delete", "delete,compact").contains(value)) {
                        throw bad("Invalid cleanup.policy");
                    }
                }
                default -> throw bad("Unsupported topic config");
            }
            result.put(key, value);
        });
        return result;
    }

    private static void decimalBounds(String value, long min, long max) {
        if (!value.matches("[0-9]{1,10}")) throw bad("Retention config must be a bounded decimal integer");
        long parsed = Long.parseLong(value);
        if (parsed < min || parsed > max) throw bad("Retention config must be between " + min + " and " + max);
    }

    private static ResponseStatusException bad(String message) { return new ResponseStatusException(BAD_REQUEST, message); }

    private static <T> T await(KafkaFuture<T> future) {
        try {
            return future.get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (ExecutionException e) {
            throw KafkaAdminAdvice.translate(e.getCause());
        } catch (TimeoutException e) {
            throw new ResponseStatusException(GATEWAY_TIMEOUT, "Kafka operation timed out");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Kafka operation interrupted");
        }
    }
}
