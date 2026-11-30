import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.*;
import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.clients.producer.*;
import org.apache.kafka.common.*;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.common.serialization.StringDeserializer;

class KafkaRebalance {
    final String name = "demo-rebalance-" + UUID.randomUUID();
    final Map<String, KafkaConsumer<String,String>> clients = new LinkedHashMap<>();
    final Set<String> produced = new TreeSet<>(), consumed = new TreeSet<>();
    final Map<String,Object> config = Map.of("bootstrap.servers", "127.0.0.1:29094", "default.api.timeout.ms", 10000, "request.timeout.ms", 8000);

    void start(String id) {
        var props = new HashMap<>(config);
        props.putAll(Map.of("group.id", name, "client.id", id, "auto.offset.reset", "earliest",
            "enable.auto.commit", false, "partition.assignment.strategy", RangeAssignor.class.getName(),
            "session.timeout.ms", 10000, "heartbeat.interval.ms", 2000));
        var consumer = new KafkaConsumer<>(props, new StringDeserializer(), new StringDeserializer());
        clients.put(id, consumer);
        consumer.subscribe(List.of(name));
    }

    void pump() {
        for (var c : clients.values()) {
            var records = c.poll(Duration.ofMillis(150));
            for (var r : records) {
                String entry = r.partition() + ":" + r.offset() + ":" + r.value();
                check(produced.contains(entry) && consumed.add(entry), "unexpected or duplicate " + entry);
                System.out.println("consumed " + entry);
            }
            if (!records.isEmpty()) c.commitSync();
        }
    }

    static void check(boolean pass, String message) {
        if (!pass) throw new IllegalStateException(message);
    }

    void snapshot(Admin admin, String stage, int committed, int end) throws Exception {
        var g = admin.describeConsumerGroups(List.of(name)).all().get().get(name);
        check(g.state() == ConsumerGroupState.STABLE && g.members().size() == clients.size(), "group not stable");
        var union = new HashSet<TopicPartition>();
        var sizes = new ArrayList<Integer>();
        System.out.println(Instant.now() + " " + stage);
        for (var m : g.members()) {
            var parts = m.assignment().topicPartitions();
            check(clients.containsKey(m.clientId()), "foreign member");
            for (var p : parts) check(p.topic().equals(name) && union.add(p), "unexpected assignment");
            sizes.add(parts.size());
            System.out.println(m.clientId() + " " + m.consumerId() + " " + parts);
        }
        Collections.sort(sizes);
        check(sizes.equals(clients.size() == 3 ? List.of(1,1,1) : List.of(1,2)), "wrong distribution");
        var offsets = admin.listConsumerGroupOffsets(name).partitionsToOffsetAndMetadata().get();
        var ends = admin.listOffsets(Map.of(new TopicPartition(name,0),OffsetSpec.latest(),
            new TopicPartition(name,1),OffsetSpec.latest(),new TopicPartition(name,2),OffsetSpec.latest())).all().get();
        for (int i=0;i<3;i++) {
            var p = new TopicPartition(name,i);
            long actual = offsets.containsKey(p) ? offsets.get(p).offset() : -1;
            long latest = ends.get(p).offset();
            System.out.printf("p%d committed=%s end=%d lag=%s%n", i, actual < 0 ? "unset" : actual,
                latest, actual < 0 ? "unset" : latest-actual);
            check(actual == committed && latest == end, "unexpected offsets");
        }
    }

    void await(Admin admin) throws Exception {
        long deadline = System.nanoTime()+TimeUnit.SECONDS.toNanos(40);
        while (System.nanoTime()<deadline) {
            pump();
            var g = admin.describeConsumerGroups(List.of(name)).all().get().get(name);
            if (g.state() == ConsumerGroupState.STABLE && g.members().size()==clients.size()
                && consumed.equals(produced)) return;
        }
        throw new IllegalStateException("group or consumption timeout");
    }

    void publish(KafkaProducer<String,String> producer, String batch) throws Exception {
        for (int p=0;p<3;p++) for (int i=0;i<2;i++) {
            String value = batch+"-"+p+"-"+i;
            var m = producer.send(new ProducerRecord<>(name,p,value,value)).get(10,TimeUnit.SECONDS);
            String entry = p+":"+m.offset()+":"+value;
            produced.add(entry);
            System.out.println("produced " + entry);
        }
    }

    void run() throws Exception {
        try (Admin admin = Admin.create(config);
             var producer = new KafkaProducer<String,String>(config,new StringSerializer(),new StringSerializer())) {
            var cluster = admin.describeCluster();
            check(cluster.nodes().get().size()==1 && cluster.nodes().get().iterator().next().port()==29094,
                "not the expected load lab listener");
            System.out.println(Instant.now()+" cluster="+cluster.clusterId().get()+" nodes="+cluster.nodes().get()+" topic/group="+name);
            admin.createTopics(List.of(new NewTopic(name,3,(short)1))).all().get();
            try {
                var partitions = admin.describeTopics(List.of(name)).allTopicNames().get().get(name).partitions();
                check(partitions.size()==3 && partitions.stream().allMatch(p -> p.replicas().size()==1 && p.isr().size()==1), "metadata mismatch");
                System.out.println(partitions);
                start("c1"); start("c2"); start("c3");
                await(admin); snapshot(admin,"initial",-1,0);
                publish(producer,"A"); await(admin); snapshot(admin,"three-drained",2,2);
                System.out.println(Instant.now()+" closing c3");
                clients.remove("c3").close(Duration.ofSeconds(5));
                await(admin); snapshot(admin,"two-stable",2,2);
                publish(producer,"B"); snapshot(admin,"two-backlog",2,4);
                await(admin); snapshot(admin,"two-drained",4,4);
                start("c3"); await(admin); snapshot(admin,"three-restored",4,4);
                check(produced.size()==12 && produced.equals(consumed), "record audit mismatch");
                System.out.println("verified produced=12 consumed=12 duplicates=0");
            } finally {
                for (var c : clients.values()) c.close(Duration.ofSeconds(5));
                admin.deleteConsumerGroups(List.of(name)).all().get();
                admin.deleteTopics(List.of(name)).all().get();
                System.out.println("cleanup accepted for exclusive topic/group " + name);
            }
        }
    }

    public static void main(String[] args) throws Exception { new KafkaRebalance().run(); }
}
