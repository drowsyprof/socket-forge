package socketforge.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import socketforge.extensions.BadExtension;
import socketforge.extensions.Extensions;
import socketforge.lobby.LobbyGames;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A lobby that plays a tournament, with games that only pretend to be played. */
class LobbyTournamentTest {
    private final TestServer server = new TestServer("{}");
    private final TestServer.Client ann = server.hello("{'name':'Ann'}"), ben = server.hello("{'name':'Ben'}");

    /** Ann, Ben and two of Forge's AIs. */
    private JsonObject start(String system, int games) {
        ann.send("{'type':'createLobby','seats':4,'setup':{'kind':'tournament','games':" + games + ",'tournament':{'system':'" + system + "'}}}")
            .send("{'type':'changeSeat','seat':2,'for':'ai'}").send("{'type':'changeSeat','seat':3,'for':'ai'}").send("{'type':'chooseDeck','deck':'a'}");
        ben.send("{'type':'joinLobby','lobby':'L1'}").send("{'type':'chooseDeck','deck':'b'}").send("{'type':'ready','ready':true}");
        ann.got();
        ann.send("{'type':'startGame'}");
        return lobby();
    }

    /** What Ann's newest `lobby` says, which has to be as protocol/ describes it. */
    private JsonObject lobby() {
        JsonObject last = null;
        for (JsonObject m : ann.got()) {
            assertNull(Schema.get().server(m), m.toString());
            if (m.get("type").getAsString().equals("lobby")) last = m;
        }
        assertNotNull(last);
        return last;
    }

    private static JsonObject tournament(JsonObject lobby) { return lobby.getAsJsonObject("tournament"); }

    private static JsonObject match(JsonObject lobby, int round, int i) { return tournament(lobby).getAsJsonArray("matches").get(round).getAsJsonArray().get(i).getAsJsonObject(); }

    /** Ends every game that is being played: its first seat wins. */
    private void endGames(boolean goesOn) {
        List<FakeLobbyGames.Started> now = List.copyOf(server.games.started);
        server.games.started.clear();
        for (FakeLobbyGames.Started s : now) s.over().accept(new LobbyGames.Over(goesOn && s.table() != null, 0));
    }

    private void bothReady() { for (TestServer.Client c : List.of(ann, ben)) c.send("{'type':'ready','ready':true}"); }

    @Test void theRoundsArePlayedToTheEnd() {
        JsonObject l = start("roundRobin", 1);
        assertEquals("playing", l.get("state").getAsString());
        assertEquals(3, tournament(l).get("rounds").getAsInt());
        assertEquals("a", tournament(l).getAsJsonArray("players").get(0).getAsJsonObject().getAsJsonObject("deck").get("name").getAsString());
        assertEquals(2, server.games.started.size());
        for (int round = 1; round < 3; round++) {
            endGames(false);
            assertEquals("between", lobby().get("state").getAsString());
            assertTrue(server.games.started.isEmpty());
            bothReady();
            assertEquals("playing", lobby().get("state").getAsString(), "it goes on when everyone is ready");
        }
        endGames(false);
        l = lobby();
        assertEquals("setup", l.get("state").getAsString());
        assertTrue(tournament(l).get("over").getAsBoolean());
        assertTrue(tournament(l).has("champion"));
        JsonArray standings = tournament(l).getAsJsonArray("standings");
        assertEquals(4, standings.size());
        assertEquals(1, standings.get(0).getAsJsonObject().get("rank").getAsInt());
        assertTrue(match(l, 0, 0).has("winner"));
    }

    @Test void theLeaderStartsTheNextRoundWithoutWaiting() {
        start("swiss", 1);
        assertEquals("noGame", ann.send("{'type':'nextGame'}").error());
        endGames(false);
        ann.send("{'type':'nextGame'}");
        assertEquals(2, tournament(lobby()).get("round").getAsInt());
    }

    @Test void aMatchGoesToItsNextGameWhenItsPlayersAreReady() {
        start("swiss", 3);
        assertEquals("lobbyPlaying", ann.send("{'type':'ready','ready':true}").error());
        // Forge's AIs go on by themselves.
        while (server.games.started.stream().anyMatch(s -> s.table() == null)) {
            FakeLobbyGames.Started s = server.games.started.stream().filter(x -> x.table() == null).findFirst().orElseThrow();
            server.games.started.remove(s);
            s.over().accept(new LobbyGames.Over(false, 0));
        }
        int tables = server.games.started.size();
        endGames(true);
        assertEquals("playing", lobby().get("state").getAsString());
        bothReady();
        assertEquals(tables, server.games.started.size(), "the same tables play on");
        endGames(true);
        assertEquals("between", lobby().get("state").getAsString(), "two games won end a match");
    }

