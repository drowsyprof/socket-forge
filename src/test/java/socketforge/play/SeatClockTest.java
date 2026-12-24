package socketforge.play;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class SeatClockTest {
    private final Object first = new Object(), second = new Object();

    @Test
    void eachDecisionHasItsOwnTime() {
        SeatClock c = new SeatClock(new TimeLimits(10, 0));
        assertEquals(10_000, c.left(first, 1, 0));
        assertEquals(4_000, c.left(first, 1, 6_000));
        assertEquals(0, c.left(first, 1, 12_000), "overdue");
        assertEquals(10_000, c.left(second, 1, 12_000));
    }

    @Test
    void aTurnsDecisionsShareTheTurnsTime() {
        SeatClock c = new SeatClock(new TimeLimits(0, 20));
        c.left(first, 1, 0);
        assertNull(c.left(null, 1, 8_000), "nothing to decide");
        assertEquals(12_000, c.left(second, 1, 60_000), "the time between decisions doesn't count");
        assertEquals(0, c.left(second, 1, 80_000));
        assertEquals(20_000, c.left(second, 2, 80_000), "a new turn has its time again");
    }

    @Test
    void theNearerLimitCounts() {
        SeatClock c = new SeatClock(new TimeLimits(15, 20));
        assertEquals(15_000, c.left(first, 1, 0));
        c.left(null, 1, 10_000);
        assertEquals(10_000, c.left(second, 1, 10_000));
    }

    @Test
    void limitsAreReadFromASetup() {
        assertEquals(new TimeLimits(30, 0), TimeLimits.from(JsonParser.parseString("{\"timers\":{\"decision\":30}}").getAsJsonObject()));
        assertFalse(TimeLimits.from(JsonParser.parseString("{}").getAsJsonObject()).any());
    }
}
