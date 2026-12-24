package socketforge.protocol;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import socketforge.extensions.Extensions;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** What an extension's program is asked and can do, with this test as the program. */
class ProgramsTest {
    @TempDir Path tmp;
    private TestServer server;
    private TestServer.Client ann, ben, program;

    @BeforeEach
    void anExtensionWithAProgram() throws Exception {
        for (String id : new String[]{"house", "other"}) Files.writeString(Files.createDirectories(tmp.resolve(id)).resolve("extension.json"), """
            {"id":"%s","name":"The %1$s","version":"1","protocol":1,"run":["node","main.mjs"],
             "uses":["checkLobby","prepareGame","watchGame","changeGame","endGame","playSeat","notes","questions","status","chat","series","keepData"],
             "modes":[{"id":"%1$s-mode","name":"Beat the %1$s","base":"constructed","oneGame":true,"players":{"min":1,"max":4},"playersNeed":["notes"],
               "options":[{"id":"deck","label":"Its deck","kind":"deck","default":"precon:House"},{"id":"life","label":"Life","kind":"number","min":1,"max":99,"default":20}]}]}""".formatted(id));
        server = new TestServer("{}", Extensions.in(tmp));
        ann = server.hello("{'name':'Ann','supports':['notes']}");
        ben = server.hello("{'name':'Ben','supports':['notes']}");
        program = program("house");
    }

    private TestServer.Client program(String extension) { return server.hello("{'extensionKey':'" + server.programs.key(extension) + "'}"); }

    /** Ann and Ben in a lobby, ready to start. */
    private void lobby() {
        ann.send("{'type':'createLobby','setup':{'mode':'house-mode'}}");
        ben.send("{'type':'joinLobby','lobby':'L1'}");
        for (var c : new TestServer.Client[]{ann, ben}) c.send("{'type':'chooseDeck','deck':'precon:Elves'}").send("{'type':'ready','ready':true}");
        assertNull(ann.error());
        assertNull(ben.error());
        program.got();
    }

    /** Answers a question the program was just asked, with these fields. */
    private void answer(String type, String fields) {
        JsonObject q = program.got("ask" + type);
        assertNotNull(q, "ask" + type);
        JsonObject a = TestServer.json(fields);
        a.addProperty("type", "answer" + type);
        a.add("ask", q.get("ask"));
        program.send(a.toString());
        }

    private String state() { return ann.got("lobby").get("state").getAsString(); }

    private void start() {
        lobby();
        ann.send("{'type':'startGame'}");
        answer("Lobby", "{'ok':true}");
        answer("Prepare", "{'seats':[{'seat':0,'team':1,'startingLife':30},{'seat':1,'team':1}],'addedSeats':[{'name':'The House','playedBy':'program','deck':'random','team':2}],'sharedTeamTurns':true}");
    }

    @Test
    void theProgramSetsTheOptionsAsTheLobbyChanges() throws Exception {
        Path manifest = tmp.resolve("house/extension.json");
        Files.writeString(manifest, Files.readString(manifest).replace("\"checkLobby\",", "\"setOptions\","));
        server = new TestServer("{}", Extensions.in(tmp));
        ann = server.hello("{'name':'Ann','supports':['notes']}");
        program = program("house");
        ann.send("{'type':'createLobby','setup':{'mode':'house-mode'}}").send("{'type':'changeSeat','seat':1,'for':'ai'}").send("{'type':'chooseDeck','deck':'precon:Elves'}").got();
        JsonObject asked = program.got("askOptions");
        assertEquals(2, asked.get("seats").getAsInt());
        assertEquals(20, asked.getAsJsonObject("options").get("life").getAsInt());
        ann.send("{'type':'startGame'}");
        assertEquals("notReady", ann.error(), "the options aren't set yet");
        program.send("{'type':'answerOptions','ask':" + asked.get("ask") + ",'options':{'life':40},'data':{'seats':2}}");
        assertEquals(40, life());
        assertNull(program.got("askOptions"), "its own change isn't asked about");

        ann.send("{'type':'changeLobby','seats':3}");
        asked = program.got("askOptions");
        assertEquals(3, asked.get("seats").getAsInt());
        assertEquals("{\"seats\":2}", asked.get("data").toString());
        // The leader is faster than the program: only the latest question counts.
        ann.send("{'type':'changeLobby','setup':{'options':{'life':50}}}");
        program.send("{'type':'answerOptions','ask':" + asked.get("ask") + ",'options':{'life':60}}");
        assertEquals("lateAnswer", program.error());
        assertEquals(50, life());

        ann.send("{'type':'changeSeat','seat':2,'for':'closed'}");
        asked = program.got("askOptions");
        assertEquals(2, asked.get("seats").getAsInt());
        ann.got();
        program.send("{'type':'answerOptions','ask':" + asked.get("ask") + ",'options':{'life':500}}");
        assertNull(ann.got("lobby"), "that is more than the option allows");
        ann.send("{'type':'startGame'}");
        assertNull(ann.error());
    }

