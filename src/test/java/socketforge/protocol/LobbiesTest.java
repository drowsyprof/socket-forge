package socketforge.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Lobbies from the first message to the game and after it, with games that only pretend to be played. */
class LobbiesTest {
    private final TestServer server = new TestServer("{}");
    private final TestServer.Client ann = server.hello("{'name':'Ann'}"), ben = server.hello("{'name':'Ben'}");
    private static final long MINUTE = 60_000;

    /** Ann (p1) leads and Ben (p2) has joined. */
    private void meet(String fields) {
        ann.send("{'type':'createLobby'" + fields + "}");
        ben.send("{'type':'joinLobby','lobby':'L1'}");
        ann.got();
        assertNotNull(ben.got("lobby"));
    }

    private void meet() { meet(""); }

    private void readyUp() {
        ann.send("{'type':'chooseDeck','deck':'a'}");
        ben.send("{'type':'chooseDeck','deck':'b'}").send("{'type':'ready','ready':true}");
    }

    private void play(String setup) {
        meet(setup);
        readyUp();
        assertEquals("playing", state(ann.send("{'type':'startGame'}")));
        ben.got();
    }

    /** What a client's newest `lobby` says, which has to be as protocol/ describes it. */
    private static JsonObject lobby(TestServer.Client c) {
        JsonObject last = null;
        for (JsonObject m : c.got()) {
            assertNull(Schema.get().server(m), m.toString());
            if (m.get("type").getAsString().equals("lobby")) last = m;
        }
        return last;
    }

    private static String state(TestServer.Client c) { return lobby(c).get("state").getAsString(); }

    private static JsonObject seat(JsonObject lobby, int i) { return lobby.getAsJsonArray("seats").get(i).getAsJsonObject(); }

    private static JsonObject player(JsonObject lobby, int i) { return lobby.getAsJsonArray("players").get(i).getAsJsonObject(); }

    private static JsonArray list(JsonObject lobbies) { return lobbies.getAsJsonArray("lobbies"); }

    private TestServer.Client admin() { return server.hello("{'name':'Ada','adminKey':'" + TestServer.ADMIN_KEY + "'}"); }

    // ---------- Joining ----------

    @Test void twoPlayersMeetAndStart() {
        assertEquals(0, list(ben.got("lobbies")).size());
        JsonObject l = lobby(ann.send("{'type':'createLobby','name':' Friday ','ref':1}"));
        assertEquals("Friday", l.get("name").getAsString());
        assertEquals("p1", l.get("leader").getAsString());
        JsonObject listed = list(ben.got("lobbies")).get(0).getAsJsonObject();
        assertEquals(1, listed.get("free").getAsInt());
        l = ben.send("{'type':'joinLobby','lobby':'L1','ref':2}").got("lobby");
        assertEquals(2, l.get("ref").getAsInt());
        assertEquals("p2", seat(l, 1).get("player").getAsString());
        readyUp();
        l = lobby(ann);
        assertEquals("b", player(l, 1).getAsJsonObject("deck").get("name").getAsString());
        assertTrue(player(l, 1).get("ready").getAsBoolean());
        assertFalse(player(l, 0).get("ready").getAsBoolean());

        ann.send("{'type':'startGame','ref':3}");
        List<JsonObject> got = ann.got();
        assertEquals(3, got.get(got.size() - 1).get("ref").getAsInt());
        assertEquals("game-1", lobby(ben).get("game").getAsString());
        assertEquals("['Ann','Ben']".replace('\'', '"'), names());
        assertEquals("a", server.games.match.getAsJsonArray("seats").get(0).getAsJsonObject().get("deck").getAsString());
        server.games.over(false);
        l = lobby(ben);
        assertEquals("setup", l.get("state").getAsString());
        assertFalse(player(l, 1).get("ready").getAsBoolean(), "asked again for the next game");
        assertNotNull(player(l, 1).get("deck"), "but the deck stays");
    }

    private String names() {
        JsonArray a = new JsonArray();
        server.games.match.getAsJsonArray("seats").forEach(s -> a.add(s.getAsJsonObject().get("name")));
        return a.toString();
    }

    @Test void everyoneSitsAtTheMatchsTable() {
        play("");
        assertEquals(1, server.players.get("p1").at.table.id);
        assertEquals(0, server.players.get("p1").at.seat);
        assertEquals(1, server.players.get("p2").at.seat);
        server.games.over(false);
        readyUp();
        ann.send("{'type':'takeSeat','seat':null}").send("{'type':'takeSeat','seat':0}").send("{'type':'startGame'}");
        assertEquals(2, server.players.get("p1").at.table.id, "each match has a new table");
        assertNull(server.tables.get(1), "and the last one's is closed");
    }

