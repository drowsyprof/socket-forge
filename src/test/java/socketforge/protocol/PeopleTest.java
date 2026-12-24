package socketforge.protocol;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the admin does with the people here. */
class PeopleTest {
    private final TestServer server = new TestServer("{}");
    private final TestServer.Client admin = server.hello("{'adminKey':'" + TestServer.ADMIN_KEY + "'}");
    private final TestServer.Client ann = server.hello("{'name':'Ann'}");
    private final String key;

    PeopleTest() {
        key = ann.got("welcome").get("playerKey").getAsString();
        admin.got();
    }

    @Test void aSeatIsGivenAndTakenAway() {
        admin.send("{'type':'sit','player':'p2','table':0,'seat':1,'ref':1}");
        JsonObject seated = ann.got("seated");
        assertEquals(0, seated.get("table").getAsInt());
        assertEquals(1, seated.get("seat").getAsInt());
        assertNotNull(admin.got("done"));
        assertTrue(server.tables.session(1).connected());
        admin.send("{'type':'kick','player':'p2'}");
        assertFalse(server.tables.session(1).connected());
        assertEquals("noPlayer", admin.send("{'type':'sit','player':'p9','table':0,'seat':1}").error());
        assertEquals("noGame", admin.send("{'type':'sit','table':9,'seat':1}").error());
    }

    @Test void aKickedPlayerCanComeBackAndABannedOneCannot() {
        admin.send("{'type':'kick','player':'p2'}");
        assertEquals("kicked", ann.error());
        assertFalse(ann.open());
        ann.close();
        var again = server.hello("{'playerKey':'" + key + "'}");
        assertNotNull(again.got("welcome"));
        admin.send("{'type':'ban','player':'p2'}");
        assertEquals("banned", again.error());
        again.close();
        assertEquals("banned", server.hello("{'playerKey':'" + key + "'}").error());
        assertEquals("notAllowed", admin.send("{'type':'kick','player':'p1'}").error(), "the admin");
    }

    @Test void theAdminSeesEveryoneAndNoKeys() {
        admin.send("{'type':'getPlayers','ref':3}");
        JsonObject m = admin.got("players");
        assertEquals(3, m.get("ref").getAsInt());
        assertEquals(2, m.getAsJsonArray("players").size());
        assertFalse(m.toString().contains(key));
        assertNull(Schema.get().server(m));
    }
}
