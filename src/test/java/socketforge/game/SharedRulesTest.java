package socketforge.game;

import forge.util.MyRandom;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

/** What SharedRules relies on in Forge's random numbers. */
class SharedRulesTest {
    @Test
    void aGamesThreadHasTheStartersRandomNumbersUntilItGetsItsOwn() throws InterruptedException {
        java.util.Random starter = MyRandom.getRandom();
        java.util.Random[] game = new java.util.Random[2];
        Thread t = new Thread(() -> {
            game[0] = MyRandom.getRandom();
            MyRandom.setRandom(new SecureRandom());
            game[1] = MyRandom.getRandom();
        });
        t.start();
        t.join();
        assertSame(starter, game[0], "shared: another game's numbers would count");
        assertNotSame(starter, game[1]);
        assertEquals(starter, MyRandom.getRandom(), "the starter keeps its own");
    }
}