    private int life() { return ann.got("lobby").getAsJsonObject("setup").getAsJsonObject("options").get("life").getAsInt(); }

    @Test
    void theProgramMakesCardsForAGame() {
        lobby();
        ann.send("{'type':'startGame'}");
        answer("Lobby", "{'ok':true}");
        int ask = program.got("askPrepare").get("ask").getAsInt();
        String card = "{'type':'registerCard','ask':%d,'script':'Name:%s','img':'%s'}";
        program.send(card.formatted(ask, "House Cat", "t:cat")).send(card.formatted(ask, "House Dog", "t:dog")).send(card.formatted(ask, "House Cat", "t:cat_2"));
        assertNull(program.error());
        assertEquals("badMessage", program.send("{'type':'registerCard','ask':" + ask + ",'script':'nonsense'}").error());
        assertEquals("lateAnswer", program.send(card.formatted(999, "House Cat", "t:cat")).error());
        assertEquals("notAllowed", ann.send(card.formatted(ask, "House Cat", "t:cat")).error());
        // What it sends itself under the name that Programs uses isn't taken.
        program.send("{'type':'answerPrepare','ask':" + ask + ",'registeredCards':[{'name':'Black Lotus','script':'Name:Black Lotus'}]}");
        var game = server.games.started.get(0);
        assertEquals(java.util.List.of("House Cat t:cat_2", "House Dog t:dog"), game.cards().stream().map(c -> c.name() + " " + c.img()).toList());
        assertEquals("lateAnswer", program.send(card.formatted(ask, "House Cat", "t:cat")).error(), "the game has started");
        // The next game starts without them.
        server.games.over(false);
        answer("GameOver", "{'goesOn':true}");
        ann.send("{'type':'nextGame'}");
        answer("Prepare", "{}");
        assertEquals(2, server.games.started.size());
        assertTrue(server.games.started.get(1).cards().isEmpty());
    }

    @Test
    void aSeatThatChangesHandsTakesItsNotesAlong() {
        start();
        program.send("{'type':'sendNote','lobby':'L1','to':['p2'],'id':'role','title':'You are the Sheriff'}").got();
        var old = server.hello("{'name':'Cara'}");
        old.send("{'type':'joinLobby','lobby':'L1'}");
        assertEquals("cannotShow", old.error());
        var cara = server.hello("{'name':'Cara','supports':['notes']}");
        cara.send("{'type':'joinLobby','lobby':'L1'}");
        String id = cara.got("lobby").getAsJsonArray("players").get(2).getAsJsonObject().get("id").getAsString();
        String give = "{'type':'changeSeat','seat':1,'player':'" + id + "'}";
        program.send("{'type':'askPlayer','lobby':'L1','to':'p2','id':'q','title':'Which?','choices':[{'id':'a','label':'A'}]}");
        assertEquals("notReady", ann.send(give).error());
        ben.send("{'type':'answerMode','question':'q','choices':['a']}").got();
        program.got();
        ann.send(give);
        assertNull(ann.error());
        assertEquals("role", cara.got("modeNotes").getAsJsonArray("notes").get(0).getAsJsonObject().get("id").getAsString());
        assertEquals(0, ben.got("modeNotes").getAsJsonArray("notes").size());
        assertEquals(id, program.got("modeGame").getAsJsonArray("seats").get(1).getAsJsonObject().get("player").getAsString());
    }