    @Test void anInviteOnlyLobbyNeedsItsCode() {
        String code = lobby(ann.send("{'type':'createLobby','open':false}")).get("code").getAsString();
        ben.got();
        assertEquals("noLobby", ben.send("{'type':'joinLobby','lobby':'L1'}").error());
        assertEquals("noLobby", ben.send("{'type':'joinLobby','code':'AAAA-AAAA'}").error());
        assertEquals("noLobby", ben.send("{'type':'joinLobby'}").error());
        assertEquals(0, list(ben.send("{'type':'listLobbies'}").got("lobbies")).size());
        assertNotNull(lobby(ben.send("{'type':'joinLobby','code':'" + code.toLowerCase().replace('-', ' ') + "'}")));
        TestServer.Client admin = admin();
        assertEquals(1, list(admin.got("lobbies")).size(), "the admin sees it");
    }

    @Test void someoneIsInOneLobbyAndAFullOneIsFull() {
        meet();
        assertEquals("inLobby", ann.send("{'type':'createLobby'}").error());
        assertEquals("inLobby", ann.send("{'type':'joinLobby','lobby':'L1'}").error());
        TestServer.Client cat = server.hello("{'name':'Cat'}");
        assertEquals("lobbyFull", cat.send("{'type':'joinLobby','lobby':'L1'}").error());
        assertEquals("noLobby", cat.send("{'type':'chat','text':'hi'}").error());
        assertEquals("noLobby", cat.send("{'type':'startGame'}").error());
    }

    @Test void aLobbyCanKeepOutBotsOrOnlyLlms() {
        ann.send("{'type':'createLobby','seats':4,'allow':{'llms':false}}");
        assertNotNull(server.hello("{'bot':true}").send("{'type':'joinLobby','lobby':'L1'}").got("lobby"));
        TestServer.Client llm = server.hello("{'llm':true}");
        assertEquals("notWelcome", llm.send("{'type':'joinLobby','lobby':'L1'}").error());
        ann.send("{'type':'changeLobby','allow':{'bots':false,'llms':true}}");
        assertEquals("notWelcome", llm.send("{'type':'joinLobby','lobby':'L1'}").error(), "an LLM is a Bot");
    }

    @Test void theServerLimitsWhatItRuns() {
        TestServer small = new TestServer("{'limits':{'lobbies':1,'games':1,'aiPlayers':1}}");
        TestServer.Client a = small.hello("{}"), b = small.hello("{}");
        a.send("{'type':'createLobby'}").send("{'type':'changeSeat','seat':1,'for':'ai'}").send("{'type':'chooseDeck','deck':'a'}");
        assertEquals("tooManyLobbies", b.send("{'type':'createLobby'}").error());
        a.send("{'type':'changeSeat','seat':0,'for':'ai'}").got();
        assertEquals("tooManyAis", a.send("{'type':'startGame'}").error());
        TestServer closed = new TestServer("{'playersCanCreateLobbies':false}");
        TestServer.Client c = closed.hello("{}");
        assertFalse(c.got("welcome").get("canCreateLobbies").getAsBoolean());
        assertEquals("notAllowed", c.send("{'type':'createLobby'}").error());
        TestServer.Client admin = closed.hello("{'adminKey':'" + TestServer.ADMIN_KEY + "'}");
        assertNotNull(admin.send("{'type':'createLobby'}").got("lobby"));
    }

    // ---------- Seats, decks and the setup ----------

    @Test void aGameStartsOnlyWhenNothingIsMissing() {
        ann.send("{'type':'createLobby','seats':3}").got();
        assertEquals("notReady", ann.send("{'type':'ready','ready':true}").error(), "no deck");
        ann.send("{'type':'chooseDeck','deck':'a'}");
        assertEquals("notReady", ann.send("{'type':'startGame'}").error(), "a free seat");
        ben.send("{'type':'joinLobby','lobby':'L1'}");
        ann.send("{'type':'changeSeat','seat':2,'for':'closed'}").got();
        assertEquals("notReady", ann.send("{'type':'startGame'}").error(), "Ben has no deck");
        ben.send("{'type':'chooseDeck','deck':'b'}");
        assertEquals("notReady", ann.send("{'type':'startGame'}").error(), "Ben isn't ready");
        ben.send("{'type':'ready','ready':true}");
        assertEquals("playing", state(ann.send("{'type':'startGame'}")));
        assertEquals(2, server.games.match.getAsJsonArray("seats").size());
    }

