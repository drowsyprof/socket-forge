package socketforge.sims;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SimPlanTest {
    @Test
    void defaults() {
        SimPlan.Options o = SimPlan.parse(new String[]{"decks/"}, 8);
        assertEquals("constructed", o.mode());
        assertNull(o.life());
        assertEquals(10, o.games());
        assertEquals(7, o.threads(), "the processors less one");
        assertEquals(120, o.timeout());
        assertEquals(List.of("decks/"), o.decks());
        assertEquals(1, SimPlan.parse(new String[]{"d"}, 1).threads(), "at least one");
    }

    @Test
    void options() {
        SimPlan.Options o = SimPlan.parse(new String[]{"--mode", "commander", "a.dck", "--life", "30", "--games", "50", "--threads", "4", "--timeout", "60", "b.dck"}, 8);
        assertEquals("commander", o.mode());
        assertEquals(30, o.life());
        assertEquals(50, o.games());
        assertEquals(4, o.threads());
        assertEquals(60, o.timeout());
        assertEquals(List.of("a.dck", "b.dck"), o.decks());
    }

    @Test
    void refusesWhatIsWrong() {
        assertThrows(IllegalArgumentException.class, () -> SimPlan.parse(new String[]{}, 8), "no decks");
        assertThrows(IllegalArgumentException.class, () -> SimPlan.parse(new String[]{"--games", "0", "d"}, 8));
        assertThrows(IllegalArgumentException.class, () -> SimPlan.parse(new String[]{"--games", "x", "d"}, 8));
        assertThrows(IllegalArgumentException.class, () -> SimPlan.parse(new String[]{"d", "--games"}, 8), "a value missing");
        assertThrows(IllegalArgumentException.class, () -> SimPlan.parse(new String[]{"--seed", "1", "d"}, 8));
        assertThrows(IllegalArgumentException.class, () -> SimPlan.parse(new String[]{"--mode", "chess", "d"}, 8));
    }

    @Test
    void modesPlayAsAStartsModeDoes() {
        assertNull(SimPlan.gameType("constructed"));
        assertNull(SimPlan.gameType("pauper"), "a constructed format plays as Constructed");
        assertEquals("Commander", SimPlan.gameType("commander"));
        assertEquals("Commander", SimPlan.gameType("predh"));
        assertEquals("Brawl", SimPlan.gameType("brawl"));
        assertEquals("Oathbreaker", SimPlan.gameType("oathbreaker"));
        assertEquals("DuelCommander", SimPlan.gameType("duelcommander"));
    }

    @Test
    void everyPairPlaysItsGamesInBothSeats() {
        List<SimPlan.Game> plan = SimPlan.roundRobin(4, 3);
        assertEquals(6 * 3, plan.size());
        Map<String, Integer> pairs = new HashMap<>();
        Map<Integer, Integer> firstSeats = new HashMap<>();
        for (SimPlan.Game g : plan) {
            int lo = Math.min(g.a(), g.b()), hi = Math.max(g.a(), g.b());
            pairs.merge(lo + "-" + hi, 1, Integer::sum);
            firstSeats.merge(g.a(), 1, Integer::sum);
        }
        assertEquals(6, pairs.size());
        pairs.values().forEach(n -> assertEquals(3, n));
        assertEquals(List.of(new SimPlan.Game(0, 1), new SimPlan.Game(0, 2)), plan.subList(0, 2), "round one first");
        assertEquals(new SimPlan.Game(1, 0), plan.get(6), "seats swap in round two");
        assertEquals(List.of(), SimPlan.roundRobin(1, 5), "one deck has no pair");
    }
}
