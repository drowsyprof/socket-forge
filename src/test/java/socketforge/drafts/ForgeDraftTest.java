package socketforge.drafts;

import forge.deck.Deck;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ForgeDraftTest {
    @Test void picksThatForgeCantBuildADeckOfLeaveAnEmptyOne() {
        Deck built = new Deck("Ann's draft");
        assertSame(built, ForgeDraft.builtOrEmpty("Ann's draft", () -> built));
        Deck empty = ForgeDraft.builtOrEmpty("Ben's draft", () -> { throw new RuntimeException("Add Lands to empty deck list!"); });
        assertEquals("Ben's draft", empty.getName());
        assertTrue(empty.getMain().isEmpty());
    }
}
