package cl.duoc.pedidos360.kafkaadmin;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/kafka")
public class KafkaAdminController {
    private final KafkaAdminService kafka;

    public KafkaAdminController(KafkaAdminService kafka) {
        this.kafka = kafka;
    }

    @GetMapping("/brokers")
    public Cluster brokers() { return kafka.brokers(); }

    @GetMapping("/topics")
    public List<TopicSummary> topics() { return kafka.topics(); }

    @GetMapping("/topics/{name}")
    public Topic topic(@PathVariable("name") String name) { return kafka.topic(name); }

    @GetMapping("/topics/{name}/configs")
    public Map<String, String> configs(@PathVariable("name") String name) { return kafka.configs(name); }

    @GetMapping("/topics/{name}/offsets")
    public List<Offsets> offsets(@PathVariable("name") String name) { return kafka.offsets(name); }

    @PostMapping("/topics")
    @ResponseStatus(HttpStatus.CREATED)
    public void create(@Valid @RequestBody CreateTopic request) { kafka.create(request); }

    @PatchMapping("/topics/{name}/configs")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateConfigs(@PathVariable("name") String name, @Valid @RequestBody UpdateConfigs request) {
        kafka.updateConfigs(name, request.configs());
    }

    @PatchMapping("/topics/{name}/partitions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void increasePartitions(@PathVariable("name") String name, @Valid @RequestBody IncreasePartitions request) {
        kafka.increasePartitions(name, request.partitions());
    }

    @DeleteMapping("/topics/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("name") String name,
                       @RequestParam(value = "confirm", required = false) String confirmation) {
        kafka.delete(name, confirmation);
    }

    @GetMapping("/groups")
    public List<GroupSummary> groups() { return kafka.groups(); }

    @GetMapping("/groups/{id}")
    public Group group(@PathVariable("id") String id) { return kafka.group(id); }

    @GetMapping("/groups/{id}/lag")
    public List<Lag> lag(@PathVariable("id") String id) { return kafka.lag(id); }

    public record CreateTopic(@NotBlank String name, @NotNull @Min(1) @Max(64) Integer partitions,
                              @NotNull @Min(1) @Max(5) Integer replicationFactor, Map<String, String> configs) {}
    public record UpdateConfigs(Map<String, String> configs) {}
    public record IncreasePartitions(Integer partitions) {}
    public record Broker(int id, String host, int port, String rack) {}
    public record Cluster(String clusterId, Integer controllerId, List<Broker> brokers) {}
    public record TopicSummary(String name, String topicId, boolean internal) {}
    public record Topic(String name, String topicId, boolean internal, List<Partition> partitions) {}
    public record Partition(int partition, Integer leader, List<Integer> replicas, List<Integer> isr) {
        @com.fasterxml.jackson.annotation.JsonProperty("followers")
        public List<Integer> followers() {
            return leader == null ? List.of() : replicas.stream().filter(id -> !id.equals(leader)).toList();
        }
    }
    public record Offsets(int partition, Long beginningOffset, Long endOffset) {}
    public record GroupSummary(String id, String state, boolean simple) {}
    public record Group(String id, String state, Integer coordinatorId, String partitionAssignor, List<Member> members) {}
    public record Member(String id, String clientId, String host, List<Assignment> assignments) {}
    public record Assignment(String topic, int partition) {}
    public record Lag(String topic, int partition, Long committedOffset, Long endOffset, Long lag) {}
}
