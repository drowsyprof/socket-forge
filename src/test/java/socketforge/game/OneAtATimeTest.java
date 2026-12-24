package socketforge.game;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OneAtATimeTest {
    private final AtomicReference<String> shared = new AtomicReference<>();
    private final OneAtATime<String> turns = new OneAtATime<>(shared::set, 100);

    private long millis(Runnable r) {
        long from = System.nanoTime();
        r.run();
        return (System.nanoTime() - from) / 1_000_000;
    }

    @Test
    void anotherValueWaitsForAKeptOne() {
        turns.put("a", true);
        assertTrue(millis(() -> turns.put("b", false)) >= 90);
        assertEquals("b", shared.get());
    }

    @Test
    void theSameValueNeverWaitsAndNeitherDoesAnyAfterOneThatIsNotKept() {
        turns.put("a", true);
        assertTrue(millis(() -> turns.put("a", true)) < 90);
        OneAtATime<String> free = new OneAtATime<>(shared::set, 10_000);
        free.put("a", false);
        assertTrue(millis(() -> free.put("b", false)) < 5_000);
    }

    @Test
    void whoeverKeepsAValueReadsItBack() throws InterruptedException {
        AtomicInteger wrong = new AtomicInteger();
        Thread[] games = new Thread[4];
        for (int i = 0; i < games.length; i++) {
            String mine = "rules " + i;
            games[i] = new Thread(() -> {
                for (int n = 0; n < 5; n++) {
                    turns.put(mine, true);
                    try { Thread.sleep(2); } catch (InterruptedException e) { return; }
                    if (!mine.equals(shared.get())) wrong.incrementAndGet();
                }
            });
        }
        for (Thread g : games) g.start();
        for (Thread g : games) g.join();
        assertEquals(0, wrong.get());
    }
}