    @Test void closedSeatsAreLeftOutOfTheGame() {
        ann.send("{'type':'createLobby','seats':4,'setup':{'variants':['archenemy'],'archenemy':3}}");
        ben.send("{'type':'joinLobby','lobby':'L1'}").send("{'type':'takeSeat','seat':3}");
        ann.send("{'type':'changeSeat','seat':1,'for':'closed'}").send("{'type':'changeSeat','seat':2,'for':'ai','team':2,'name':'Al'}");
        readyUp();
        JsonObject l = lobby(ann.send("{'type':'startGame'}"));
        assertEquals(2, seat(l, 3).get("gameSeat").getAsInt());
        assertFalse(seat(l, 1).has("gameSeat"));
        assertEquals(2, server.games.match.get("archenemy").getAsInt());
        assertEquals("[100,2,102]", server.games.match.get("teams").toString());
        assertEquals(2, server.players.get("p2").at.seat);
    }

    @Test void twoPlayersWithOneNameGetTwoInTheGame() {
        ben.send("{'type':'setProfile','name':'Ann'}");
        play("");
        assertEquals("[\"Ann\",\"Ann 2\"]", names());
    }

    @Test void theLeaderChangesTheSetupAndNobodyElseDoes() {
        meet();
        readyUp();
        assertEquals("notAllowed", ben.send("{'type':'changeLobby','name':'Mine'}").error());
        JsonObject l = lobby(ann.send("{'type':'changeLobby','setup':{'mode':'commander','rules':{'undo':'Off'}}}"));
        assertEquals("commander", l.getAsJsonObject("setup").get("mode").getAsString());
        assertEquals(1, l.getAsJsonObject("setup").get("games").getAsInt(), "what is left out stays");
        assertEquals("London", l.getAsJsonObject("setup").getAsJsonObject("rules").get("mulligan").getAsString());
        assertFalse(player(l, 1).get("ready").getAsBoolean(), "ready was for the old setup");
        assertEquals("setupFailed", ann.send("{'type':'changeLobby','name':'New','setup':{'mode':'nonsense'}}").error());
        assertEquals("Ann's lobby", lobby(ann.send("{'type':'changeLobby'}")).get("name").getAsString(), "a refused message changes nothing");
        ann.send("{'type':'changeLobby','leader':'p2'}");
        assertEquals("notAllowed", ann.send("{'type':'changeLobby','name':'Mine'}").error());
        assertEquals("p2", lobby(ben).get("leader").getAsString());
    }

    @Test void seatsAreTakenSwappedAndClosed() {
        meet();
        assertEquals("seatTaken", ann.send("{'type':'takeSeat','seat':1}").error());
        assertEquals("badMessage", ann.send("{'type':'takeSeat','seat':5}").error());
        JsonObject l = lobby(ann.send("{'type':'changeSeat','seat':1,'player':'p1'}"));
        assertEquals("p1", seat(l, 1).get("player").getAsString());
        assertEquals("p2", seat(l, 0).get("player").getAsString(), "they change places");
        l = lobby(ann.send("{'type':'changeLobby','seats':3}").send("{'type':'changeSeat','seat':0,'for':'ai','deck':'d'}"));
        assertFalse(seat(l, 0).has("player"));
        assertEquals(2, l.getAsJsonArray("players").size(), "Ben is still here");
        assertEquals("seatTaken", ben.send("{'type':'takeSeat','seat':0}").error());
        assertEquals("p2", seat(lobby(ben.send("{'type':'takeSeat','seat':2}")), 2).get("player").getAsString());
        assertEquals("badMessage", ann.send("{'type':'changeSeat','seat':1,'deck':'d'}").error(), "players choose their own");
    }

    @Test void decksAreCheckedAndTheAdminsAreTheirs() {
        meet();
        assertEquals("illegalDeck", ben.send("{'type':'chooseDeck','deck':'illegal'}").error());
        assertEquals("deckFailed", ben.send("{'type':'chooseDeck','deck':'mine:x'}").error());
        assertEquals("deckFailed", ann.send("{'type':'changeSeat','seat':0,'for':'ai','deck':'mine:x'}").error());
        TestServer sharing = new TestServer("{'shareSavedDecks':true}");
        TestServer.Client c = sharing.hello("{}").send("{'type':'createLobby'}").send("{'type':'chooseDeck','deck':'mine:x','ref':1}");
        assertNotNull(c.got("done"));
    }

