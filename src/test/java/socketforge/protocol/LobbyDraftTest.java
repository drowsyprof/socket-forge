package socketforge.protocol;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A lobby that drafts, from its start to the game with the drafted decks. */
class LobbyDraftTest {
    private final TestServer server = new TestServer("{}");
    private final TestServer.Client ann = server.hello("{'name':'Ann'}"), ben = server.hello("{'name':'Ben'}");

    /** Ann and Ben draft with one of Forge's AIs between them. */
    private void draft() {
        ann.send("{'type':'createLobby','seats':3,'setup':{'kind':'draft'}}").send("{'type':'changeSeat','seat':1,'for':'ai'}");
        ben.send("{'type':'joinLobby','lobby':'L1'}").send("{'type':'ready','ready':true}");
        ann.got();
        ben.got();
        ann.send("{'type':'startGame'}");
    }

    /** The newest message of a type, which has to be as protocol/ describes it. */
    private static JsonObject newest(TestServer.Client c, String type) {
        JsonObject last = null;
        for (JsonObject m : c.got()) {
            assertNull(Schema.get().server(m), m.toString());
            if (m.get("type").getAsString().equals(type)) last = m;
        }
        assertNotNull(last, type);
        return last;
    }

    private static int number(JsonObject o, String field) { return o.get(field).getAsInt(); }

    /** Has someone take the first card for as long as they are asked. */
    private void pickAll() {
        for (int i = 0; i < 20; i++) for (TestServer.Client c : List.of(ann, ben)) {
            JsonObject m = c.got("draftPack");
            if (m != null && !m.getAsJsonArray("pack").isEmpty())
                c.send("{'type':'pickCard','round':" + m.get("round") + ",'pick':" + m.get("pick") + ",'index':0}");
        }
    }

    @Test void everyoneGetsTheirPacksAndPlaysTheDeckTheyDrafted() {
        draft();
        JsonObject pack = newest(ann, "draftPack");
        assertEquals(1, number(pack, "round"));
        assertEquals(60, number(pack, "seconds"));
        assertEquals("Numbers", pack.get("product").getAsString());
        JsonObject lobby = newest(ben, "lobby");
        assertEquals("playing", lobby.get("state").getAsString());
        assertTrue(lobby.getAsJsonArray("seats").get(2).getAsJsonObject().has("packs"));
        assertEquals("lobbyPlaying", ben.send("{'type':'chooseDeck','deck':'x'}").error());
        assertEquals("noGame", ann.send("{'type':'nextGame'}").error());

        ann.send("{'type':'pickCard','round':1,'pick':1,'index':0,'ref':5}");
        assertNotNull(ann.got("done"));
        assertEquals("latePick", ann.send("{'type':'pickCard','round':1,'pick':1,'index':0}").error());
        assertEquals("latePick", ann.send("{'type':'pickCard','round':1,'pick':9,'index':0}").error());
        ann.send("{'type':'pickCard','round':1,'pick':2,'index':0}").got();
        ben.send("{'type':'pickCard','round':1,'pick':1,'index':0}").send("{'type':'pickCard','round':1,'pick':2,'index':0}").got();
        while (server.games.draft.picked.get(0).size() < 4 || server.games.draft.picked.get(2).size() < 4) {
            server.now += 60_000;
            server.lobbies.tick();
        }
        assertEquals("Ann's draft", newest(ann, "draftedDeck").get("name").getAsString());
        lobby = newest(ben, "lobby");
        assertEquals("setup", lobby.get("state").getAsString());
        assertTrue(lobby.get("drafted").getAsBoolean());
        assertEquals("game", lobby.getAsJsonObject("setup").get("kind").getAsString());
        assertEquals("draft", lobby.getAsJsonObject("setup").get("mode").getAsString());
        assertEquals("Forge's draft", lobby.getAsJsonArray("seats").get(1).getAsJsonObject().getAsJsonObject("deck").get("name").getAsString());

        int mine = server.games.draft.picked.get(2).get(0);
        assertEquals("deckFailed", ben.send("{'type':'chooseDeck','deck':'x'}").error(), "only what they drafted");
        assertEquals("illegalDeck", ben.send("{'type':'chooseDeck','deck':{'name':'b','sections':{'Main':[{'name':'999','count':1}]}}}").error());
        ben.send("{'type':'chooseDeck','deck':{'name':'b','sections':{'Main':[{'name':'" + mine + "','count':1}]}}}");
        assertEquals(1, newest(ben, "draftedDeck").getAsJsonObject("sections").getAsJsonArray("Main").size());
        ben.send("{'type':'ready','ready':true}");
        ann.send("{'type':'startGame'}");
        assertEquals("game-1", newest(ben, "lobby").get("game").getAsString());
        assertEquals(3, server.games.match.getAsJsonArray("seats").size());
    }

    private void draftToTheEnd() {
        draft();
        for (int i = 0; i < 40 && server.lobbies.plays(server.players.get("p1")); i++) { server.now += 60_000; server.lobbies.tick(); }
        ann.got();
        ben.got();
    }

    @Test void whoeverHasFinishedTheirDeckStaysReadyWhenTheLeaderChoosesWhatToPlay() {
        draftToTheEnd();
        ben.send("{'type':'ready','ready':true}");
        ann.send("{'type':'changeLobby','setup':{'kind':'tournament','games':3}}");
        assertTrue(newest(ben, "lobby").getAsJsonArray("players").get(1).getAsJsonObject().get("ready").getAsBoolean());
        ann.send("{'type':'startGame'}");
        assertEquals("playing", newest(ben, "lobby").get("state").getAsString());

        ann.send("{'type':'endGame'}").send("{'type':'changeLobby','setup':{'kind':'draft'}}");
        assertFalse(newest(ben, "lobby").getAsJsonArray("players").get(1).getAsJsonObject().get("ready").getAsBoolean(), "another draft is another question");
    }