    @Test
    void aProgramIsNoPlayer() {
        JsonObject w = program.got("welcome");
        assertEquals("house", w.get("extension").getAsString());
        program.send("{'type':'createLobby'}");
        assertEquals("notAllowed", program.error());
        program.send("{'type':'getPlayers'}");
        assertEquals("notAllowed", program.error());
        var admin = server.hello("{'adminKey':'" + TestServer.ADMIN_KEY + "'}");
        assertEquals(3, admin.got("players").getAsJsonArray("players").size(), "Ann, Ben and the admin");
        assertEquals("notAllowed", server.hello("{'extensionKey':'guess'}").error());
        ann.send("{'type':'setStatus','lobby':'L1','text':'hi'}");
        assertEquals("notAllowed", ann.error());
    }

    @Test
    void theProgramSetsTheGameUpAndPlaysASeat() {
        start();
        JsonObject game = server.games.match;
        assertEquals("constructed", game.get("mode").getAsString());
        assertEquals("[1,1,2]", game.get("teams").toString());
        assertTrue(game.get("sharedTeamTurns").getAsBoolean());
        assertEquals(30, game.getAsJsonArray("seats").get(0).getAsJsonObject().get("startingLife").getAsInt());
        JsonObject house = game.getAsJsonArray("seats").get(2).getAsJsonObject();
        assertEquals("human", house.get("player").getAsString());
        assertFalse(house.has("team"));
        JsonObject playing = program.got("modeGame");
        assertEquals("program", playing.getAsJsonArray("seats").get(2).getAsJsonObject().get("playedBy").getAsString());
        assertEquals("precon:House", playing.getAsJsonObject("options").getAsJsonObject("deck").get("name").getAsString(), "a deck option comes with its cards");

        String seat = "{'extensionKey':'" + server.programs.key("house") + "','extensionSeat':{'game':'game-1','seat':%d}}";
        var player = server.hello(seat.formatted(2));
        assertEquals(2, player.got("seated").get("seat").getAsInt());
        assertEquals("noGame", server.hello(seat.formatted(0)).error(), "that is Ann's seat");
        assertEquals("noGame", server.hello(seat.formatted(2).replace(server.programs.key("house"), server.programs.key("other"))).error());
    }

    @Test
    void aRefusalIsToldToEveryone() {
        lobby();
        ann.send("{'type':'startGame'}");
        answer("Lobby", "{'ok':false,'message':'Not on a Tuesday.'}");
        assertEquals("setupFailed", ben.error());
        assertEquals("setup", state());
        assertNull(server.games.match);
    }

    @Test
    void aSilentProgramStopsTheStartButNotWhileAPlayerThinks() {
        lobby();
        ann.send("{'type':'startGame'}");
        answer("Lobby", "{'ok':true}");
        program.send("{'type':'askPlayer','lobby':'L1','to':'p2','id':'q','title':'Which?','choices':[{'id':'a','label':'A'},{'id':'b','label':'B'}]}");
        assertNull(program.error());
        server.now += 60_000;
        server.lobbies.tick();
        assertEquals("playing", state());
        assertEquals(1, ben.got("modeNotes").getAsJsonArray("questions").size());
        ben.send("{'type':'answerMode','question':'q','choices':['c']}");
        assertEquals("badMessage", ben.error());
        ben.send("{'type':'answerMode','question':'q','choices':['b']}");
        assertEquals("[\"b\"]", program.got("modeAnswer").get("choices").toString());
        assertEquals(0, ben.got("modeNotes").getAsJsonArray("questions").size());
        server.now += 29_000;
        server.lobbies.tick();
        assertNull(ann.error());
        server.now += 2_000;
        server.lobbies.tick();
        assertEquals("setupFailed", ann.error());
    }

