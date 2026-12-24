package socketforge.drafts;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The people at a draft, with a FakeDraft in place of Forge's cards. */
class DraftTableTest {
    private long now = 1000;
    private FakeDraft packs;

    private DraftTable table(int people, int size) {
        packs = new FakeDraft(people, size);
        DraftTable t = new DraftTable(packs, 60, 120, () -> now);
        t.start();
        return t;
    }

    @Test void aPickPassesThePackOnAtOnce() {
        DraftTable t = table(2, 3);
        assertEquals(Set.of(0, 1), t.changed());
        assertEquals(60, t.view(0).get("seconds").getAsInt());
        assertTrue(t.pick(0, 1, 1, 1));
        assertEquals(List.of(1), packs.picked.get(0));
        assertEquals(2, t.packs(1), "their own pack and seat 0's");
        // The AI's pack has come to seat 0.
        assertEquals(Set.of(0), t.changed());
        assertEquals(2, t.view(0).get("pick").getAsInt());
        assertEquals("20", t.view(0).getAsJsonArray("pack").get(0).getAsJsonObject().get("name").getAsString());
    }

    @Test void aLateOrWrongPickChangesNothing() {
        DraftTable t = table(2, 2);
        assertFalse(t.pick(0, 1, 2, 0), "a later pick");
        assertFalse(t.pick(0, 2, 1, 0), "a later round");
        assertFalse(t.pick(0, 1, 1, 2), "no such card");
        assertTrue(t.pick(0, 1, 1, 0));
        assertFalse(t.pick(0, 1, 1, 0), "the same pick again");
        assertFalse(t.pick(0, 1, 2, 0), "no pack is there yet");
    }

    @Test void theDraftGoesOnToItsLastRound() {
        DraftTable t = table(1, 2);
        assertTrue(t.pick(0, 1, 1, 0) && t.pick(0, 1, 2, 0));
        assertEquals(2, packs.round);
        assertEquals("right", t.view(0).get("pass").getAsString());
        assertEquals(1, t.view(0).get("pick").getAsInt());
        assertTrue(t.pick(0, 2, 1, 0) && t.pick(0, 2, 2, 0));
        assertTrue(t.over() && packs.finished);
        assertFalse(t.pick(0, 2, 3, 0));
    }

    @Test void whenTheTimeRunsOutTheFirstCardIsTaken() {
        DraftTable t = table(2, 2);
        now += 59_000;
        t.tick();
        assertEquals(List.of(), packs.picked.get(0));
        now += 1000;
        t.tick();
        assertEquals(List.of(0), packs.picked.get(0));
        assertEquals(List.of(10), packs.picked.get(1));
        assertEquals(60, t.view(0).get("seconds").getAsInt(), "a new pick has its own time");
    }

    @Test void someoneWhoIsAwayGetsTimeToComeBack() {
        DraftTable t = table(2, 2);
        t.missed(0);
        now += 119_000;
        t.tick();
        assertEquals(List.of(), packs.picked.get(0), "their pick has no limit meanwhile");
        t.back(0);
        assertEquals(60, t.view(0).get("seconds").getAsInt());
        t.missed(0);
        now += 120_000;
        t.tick();
        assertEquals(List.of(0), packs.picked.get(0).subList(0, 1), "cards are taken for them now");
        t.back(0);
        t.changed();
        assertTrue(t.pick(1, packs.round, t.view(1).get("pick").getAsInt(), 0));
        assertEquals(Set.of(0, 1), t.changed(), "seat 0 is asked again");
    }

    @Test void itPlaysOutWhenEveryoneHasLeft() {
        DraftTable t = table(2, 3);
        t.left(0);
        assertFalse(t.over());
        t.left(1);
        assertTrue(t.over());
        assertEquals(4, packs.picked.get(0).size());
    }
}