    @Test void whoeverLeavesLosesTheirMatches() {
        start("roundRobin", 1);
        ben.send("{'type':'leaveLobby'}");
        assertTrue(server.games.done.stream().anyMatch(d -> d.startsWith("concede")));
        JsonObject l = lobby();
        assertTrue(tournament(l).getAsJsonArray("players").get(1).getAsJsonObject().get("left").getAsBoolean());
        for (int i = 0; i < 3 && server.lobbies.plays(server.players.get("p1")); i++) {
            endGames(false);
            ann.send("{'type':'ready','ready':true}");
        }
        l = lobby();
        assertTrue(tournament(l).get("over").getAsBoolean());
        JsonObject last = tournament(l).getAsJsonArray("standings").get(3).getAsJsonObject();
        assertEquals(1, last.get("player").getAsInt());
        assertEquals(3, last.get("losses").getAsInt());
    }

    @Test void theLeaderEndsItEarly() {
        start("swiss", 1);
        JsonObject l;
        ann.send("{'type':'endGame'}");
        l = lobby();
        assertEquals("setup", l.get("state").getAsString());
        assertTrue(tournament(l).get("over").getAsBoolean());
        endGames(false);
        ann.send("{'type':'changeLobby','name':'x'}");
        assertEquals(0, match(lobby(), 0, 0).getAsJsonArray("wins").get(0).getAsInt(), "what ends later counts for nothing");
        assertEquals("lobbyPlaying", startAgainAndHandOver());
    }

    private String startAgainAndHandOver() {
        ben.send("{'type':'ready','ready':true}");
        ann.send("{'type':'startGame'}").got();
        return ann.send("{'type':'changeSeat','seat':1,'for':'ai'}").error();
    }

    @Test void itNeedsThreePlayersAndOnePerSide() {
        ann.send("{'type':'createLobby','setup':{'kind':'tournament'}}").send("{'type':'chooseDeck','deck':'a'}").send("{'type':'changeSeat','seat':1,'for':'ai'}").got();
        assertEquals("notReady", ann.send("{'type':'startGame'}").error());
        assertEquals("setupFailed", ann.send("{'type':'changeLobby','setup':{'variants':['archenemy']}}").error());
        TestServer small = new TestServer("{'limits':{'games':1}}");
        TestServer.Client c = small.hello("{}");
        c.send("{'type':'createLobby','seats':4,'setup':{'kind':'tournament'}}").send("{'type':'chooseDeck','deck':'a'}");
        for (int i = 1; i < 4; i++) c.send("{'type':'changeSeat','seat':" + i + ",'for':'ai'}");
        c.got();
        assertEquals("tooManyGames", c.send("{'type':'startGame'}").error(), "two matches at once");
    }

    // ---------- Going on with a saved one ----------

    @TempDir Path tmp;

