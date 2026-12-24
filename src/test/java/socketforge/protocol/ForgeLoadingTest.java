package socketforge.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import socketforge.extensions.Extensions;
import socketforge.forge.ForgeLoading;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** People come in while Forge loads, and hear the rest once it has. */
class ForgeLoadingTest {
    private final TestServer server = new TestServer("{}", Extensions.NONE, null, new ForgeLoading());

    private static List<String> refs(TestServer.Client c) {
        return c.got().stream().filter(m -> m.has("ref")).map(m -> m.get("ref").getAsString()).toList();
    }

    @Test void aHelloIsAnsweredAtOnceAndTheRestInOrderOnceForgeHasLoaded() {
        var c = server.hello("{'name':'Ann','ref':0}");
        assertEquals(List.of("0"), refs(c));
        c.send("{'type':'setProfile','name':'Bo','ref':1}").send("{'type':'listLobbies','ref':2}").send("{'type':'setProfile','name':'Cy','ref':3}");
        assertEquals(List.of(), refs(c));
        server.loading.finished();
        // This one comes when the others are allowed but not handled yet.
        c.send("{'type':'listLobbies','ref':4}");
        assertEquals(List.of("1", "2", "3", "4"), refs(c));
        c.send("{'type':'listLobbies','ref':5}");
        assertEquals(List.of("5"), refs(c));
    }

    @Test void aWrongMessageIsRefusedAtOnce() {
        assertEquals("unknownMessage", server.hello("{}").send("{'type':'nonsense'}").error());
    }

    @Test void whatSomeoneAskedWhoLeftSinceIsForgotten() {
        var c = server.hello("{'name':'Ann'}");
        c.send("{'type':'setProfile','name':'Bo'}");
        c.close();
        server.loading.finished();
        c.got();
        assertEquals("Ann", server.players.get("p1").toJson().get("name").getAsString());
    }

    @Test void theWelcomeSaysThatForgeIsLoadingAndReadsNothingOfIt() {
        ForgeLoading loading = new ForgeLoading();
        JsonObject w = new ServerInfo(loading, () -> { throw new AssertionError("Forge isn't there"); }, false, () -> false, new JsonArray(), new JsonArray()).get();
        assertTrue(w.get("loading").getAsBoolean());
        assertNull(w.get("aiProfiles"));
    }
}
