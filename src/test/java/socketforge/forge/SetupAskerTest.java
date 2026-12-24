package socketforge.forge;

import com.google.gson.JsonPrimitive;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SetupAskerTest {
    @Test
    void onlyAPacketSetupTreatsBoosterQuestionsAsPackets() {
        assertTrue(SetupAsker.packetChoice(true, "Choose booster 1"));
        assertFalse(SetupAsker.packetChoice(false, "Peek at a booster pack with Whispergear Sneak?"), "a draft's question");
        assertFalse(SetupAsker.packetChoice(true, "Choose Block"));
        assertFalse(SetupAsker.packetChoice(true, null));
    }

    @Test
    void forgesRevealAsksForNoneOfTheItems() {
        assertTrue(SetupAsker.isReveal(-1, -1));
        assertFalse(SetupAsker.isReveal(1, 1));
        assertFalse(SetupAsker.isReveal(0, 1));
    }

    @Test
    void theDefaultTextIsForgesOwnAndCancelsWithoutOne() {
        JsonPrimitive byDefault = new JsonPrimitive("default");
        assertEquals("Conquest 1", SetupAsker.text(byDefault, "Conquest 1"));
        assertNull(SetupAsker.text(byDefault, ""));
        assertNull(SetupAsker.text(byDefault, null));
        assertEquals("Mine", SetupAsker.text(new JsonPrimitive(" Mine "), "Conquest 1"));
    }
}
