package socketforge.settings;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PerThreadMapTest {
    @Test
    void eachThreadReadsItsOwnValueWhateverTheOthersPut() throws InterruptedException {
        Map<String, String> shared = new HashMap<>(Map.of("undo", "Free", "name", "Ann"));
        PerThreadMap<String, String> prefs = new PerThreadMap<>(shared);
        CountDownLatch other = new CountDownLatch(1);
        AtomicReference<String> read = new AtomicReference<>();
        Thread game = new Thread(() -> {
            prefs.putHere("undo", "Single step");
            try { other.await(); } catch (InterruptedException e) { return; }
            read.set(prefs.get("undo") + ", " + prefs.get("name"));
        });
        game.start();
        prefs.putHere("undo", "Off");
        other.countDown();
        game.join();
        assertEquals("Single step, Ann", read.get());
        assertEquals("Off", prefs.get("undo"));
        assertEquals("Free", shared.get("undo"), "the shared value stays");
    }

    @Test
    void changesAreToTheSharedValues() throws InterruptedException {
        PerThreadMap<String, String> prefs = new PerThreadMap<>(new HashMap<>());
        prefs.put("undo", "Off");
        AtomicReference<String> read = new AtomicReference<>();
        Thread game = new Thread(() -> read.set(prefs.get("undo")));
        game.start();
        game.join();
        assertEquals("Off", read.get());
    }
}