    // ---------- During and after a game ----------

    @Test void aMatchGoesOnWithTheSameSeats() {
        play(",'setup':{'games':3}");
        server.games.over(true);
        assertEquals("between", state(ben));
        assertEquals("lobbyPlaying", ben.send("{'type':'chooseDeck','deck':'c'}").error());
        assertEquals("notAllowed", ben.send("{'type':'nextGame'}").error());
        JsonObject l = lobby(ann.send("{'type':'nextGame'}"));
        assertEquals("playing", l.get("state").getAsString());
        assertEquals("game-2", l.get("game").getAsString());
        server.games.over(true);
        assertEquals("setup", state(ann.send("{'type':'endGame'}")), "which ends the match");
        assertEquals("noGame", ann.send("{'type':'nextGame'}").error());
        assertEquals("noGame", ann.send("{'type':'endGame'}").error());
    }

    @Test void whoeverLeavesAGameConcedes() {
        play(",'setup':{'games':3}");
        ben.send("{'type':'leaveLobby','ref':1}");
        List<String> types = ben.got().stream().map(m -> m.get("type").getAsString()).toList();
        assertTrue(types.containsAll(List.of("leftLobby", "lobbies", "seated", "done")), types.toString());
        assertEquals(List.of("concede 1"), server.games.done);
        assertNull(server.players.get("p2").at);
        server.games.over(true);
        assertEquals("setup", state(ann), "a match needs everyone who started it");
        assertNotNull(ben.send("{'type':'joinLobby','lobby':'L1'}").got("lobby"));
    }

    @Test void theLeaderGivesASeatToForgesAi() {
        play("");
        assertEquals("lobbyPlaying", ann.send("{'type':'changeSeat','seat':1,'for':'closed'}").error());
        JsonObject l = lobby(ann.send("{'type':'changeSeat','seat':1,'for':'ai'}"));
        assertEquals(List.of("ai 1"), server.games.done);
        assertEquals("ai", seat(l, 1).get("for").getAsString());
        ben.send("{'type':'leaveLobby'}");
        assertEquals(List.of("ai 1"), server.games.done, "there is nothing left to concede");
        server.games.over(false);
        assertEquals("player", seat(lobby(ann), 1).get("for").getAsString(), "a free seat again");
    }

    @Test void theLeaderGivesASeatToSomeoneElse() {
        play(",'setup':{'games':3}");
        server.games.match = null;
        TestServer.Client cat = server.hello("{'name':'Cat'}").send("{'type':'joinLobby','lobby':'L1'}");
        assertNull(cat.error(), "people can come while a match is played");
        assertNull(server.players.get("p3").at, "but don't see it");
        String give = "{'type':'changeSeat','seat':1,'player':'p3'}";
        assertEquals("notAllowed", ben.send(give).error());
        assertEquals("seatTaken", ann.send("{'type':'changeSeat','seat':1,'player':'p1'}").error());
        JsonObject l = lobby(ann.send(give));
        assertEquals("p3", seat(l, 1).get("player").getAsString());
        assertEquals(3, l.getAsJsonArray("players").size(), "Ben is still here");
        assertNull(server.players.get("p2").at);
        assertEquals(1, server.players.get("p3").at.seat);
        assertEquals(List.of(), server.games.done, "nobody conceded");
        ben.send("{'type':'leaveLobby'}");
        assertEquals(List.of(), server.games.done, "Ben has nothing left to concede");
        server.games.over(true);
        assertEquals("between", state(ann), "the match goes on");
        assertEquals("playing", state(ann.send("{'type':'nextGame'}")));
        ann.send("{'type':'changeSeat','seat':1,'for':'ai'}").got();
        assertEquals("seatTaken", ann.send(give).error(), "Forge's AI keeps what it plays");
    }

    @Test void aRemovedPlayerStaysOut() {
        meet();
        assertEquals("noPlayer", ann.send("{'type':'removePlayer','player':'p9'}").error());
        ann.send("{'type':'removePlayer','player':'p2'}");
        assertEquals("removed", ben.got("leftLobby").get("reason").getAsString());
        assertEquals("notAllowed", ben.send("{'type':'joinLobby','lobby':'L1'}").error());
    }