    @Test void aSavedTournamentGoesOnAfterARestart() {
        TestServer before = new TestServer("{}", Extensions.NONE, tmp);
        TestServer.Client host = before.hello("{'name':'Ann','adminKey':'" + TestServer.ADMIN_KEY + "'}");
        host.send("{'type':'createLobby','name':'Friday','seats':4,'setup':{'kind':'tournament','games':3,'tournament':{'system':'roundRobin'}}}")
            .send("{'type':'changeSeat','seat':2,'for':'ai'}").send("{'type':'changeSeat','seat':3,'for':'ai'}").send("{'type':'chooseDeck','deck':'a'}");
        TestServer.Client ben = before.hello("{'name':'Ben'}");
        ben.send("{'type':'joinLobby','lobby':'L1'}").send("{'type':'chooseDeck','deck':'b'}").send("{'type':'ready','ready':true}");
        host.send("{'type':'startGame'}");
        assertNull(host.error());
        List.copyOf(before.games.started).get(0).over().accept(new LobbyGames.Over(true, 0));
        JsonObject was = tournament(host.got("lobby"));
        assertEquals("inLobby", host.send("{'type':'deleteTournament','tournament':'1000000'}").error(), "it is being played");

        TestServer after = new TestServer("{}", Extensions.NONE, tmp);
        TestServer.Client cara = after.hello("{'name':'Cara','adminKey':'" + TestServer.ADMIN_KEY + "'}");
        JsonObject listed = cara.send("{'type':'listTournaments'}").got("savedTournaments");
        assertNull(Schema.get().server(listed), listed.toString());
        JsonObject one = listed.getAsJsonArray("tournaments").get(0).getAsJsonObject();
        assertEquals("Friday", one.get("name").getAsString());
        assertEquals(was.get("standings"), one.getAsJsonObject("tournament").get("standings"));
        cara.send("{'type':'resumeTournament','tournament':" + one.get("id") + "}");
        JsonObject lobby = cara.got("lobby");
        assertNull(Schema.get().server(lobby), lobby.toString());
        assertTrue(lobby.get("resumes").getAsBoolean());
        assertEquals("Friday", lobby.get("name").getAsString());

        // Cara sits in Ann's place. Ben gets his own by his name, wherever a seat is free.
        cara.send("{'type':'changeSeat','seat':2,'for':'player'}").send("{'type':'takeSeat','seat':2}");
        TestServer.Client again = after.hello("{'name':'Ben'}");
        again.send("{'type':'joinLobby','code':" + lobby.get("code") + "}");
        assertEquals("p2", cara.got("lobby").getAsJsonArray("seats").get(1).getAsJsonObject().get("player").getAsString());
        cara.send("{'type':'takeSeat','seat':0}").send("{'type':'changeSeat','seat':2,'for':'ai'}");
        assertNull(cara.error());
        for (String change : List.of("{'type':'chooseDeck','deck':'a'}", "{'type':'changeLobby','seats':5}", "{'type':'changeLobby','setup':{'games':1}}", "{'type':'changeSeat','seat':3,'for':'closed'}"))
            assertEquals("setupFailed", cara.send(change).error(), change);
        again.send("{'type':'ready','ready':true}");
        assertNull(again.error());
        cara.send("{'type':'startGame'}");
        JsonObject now = cara.got("lobby");
        assertFalse(now.has("resumes"));
        JsonObject t = tournament(now);
        assertEquals("Cara", t.getAsJsonArray("players").get(0).getAsJsonObject().get("name").getAsString());
        assertEquals(was.get("standings"), t.get("standings"));
        assertEquals(1, t.getAsJsonArray("matches").get(0).getAsJsonArray().get(0).getAsJsonObject().getAsJsonArray("wins").get(0).getAsInt());
        for (JsonElement s : after.games.match.getAsJsonArray("seats")) assertTrue(List.of("a", "b", "random").contains(s.getAsJsonObject().getAsJsonObject("deck").get("name").getAsString()), "the decks they had");

        for (int i = 0; i < 40 && after.lobbies.plays(after.players.get("p1")); i++) {
            List<FakeLobbyGames.Started> open = List.copyOf(after.games.started);
            after.games.started.clear();
            for (FakeLobbyGames.Started s : open) s.over().accept(new LobbyGames.Over(s.table() != null, 0));
            for (TestServer.Client c : List.of(cara, again)) c.send("{'type':'ready','ready':true}");
        }
        assertTrue(tournament(cara.got("lobby")).get("over").getAsBoolean());
        assertEquals(0, cara.send("{'type':'listTournaments'}").got("savedTournaments").getAsJsonArray("tournaments").size(), "it was played to the end");
        assertEquals(0, new TestServer("{}", Extensions.NONE, tmp).tournaments.ids().size());
    }

    @Test void onlyTheAdminSeesSavedTournaments() {
        start("swiss", 1);
        assertEquals("notAllowed", ann.send("{'type':'listTournaments'}").error());
        TestServer.Client admin = server.hello("{'adminKey':'" + TestServer.ADMIN_KEY + "'}");
        assertEquals("noTournament", admin.send("{'type':'resumeTournament','tournament':'x'}").error());
        ann.send("{'type':'endGame'}");
        JsonArray saved = admin.send("{'type':'listTournaments'}").got("savedTournaments").getAsJsonArray("tournaments");
        assertEquals(1, saved.size(), "its leader ended it, but it wasn't over");
        assertEquals(0, admin.send("{'type':'deleteTournament','tournament':" + saved.get(0).getAsJsonObject().get("id") + "}").got("savedTournaments").getAsJsonArray("tournaments").size());
    }