    @Test void theLeaderCanHaveTheDecksOfForgesAis() {
        draftToTheEnd();
        JsonObject answer = newest(ann.send("{'type':'draftedDecks'}"), "draftedDecks");
        assertEquals(1, answer.getAsJsonArray("decks").size(), "not the players'");
        JsonObject deck = answer.getAsJsonArray("decks").get(0).getAsJsonObject();
        assertEquals(1, number(deck, "seat"));
        assertEquals(4, deck.getAsJsonObject("sections").getAsJsonArray("Main").size());
        assertNotNull(ben.send("{'type':'draftedDecks'}").error(), "only the leader");

        ben.send("{'type':'ready','ready':true}");
        assertEquals("lobbyPlaying", ann.send("{'type':'startGame'}").send("{'type':'draftedDecks'}").error());
        ann.send("{'type':'endGame'}").send("{'type':'changeLobby','setup':{'mode':'constructed'}}").got();
        assertEquals(0, newest(ann.send("{'type':'draftedDecks'}"), "draftedDecks").getAsJsonArray("decks").size());
    }

    @Test void theDeckOfSomeoneWhoLeavesAfterTheDraftStays() {
        draftToTheEnd();
        ben.send("{'type':'leaveLobby'}");
        JsonObject seat = newest(ann, "lobby").getAsJsonArray("seats").get(2).getAsJsonObject();
        assertEquals("ai", seat.get("for").getAsString());
        assertEquals("Ben's draft", seat.getAsJsonObject("deck").get("name").getAsString());
        assertEquals(2, newest(ann.send("{'type':'draftedDecks'}"), "draftedDecks").getAsJsonArray("decks").size());
    }

    @Test void anotherModeForgetsTheDraft() {
        draft();
        ann.got();
        ben.got();
        for (int i = 0; i < 40 && server.lobbies.plays(server.players.get("p1")); i++) { server.now += 60_000; server.lobbies.tick(); }
        ann.send("{'type':'changeLobby','setup':{'kind':'tournament'}}");
        assertTrue(newest(ann, "lobby").has("drafted"), "a tournament can be played with the decks");
        JsonObject lobby = newest(ann.send("{'type':'changeLobby','setup':{'kind':'game','mode':'constructed'}}"), "lobby");
        assertFalse(lobby.has("drafted"));
        assertFalse(lobby.getAsJsonArray("players").get(0).getAsJsonObject().has("deck"));
        assertFalse(lobby.getAsJsonArray("seats").get(1).getAsJsonObject().has("deck"));
    }

    @Test void someoneWhoComesBackGetsTheirPack() {
        String key = ben.got("welcome").get("playerKey").getAsString();
        draft();
        ben.close();
        server.now += 30_000;
        server.lobbies.tick();
        TestServer.Client again = server.hello("{'playerKey':'" + key + "'}");
        assertEquals(60, number(newest(again, "draftPack"), "seconds"), "with the time of a whole pick");
        again.close();
        server.now += 120_000;
        server.lobbies.tick();
        assertFalse(server.games.draft.picked.get(2).isEmpty(), "cards are taken for them");
    }

    @Test void whoeverLeavesHasTheirSeatPlayedByForge() {
        draft();
        ben.send("{'type':'leaveLobby'}");
        JsonObject seat = newest(ann, "lobby").getAsJsonArray("seats").get(2).getAsJsonObject();
        assertEquals("ai", seat.get("for").getAsString());
        assertFalse(server.games.draft.picked.get(2).isEmpty());
        assertNotNull(ben.send("{'type':'pickCard','round':1,'pick':1,'index':0}").error());
    }

    @Test void leavingWhileThePacksAreMadeDoesntStopTheDraft() {
        server.games.whileReading = () -> ben.send("{'type':'leaveLobby'}");
        draft();
        assertNotNull(newest(ann, "draftPack"));
        assertFalse(server.games.draft.picked.get(2).isEmpty());
    }

    @Test void aloneThereIsNoHurry() {
        ann.send("{'type':'createLobby','setup':{'kind':'draft','draft':{'pool':'Full','pickSeconds':5}}}").send("{'type':'changeSeat','seat':1,'for':'ai'}");
        ann.got();
        ann.send("{'type':'startGame'}");
        assertFalse(newest(ann, "draftPack").has("seconds"));
        assertEquals("setup", newest(ann.send("{'type':'endGame'}"), "lobby").get("state").getAsString());
        assertEquals("noGame", ann.send("{'type':'pickCard','round':1,'pick':1,'index':0}").error());
    }

    @Test void itHasTwoToEightSeatsAndAPlayer() {
        ann.send("{'type':'createLobby','seats':9,'setup':{'kind':'draft'}}");
        for (int i = 1; i < 9; i++) ann.send("{'type':'changeSeat','seat':" + i + ",'for':'ai'}");
        ann.got();
        assertEquals("notReady", ann.send("{'type':'startGame'}").error());
        ann.send("{'type':'changeSeat','seat':8,'for':'closed'}").send("{'type':'changeSeat','seat':0,'for':'ai'}").got();
        assertEquals("notReady", ann.send("{'type':'startGame'}").error());
    }

    @Test void thePicksEndInDecks() {
        draft();
        ann.got();
        ben.got();
        // The packs were read above, so the first pick runs out.
        server.now += 60_000;
        server.lobbies.tick();
        pickAll();
        assertFalse(server.lobbies.plays(server.players.get("p1")));
        for (List<Integer> p : server.games.draft.picked) assertEquals(4, p.size());
    }
}