    @Test void everyoneWatchesWhenOnlyForgePlays() {
        meet();
        ann.send("{'type':'changeSeat','seat':0,'for':'ai'}").send("{'type':'changeSeat','seat':1,'for':'ai'}");
        assertEquals("playing", state(ann.send("{'type':'startGame'}")));
        TestServer.Client cat = server.hello("{'name':'Cat'}");
        cat.got();
        cat.send("{'type':'joinLobby','lobby':'L1'}");
        for (String p : List.of("p1", "p2", "p3")) assertEquals(0, server.players.get(p).at.seat, p);
    }

    @Test void nobodySitsAtAGameTheyDontPlay() {
        ann.send("{'type':'createLobby','seats':3}");
        ben.send("{'type':'joinLobby','lobby':'L1'}");
        TestServer.Client cat = server.hello("{'name':'Cat'}").send("{'type':'joinLobby','lobby':'L1'}");
        ann.send("{'type':'changeSeat','seat':2,'for':'ai'}").send("{'type':'changeSeat','seat':0,'for':'ai'}");
        ben.send("{'type':'chooseDeck','deck':'b'}").send("{'type':'ready','ready':true}");
        assertEquals("playing", state(ann.send("{'type':'startGame'}")));
        assertNull(server.players.get("p1").at);
        assertNull(server.players.get("p3").at);
        assertEquals("lobbyPlaying", cat.send("{'type':'takeSeat','seat':1}").error());
    }

    @Test void leavingAsTheGameStartsStopsIt() {
        meet();
        readyUp();
        server.games.whileReading = () -> ben.send("{'type':'leaveLobby'}");
        assertEquals("notReady", ann.send("{'type':'startGame'}").error());
        assertNull(server.games.match);
        assertEquals("setup", state(ann.send("{'type':'changeLobby'}")));
    }

    // ---------- Connections ----------


    @Test void whoeverReconnectsIsStillThereWithTheChat() {
        String key = ben.got("welcome").get("playerKey").getAsString();
        ann.send("{'type':'createLobby'}").send("{'type':'chat','text':'before'}");
        ben.send("{'type':'joinLobby','lobby':'L1'}");
        ann.send("{'type':'chat','text':'one\\ntwo'}");
        JsonObject said = ben.got("chat");
        assertEquals("one two", said.get("text").getAsString());
        assertNull(Schema.get().server(said));
        ben.close();
        assertFalse(player(lobby(ann), 1).get("here").getAsBoolean());
        server.now += MINUTE;
        server.lobbies.tick();
        TestServer.Client again = server.hello("{'playerKey':'" + key + "'}");
        List<JsonObject> got = again.got();
        assertEquals(List.of("one two"), got.stream().filter(m -> m.get("type").getAsString().equals("chat")).map(m -> m.get("text").getAsString()).toList());
        assertTrue(got.stream().anyMatch(m -> m.get("type").getAsString().equals("lobby")));
        assertTrue(player(lobby(ann), 1).get("here").getAsBoolean());
    }

    @Test void aSecondTabKeepsThemThere() {
        String key = ben.got("welcome").get("playerKey").getAsString();
        meet();
        TestServer.Client tab = server.hello("{'playerKey':'" + key + "'}");
        assertNotNull(tab.got("lobby"));
        ben.close();
        assertTrue(player(lobby(ann.send("{'type':'changeLobby'}")), 1).get("here").getAsBoolean());
        assertNotNull(tab);
    }

    @Test void afterTwoMinutesAwayTheSeatIsFree() {
        meet();
        ann.close();
        server.now += 2 * MINUTE - 1;
        server.lobbies.tick();
        assertEquals("p1", lobby(ben).get("leader").getAsString());
        server.now++;
        server.lobbies.tick();
        JsonObject l = lobby(ben);
        assertEquals("p2", l.get("leader").getAsString(), "someone who is here leads");
        assertFalse(seat(l, 0).has("player"));
        ben.close();
        server.now += 2 * MINUTE;
        server.lobbies.tick();
        assertEquals(0, list(server.hello("{}").got("lobbies")).size(), "an empty lobby closes");
    }

    @Test void aGameKeepsSeatsUntilItEnds() {
        play("");
        ann.close();
        server.now += 10 * MINUTE;
        server.lobbies.tick();
        JsonObject l = lobby(ben);
        assertEquals("p2", l.get("leader").getAsString());
        assertEquals("p1", seat(l, 0).get("player").getAsString());
        ben.close();
        server.now += 29 * MINUTE;
        server.lobbies.tick();
        assertTrue(server.lobbies.in(server.players.get("p1")));
        server.now += MINUTE;
        server.lobbies.tick();
        assertFalse(server.lobbies.in(server.players.get("p1")), "nobody was there for half an hour");
        assertEquals(List.of("close"), server.games.done);
    }

