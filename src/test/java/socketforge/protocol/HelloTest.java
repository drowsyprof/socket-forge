package socketforge.protocol;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Who gets in, and as whom. */
class HelloTest {
    private static final String PASSWORD = "{'listen':'network','access':'password','password':'swordfish'}";

    @Test void onThisComputerNoSecretIsNeededAndNobodyIsAdminWithoutTheKey() {
        TestServer server = new TestServer("{}");
        JsonObject w = server.hello("{'name':'Ann'}").got("welcome");
        assertFalse(w.get("admin").getAsBoolean());
        assertEquals("Ann", w.getAsJsonObject("player").get("name").getAsString());
        assertNull(w.get("filesToken"));
        assertTrue(server.hello("{'adminKey':'" + TestServer.ADMIN_KEY + "'}").got("welcome").get("admin").getAsBoolean());
        assertNull(Schema.get().server(w), "the welcome is as described");
    }

    @Test void aWrongAdminKeyIsRefusedEvenWhereNoneIsNeeded() {
        var c = new TestServer("{}").hello("{'adminKey':'guess'}");
        assertEquals("notAllowed", c.error());
        assertFalse(c.open());
    }

    @Test void aPasswordServerNeedsIt() {
        TestServer server = new TestServer(PASSWORD);
        var none = server.hello("{}");
        assertEquals("notAllowed", none.error());
        assertFalse(none.open());
        assertNotNull(server.hello("{'password':'swordfish'}").got("welcome").get("filesToken"));
        JsonObject e = server.hello("{'password':'Swordfish'}").got("error");
        assertEquals("notAllowed", e.get("code").getAsString());
        assertEquals(1, e.get("wait").getAsInt());
    }

    @Test void theWaitGrowsWithEachWrongTryAndNeverStopsTheAdmin() {
        TestServer server = new TestServer(PASSWORD);
        for (int wait : new int[]{1, 2, 4, 8, 16, 32, 60, 60}) {
            assertEquals(wait, server.hello("{'password':'guess'}").got("error").get("wait").getAsInt());
            assertEquals("tooManyTries", server.hello("{'password':'swordfish'}").error(), "even the right one has to wait");
            server.now += wait * 1000L;
        }
        server.hello("{'password':'guess'}");
        assertNotNull(server.hello("{'adminKey':'" + TestServer.ADMIN_KEY + "'}").got("welcome"));
    }

    @Test void anOpenServerLetsEveryoneIn() {
        assertNotNull(new TestServer("{'listen':'network','access':'open'}").hello("{}").got("welcome"));
    }

    @Test void theJoinCodeWorksHoweverItIsTypedAndOnlyWhileItIsOn() {
        TestServer server = new TestServer(PASSWORD);
        assertEquals("notAllowed", server.hello("{'code':'0000-0000-0000-0000'}").error());
        server.now += 60_000;
        server.door.peer(true, false);
        String code = server.door.joinCode();
        assertNotNull(server.hello("{'code':'" + code.toLowerCase().replace("-", " ") + "'}").got("welcome"));
        server.door.peer(true, false);
        assertEquals(code, server.door.joinCode());
        server.door.peer(true, true);
        assertNotEquals(code, server.door.joinCode());
        assertEquals("notAllowed", server.hello("{'code':'" + code + "'}").error());
    }

    @Test void aPlayerKeyBringsThePlayerBackButNeverAsAdmin() {
        TestServer server = new TestServer("{}");
        var first = server.hello("{'name':'Ann'}");
        JsonObject w = first.got("welcome");
        first.close();
        String key = w.get("playerKey").getAsString();
        JsonObject again = server.hello("{'playerKey':'" + key + "'}").got("welcome");
        assertEquals(w.get("player"), again.get("player"));
        assertNotEquals(w.get("player"), server.hello("{'playerKey':'unknown'}").got("welcome").get("player"));

        String adminsPlayer = server.hello("{'adminKey':'" + TestServer.ADMIN_KEY + "'}").got("welcome").get("playerKey").getAsString();
        assertFalse(server.hello("{'playerKey':'" + adminsPlayer + "'}").got("welcome").get("admin").getAsBoolean());
    }

    @Test void anotherVersionHearsWhichThisIs() {
        var c = new TestServer("{}").connect().send("{'type':'hello','protocol':20,'ref':1}");
        JsonObject e = c.got("error");
        assertEquals("protocol", e.get("code").getAsString());
        assertEquals(Messages.PROTOCOL, e.get("protocol").getAsInt());
        assertEquals(1, e.get("ref").getAsInt());
    }

    @Test void llmMeansBot() {
        JsonObject p = new TestServer("{}").hello("{'llm':true}").got("welcome").getAsJsonObject("player");
        assertTrue(p.get("bot").getAsBoolean() && p.get("llm").getAsBoolean());
    }

    @Test void aFullServerStillLetsTheAdminIn() {
        TestServer server = new TestServer("{'limits':{'connections':1}}");
        var one = server.hello("{}");
        assertEquals("full", server.hello("{}").error());
        assertNotNull(server.hello("{'adminKey':'" + TestServer.ADMIN_KEY + "'}").got("welcome"));
        one.close();
        assertNotNull(server.hello("{}").got("welcome"));
    }
}
