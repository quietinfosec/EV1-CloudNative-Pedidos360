package cl.duoc.lab;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class LoadLabTest {
    private String[] args() { return new String[]{"--bootstrap","localhost:29094","--lab","test1","--topic","lab.load.test","--count","100","--mode","baseline","--csv","out.csv","--markdown","out.md","--delay-ms","1"}; }
    @Test void acceptsLocalAndRejectsUnsafeBootstrap() {
        assertEquals(100, LoadLab.Config.parse(args()).count());
        for (String value : List.of("localhost:9092", "example.com:29094", "localhost:29094,example.com:29094", "[::1]:29094")) {
            String[] a = args(); a[1] = value; assertThrows(IllegalArgumentException.class, () -> LoadLab.Config.parse(a));
        }
    }
    @Test void validatesTopicAndBounds() {
        String[] a = args(); a[5] = "orders"; assertThrows(IllegalArgumentException.class, () -> LoadLab.Config.parse(a));
        a[5] = "lab.load.test"; a[7] = "99"; assertThrows(IllegalArgumentException.class, () -> LoadLab.Config.parse(a));
        a[7] = "100001"; assertThrows(IllegalArgumentException.class, () -> LoadLab.Config.parse(a));
    }
    @Test void optimizedPropertiesAndPercentiles() {
        String[] a = args(); a[9] = "optimized";
        var p = LoadLab.producerProperties(LoadLab.Config.parse(a));
        assertEquals(32768, p.get("batch.size")); assertEquals(20, p.get("linger.ms"));
        assertEquals("snappy", p.get("compression.type")); assertEquals(true, p.get("enable.idempotence")); assertEquals("all", p.get("acks"));
        assertEquals(3.0, LoadLab.percentile(List.of(1_000_000L, 3_000_000L, 2_000_000L), .95));
    }
}