    @Test void whoeverIsAwayWhenAGameEndsHasTwoMinutesFromThen() {
        play("");
        ben.close();
        server.now += 10 * MINUTE;
        server.games.over(false);
        server.lobbies.tick();
        assertEquals("p2", seat(lobby(ann), 1).get("player").getAsString());
        server.now += 2 * MINUTE;
        server.lobbies.tick();
        assertFalse(seat(lobby(ann), 1).has("player"));
    }

    // ---------- Chat and the admin ----------

    @Test void chattingALotIsSlowedDownAndNothingElse() {
        meet();
        for (int i = 0; i < 10; i++) assertNull(ann.send("{'type':'chat','text':'hi'}").error());
        assertEquals("chatTooFast", ann.send("{'type':'chat','text':'hi'}").error());
        assertTrue(ann.open());
        server.now += 1000;
        assertNull(ann.send("{'type':'chat','text':'hi'}").error());
        assertEquals("badMessage", ben.send("{'type':'chat','text':'  '}").error());
    }

    @Test void theAdminLeadsWhereTheyAreAndClosesAnyLobby() {
        ann.send("{'type':'createLobby','seats':3,'open':false}");
        TestServer.Client admin = admin();
        admin.got();
        assertEquals("noLobby", admin.send("{'type':'changeLobby','name':'x'}").error());
        admin.send("{'type':'joinLobby','lobby':'L1'}");
        assertEquals("x", lobby(admin.send("{'type':'changeLobby','name':'x'}")).get("name").getAsString());
        assertEquals("p1", lobby(ann).get("leader").getAsString());
        assertEquals("notAllowed", ann.send("{'type':'removePlayer','player':'p3'}").error());
        assertEquals("notAllowed", ann.send("{'type':'closeLobby','lobby':'L1'}").error());
        assertEquals("noLobby", admin.send("{'type':'closeLobby','lobby':'L7'}").error());
        admin.send("{'type':'closeLobby','lobby':'L1'}");
        assertEquals("closed", ann.got("leftLobby").get("reason").getAsString());
        assertNotNull(ann.send("{'type':'createLobby'}").got("lobby"));
    }

    @Test void theAdminIsAtOneGameAtATime() {
        TestServer.Client admin = admin();
        admin.send("{'type':'createLobby'}");
        ben.send("{'type':'joinLobby','lobby':'L1'}").send("{'type':'chooseDeck','deck':'b'}").send("{'type':'ready','ready':true}");
        admin.send("{'type':'chooseDeck','deck':'mine:a'}").got();
        server.games.adminPlaysAlone = true;
        assertEquals("notReady", admin.send("{'type':'startGame'}").error());
        server.games.adminPlaysAlone = false;
        assertEquals("playing", state(admin.send("{'type':'startGame'}")));
        var ada = server.players.get("p3");
        org.junit.jupiter.api.Assertions.assertThrows(socketforge.lobby.LobbyProblem.class, () -> server.lobbies.playAlone(ada));
        server.games.over(false);
        server.lobbies.playAlone(ada);
        assertEquals(server.tables.main, ada.at.table);
        assertEquals("inLobby", admin.send("{'type':'sit','player':'p2','table':0,'seat':1}").error(), "lobbies seat their own");
    }

    @Test void theAdminStaysInTheirOwnGameWhenOnlyForgePlays() {
        TestServer.Client admin = admin();
        admin.send("{'type':'createLobby'}").send("{'type':'changeSeat','seat':0,'for':'ai'}").send("{'type':'changeSeat','seat':1,'for':'ai'}");
        ben.send("{'type':'joinLobby','lobby':'L1'}");
        server.games.adminPlaysAlone = true;
        assertEquals("playing", state(admin.send("{'type':'startGame'}")));
        assertEquals(server.tables.main, server.players.get("p3").at.table);
        assertEquals(1, server.players.get("p2").at.table.id, "the others watch");
    }

    @Test void aKickedPlayerLeavesTheirLobby() {
        TestServer.Client admin = admin();
        meet();
        admin.send("{'type':'kick','player':'p2'}");
        assertEquals(1, lobby(ann).getAsJsonArray("players").size());
    }
}
