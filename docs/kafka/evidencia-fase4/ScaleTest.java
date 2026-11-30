import java.util.*;
import java.util.concurrent.*;
import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;

public class ScaleTest {
    public static void main(String[] args) throws Exception {
        int numConsumers = Integer.parseInt(args[0]);
        String topic = args[1];
        String group = args[2];
        long timeoutMs = Long.parseLong(args[3]);

        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, "kafka-load:9092");
        props.put(ConsumerConfig.GROUP_ID_CONFIG, group);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        List<KafkaConsumer<String, String>> consumers = new ArrayList<>();
        List<Future<Map<String, Object>>> futures = new ArrayList<>();
        ExecutorService executor = Executors.newFixedThreadPool(numConsumers);

        for (int i = 0; i < numConsumers; i++) {
            final int idx = i;
            KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props);
            consumers.add(consumer);
            futures.add(executor.submit(() -> {
                try {
                    Map<String, Object> result = new HashMap<>();
                    consumer.subscribe(Collections.singletonList(topic));
                    int count = 0;
                    ConsumerRecords<String, String> records = consumer.poll(Duration.ofMillis(timeoutMs));
                    for (ConsumerRecord<String, String> record : records) {
                        count++;
                    }
                    result.put("consumer", idx);
                    result.put("count", count);
                    result.put("assignments", new ArrayList<>(consumer.assignment()));
                    return result;
                } catch (Exception e) {
                    Map<String, Object> result = new HashMap<>();
                    result.put("consumer", idx);
                    result.put("error", e.getMessage());
                    return result;
                }
            }));
        }

        for (int i = 0; i < futures.size(); i++) {
            try {
                Map<String, Object> r = futures.get(i).get(timeoutMs + 5000, TimeUnit.MILLISECONDS);
                System.out.println("Consumer " + r.get("consumer") + ": messages=" + r.get("count") + " assignments=" + r.get("assignments"));
            } catch (TimeoutException e) {
                System.out.println("Consumer " + i + ": TIMEOUT");
            }
        }

        for (KafkaConsumer<String, String> c : consumers) {
            c.close();
        }
        executor.shutdownNow();
        System.out.println("SCALE_TEST_COMPLETE");
    }
}