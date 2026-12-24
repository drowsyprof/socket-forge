package socketforge.play;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The presses the host drops when the prompt they name has gone. */
class PressesTest {
    @Test
    void passingTheTurnNamesItsPrompt() {
        // A late "pass until end of turn" on the next turn's prompt would give that turn away.
        assertTrue(PlayerActions.PRESSES.contains("passUntilEndOfTurn"));
        assertTrue(PlayerActions.PRESSES.contains("ok"));
        assertTrue(PlayerActions.PRESSES.contains("cancel"));
        assertFalse(PlayerActions.PRESSES.contains("card"));
    }
}