    @Test
    void whoeverLeavesAnswersNothing() {
        lobby();
        ann.send("{'type':'startGame'}");
        answer("Lobby", "{'ok':true}");
        program.send("{'type':'askPlayer','lobby':'L1','to':'p2','id':'q','title':'Which?','choices':[{'id':'a','label':'A'}]}").got();
        ben.send("{'type':'leaveLobby'}");
        var got = program.got();
        assertTrue(got.stream().anyMatch(m -> m.get("type").getAsString().equals("modeAnswer") && m.get("choices").isJsonNull()));
        assertTrue(got.stream().anyMatch(m -> m.get("type").getAsString().equals("modeEnded")));
        assertEquals("setupFailed", ann.error());
    }

    @Test
    void aProgramThatComesBackCarriesOn() {
        start();
        program.send("{'type':'keepData','lobby':'L1','data':{'wins':1}}");
        server.games.over(false);
        assertNotNull(program.got("askGameOver"));
        program.close();
        program = program("house");
        answer("GameOver", "{'goesOn':true}");
        assertEquals("between", state());
        ann.send("{'type':'nextGame'}");
        JsonObject q = null;
        for (JsonObject m : program.got()) if (m.get("type").getAsString().equals("askPrepare")) q = m;
        assertEquals(2, q.get("number").getAsInt());
        assertEquals(1, q.getAsJsonObject("data").get("wins").getAsInt());
        assertEquals(2, q.getAsJsonArray("seats").size(), "the seat it added last time isn't there yet");
        // Again, before it answers, and then in the middle of the game.
        program.close();
        program = program("house");
        answer("Prepare", "{}");
        program.close();
        program = program("house");
        assertEquals("game-2", program.got("modeGame").get("game").getAsString());
        server.games.over(false);
        answer("GameOver", "{'goesOn':false}");
        assertEquals("setup", state());
    }

    @Test
    void notesArePrivateAndOutlastTheGame() {
        start();
        ben.got();
        program.send("{'type':'sendNote','lobby':'L1','to':['p1'],'id':'role','title':'You are the spy'}");
        assertEquals(1, ann.got("modeNotes").getAsJsonArray("notes").size());
        assertNull(ben.got("modeNotes"));
        program.send("{'type':'setStatus','lobby':'L1','text':'Ann leads.'}").send("{'type':'sayInLobby','lobby':'L1','name':'The House','text':'Ha!'}");
        assertNull(program.error());
        var got = ben.got();
        assertTrue(got.stream().anyMatch(m -> m.has("status") && m.getAsJsonObject("status").get("text").getAsString().equals("Ann leads.")));
        assertTrue(got.stream().anyMatch(m -> m.get("type").getAsString().equals("chat")));
        program.send("{'type':'endModeGame','game':'game-1','winners':[0],'reason':'A trick'}");
        assertTrue(server.games.done.contains("won by [0]: A trick"));
        answer("GameOver", "{'goesOn':false}");
        var again = server.hello("{'playerKey':'" + server.players.keyOf(server.players.get("p1")) + "'}");
        assertEquals(1, again.got("modeNotes").getAsJsonArray("notes").size());
        ann.got();
        ann.send("{'type':'changeLobby','setup':{'mode':'commander'}}");
        assertEquals(0, ann.got("modeNotes").getAsJsonArray("notes").size());
    }

    @Test
    void aProgramReachesOnlyItsOwnLobbiesAndAbilities() {
        start();
        var other = program("other");
        other.got();
        other.send("{'type':'setStatus','lobby':'L1','text':'hi'}");
        assertEquals("noLobby", other.error());
        other.send("{'type':'moveCard','game':'game-1','card':1,'zone':'Hand'}");
        assertEquals("noGame", other.error());
        program.send("{'type':'moveCard','game':'game-1','card':1,'zone':'Hand'}");
        assertNull(program.error());
        assertTrue(server.games.done.contains("moveCard"));
        program.send("{'type':'answerDeck','ask':999,'ok':true}");
        assertEquals("lateAnswer", program.error());
    }
}