    // ---------- With an extension's mode ----------

    @Test void anExtensionsProgramGetsEachMatchReady() throws Exception {
        String manifest = """
            {"id":"house","name":"The house","version":"1","protocol":1,"run":["node","main.mjs"],"uses":%s,
             "modes":[{"id":"small","name":"Small","base":"constructed","tournaments":true,"ownDeckRules":true%s}]}""";
        Path file = Files.createDirectories(tmp.resolve("house")).resolve("extension.json");
        Files.writeString(file, manifest.formatted("[\"checkDeck\",\"prepareGame\",\"chat\"]", ""));
        assertThrows(BadExtension.class, () -> Extensions.in(tmp), "it can't chat in every match at once");
        Files.writeString(file, manifest.formatted("[]", ",\"dealsDecks\":true"));
        assertThrows(BadExtension.class, () -> Extensions.in(tmp));
        Files.writeString(file, manifest.formatted("[\"checkDeck\",\"prepareGame\"]", ""));

        TestServer small = new TestServer("{}", Extensions.in(tmp));
        TestServer.Client c = small.hello("{'name':'Ann'}"), program = small.hello("{'extensionKey':'" + small.programs.key("house") + "'}");
        c.send("{'type':'createLobby','seats':8,'setup':{'kind':'tournament','mode':'small','tournament':{'system':'elimination'}}}");
        assertEquals(8, c.got("lobby").getAsJsonArray("seats").size(), "the mode is for up to six, but in each match");
        assertEquals("setupFailed", c.send("{'type':'changeLobby','setup':{'kind':'draft'}}").error());
        c.send("{'type':'changeLobby','setup':{'kind':'game'}}");
        assertEquals(6, c.got("lobby").getAsJsonArray("seats").size());
        c.send("{'type':'changeLobby','seats':4,'setup':{'kind':'tournament'}}");
        for (int i = 1; i < 4; i++) c.send("{'type':'changeSeat','seat':" + i + ",'for':'ai'}");
        c.send("{'type':'changeLobby','setup':{'allowIllegal':true}}").got();
        // Choosing a deck that a program could check happens on another thread.
        c.send("{'type':'chooseDeck','deck':'a'}");
        for (JsonObject l = null; l == null; Thread.sleep(5)) l = c.got("lobby");
        c.send("{'type':'changeLobby','setup':{'allowIllegal':false}}");
        c.send("{'type':'startGame'}");
        assertNull(c.error());
        for (int i = 0; i < 4; i++) {
            JsonObject q = program.got("askDeck");
            assertNull(Schema.get().server(q), q.toString());
            program.send("{'type':'answerDeck','ask':" + q.get("ask") + ",'ok':true}");
        }
        List<JsonObject> asked = program.got().stream().filter(m -> m.get("type").getAsString().equals("askPrepare")).toList();
        assertEquals(List.of(1, 2), asked.stream().map(q -> q.get("match").getAsInt()).toList());
        assertTrue(small.games.started.isEmpty());
        for (JsonObject q : asked) {
            assertNull(Schema.get().server(q), q.toString());
            program.send("{'type':'registerCard','ask':" + q.get("ask") + ",'script':'Name:Card " + q.get("match") + "'}");
            assertNull(program.error());
        }
        for (JsonObject q : asked) {
            program.send("{'type':'answerPrepare','ask':" + q.get("ask") + ",'seats':[{'seat':0,'startingLife':30},{'seat':1,'startingLife':30}]}");
        }
        assertEquals(2, small.games.started.size());
        assertEquals(java.util.Set.of("Card 1", "Card 2"), small.games.started.stream().map(s -> s.cards().get(0).name()).collect(java.util.stream.Collectors.toSet()), "each match has its own");
        assertTrue(small.games.started.stream().allMatch(s -> s.cards().size() == 1));
        JsonObject game = small.games.match != null ? small.games.match : small.games.started.get(0).game();
        assertEquals("constructed", game.get("mode").getAsString());
        assertEquals(30, game.getAsJsonArray("seats").get(1).getAsJsonObject().get("startingLife").getAsInt());
    }
}
