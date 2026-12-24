package socketforge.protocol;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Each role can send what protocol/ says, and nothing more. */
class RolesTest {
    @Test void aPlayerCanSendAPlayersMessagesAndNoneOfTheAdmins() {
        TestServer server = new TestServer("{}").handleTheRest();
        var player = server.hello("{}");
        player.got();
        Schema.get().clientMessages().forEach((type, role) -> {
            if (type.equals("hello")) return;
            JsonObject example = Schema.get().examples().get("client." + type).get(0);
            server.handled.clear();
            player.send(example.toString());
            if (role == Role.PLAYER) assertNotEquals("notAllowed", player.error(), type);
            else if (role == Role.LEADER) assertEquals("noLobby", server.hello("{}").send(example.toString()).error(), type);
            else {
                assertEquals("notAllowed", player.error(), type);
                assertEquals(List.of(), server.handled, type);
            }
        });
        assertTrue(player.open());
    }

    @Test void theAdminCanSendEverythingButWhatProgramsSend() {
        TestServer server = new TestServer("{}").handleTheRest();
        var admin = server.hello("{'adminKey':'" + TestServer.ADMIN_KEY + "'}");
        admin.send("{'type':'createLobby'}").got();
        Schema.get().clientMessages().forEach((type, role) -> {
            // AdminMessages answers these, and most name a player (PeopleTest).
            if (List.of("hello", "getSettings", "kick", "ban", "sit").contains(type) || role == Role.EXTENSION) return;
            admin.send(Schema.get().examples().get("client." + type).get(0).toString());
            assertNotEquals("notAllowed", admin.error(), type);
        });
    }

    @Test void nobodyGetsAnywhereBeforeHello() {
        TestServer server = new TestServer("{}").handleTheRest();
        Schema.get().clientMessages().keySet().forEach(type -> {
            if (type.equals("hello")) return;
            var c = server.connect().send(Schema.get().examples().get("client." + type).get(0).toString());
            assertEquals("badMessage", c.error(), type);
        });
        assertEquals(List.of(), server.handled);
    }

    @Test void aWrongMessageIsRefusedWithItsRefAndNeverHandled() {
        TestServer server = new TestServer("{}").handleTheRest();
        var c = server.hello("{}");
        c.got();
        c.send("{'type':'nonsense','ref':7}");
        JsonObject e = c.got("error");
        assertEquals("unknownMessage", e.get("code").getAsString());
        assertEquals(7, e.get("ref").getAsInt());
        c.send("{'type':'answer','id':'one','value':0}");
        e = c.got("error");
        assertEquals("badMessage", e.get("code").getAsString());
        assertTrue(e.get("message").getAsString().contains("`id`"), e.toString());
        for (String text : List.of("[]", "nonsense", "3", "{}", "{'type':null}")) assertEquals("badMessage", c.send(text).error(), text);
        assertEquals(List.of(), server.handled);
    }

    @Test void aRequestWithNothingToAnswerGetsDone() {
        TestServer server = new TestServer("{}").handleTheRest();
        var c = server.hello("{}");
        c.got();
        assertEquals(5, c.send("{'type':'act','action':'ok','ref':5}").got("done").get("ref").getAsInt());
        assertNull(c.send("{'type':'act','action':'ok'}").got("done"), "no ref, no answer");
    }

    @Test void onlyAConnectionThatSendsFasterThanAnyonePlaysIsClosed() {
        TestServer server = new TestServer("{}").handleTheRest();
        var c = server.hello("{}");
        for (int i = 0; i < 200; i++) c.send("{'type':'act','action':'ok'}");
        assertTrue(c.open());
        for (int i = 0; i < 1000; i++) c.send("{'type':'act','action':'ok'}");
        assertEquals("tooFast", c.error());
        assertFalse(c.open());
    }
}
