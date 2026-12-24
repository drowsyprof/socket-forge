package socketforge;

import org.junit.jupiter.api.Test;
import socketforge.protocol.Role;
import socketforge.protocol.Schema;

import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The server handles the messages protocol/ describes: every one, and no others. */
class ProtocolTest {
    @Test void everyDescribedMessageIsHandled() {
        Set<String> handled = new TreeSet<>(Main.unstarted().messages().types());
        handled.add("hello"); // Messages' own
        assertEquals(new TreeSet<>(Schema.get().clientMessages().keySet()), handled);
    }

    @Test void aMessageHasOneHandlerAndTheDescribedRole() {
        var messages = Main.unstarted().messages();
        assertThrows(IllegalStateException.class, () -> messages.on("startSoloGame", Role.ADMIN, r -> { }), "a second handler");
        assertThrows(IllegalStateException.class, () -> messages.on("startSoloGame", Role.PLAYER, r -> { }), "another role");
        assertThrows(IllegalStateException.class, () -> messages.on("nonsense", Role.PLAYER, r -> { }), "not described");
    }
}
