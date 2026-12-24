package socketforge.protocol;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import socketforge.extensions.Extensions;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Lobbies that play an extension's mode. */
class LobbyModesTest {
    @TempDir Path tmp;
    private TestServer server;

    @BeforeEach
    void anExtension() throws Exception {
        Files.writeString(Files.createDirectories(tmp.resolve("test")).resolve("extension.json"), """
            {"id":"test","name":"Test","version":"1","protocol":1,"modes":[
              {"id":"giant","name":"Giant","base":"constructed","oneGame":true,"seats":[
                {"for":"player","commandCards":["Power Play"]},
                {"for":"any","name":"The Giant","deck":"none","startingHand":0,"battlefieldCards":["Big One|SET"]}]},
              {"id":"secrets","name":"Secrets","base":"commander","forgeAi":false,"players":{"min":3,"max":5},"playersNeed":["notes"],
                "options":[{"id":"spies","label":"Spies","kind":"number","min":1,"max":2,"default":1}]}]}""");
        server = new TestServer("{}", Extensions.in(tmp));
    }

    private static JsonArray seats(JsonObject lobby) { return lobby.getAsJsonArray("seats"); }

    @Test
    void aModeWithFixedSeatsStartsAsForgesOwn() {
        var ann = server.hello("{'name':'Ann'}");
        ann.send("{'type':'createLobby','seats':2,'setup':{'mode':'giant','games':3}}");
        JsonObject lobby = ann.got("lobby");
        assertEquals("giant", lobby.getAsJsonObject("setup").get("mode").getAsString());
        assertEquals(1, lobby.getAsJsonObject("setup").get("games").getAsInt(), "it is always one game");
        ann.send("{'type':'changeSeat','seat':1,'for':'ai'}").send("{'type':'chooseDeck','deck':'precon:Elves'}").send("{'type':'startGame'}");
        assertNull(ann.error());
        JsonObject game = server.games.match;
        assertEquals("constructed", game.get("mode").getAsString());
        assertFalse(game.has("options"));
        JsonObject giant = game.getAsJsonArray("seats").get(1).getAsJsonObject();
        assertEquals("none", giant.get("deck").getAsString());
        assertEquals("The Giant", giant.get("name").getAsString());
        assertEquals("ai", giant.get("player").getAsString());
        assertEquals("Power Play", game.getAsJsonArray("seats").get(0).getAsJsonObject().getAsJsonArray("commandCards").get(0).getAsString());
    }

    @Test
    void fixedSeatsKeepTheirKind() {
        var ann = server.hello("{'name':'Ann'}");
        ann.send("{'type':'createLobby','setup':{'mode':'giant'}}").got();
        ann.send("{'type':'changeSeat','seat':0,'for':'ai'}");
        assertEquals("setupFailed", ann.error());
        ann.send("{'type':'changeSeat','seat':1,'for':'closed'}");
        assertEquals("setupFailed", ann.error());
        ann.send("{'type':'changeLobby','seats':3}");
        assertEquals("setupFailed", ann.error());
        // A player on the seat without a deck needs none.
        ann.send("{'type':'takeSeat','seat':1}").send("{'type':'ready','ready':true}");
        assertNull(ann.error());
        ann.send("{'type':'takeSeat','seat':0}").send("{'type':'ready','ready':true}");
        assertEquals("notReady", ann.error());
    }

    @Test
    void changingTheModeChangesSeatsAndOptions() {
        var ann = server.hello("{'name':'Ann','supports':['notes']}");
        ann.send("{'type':'createLobby','seats':2}").send("{'type':'changeSeat','seat':1,'for':'ai'}").got();
        ann.send("{'type':'changeLobby','setup':{'mode':'secrets'}}");
        JsonObject lobby = ann.got("lobby");
        assertEquals(3, seats(lobby).size());
        assertEquals("player", seats(lobby).get(1).getAsJsonObject().get("for").getAsString(), "Forge's AI can't play it");
        assertEquals("{\"spies\":1}", lobby.getAsJsonObject("setup").get("options").toString());
        ann.send("{'type':'changeLobby','setup':{'options':{'spies':2}}}");
        assertEquals("{\"spies\":2}", ann.got("lobby").getAsJsonObject("setup").get("options").toString());
        ann.send("{'type':'changeLobby','setup':{'options':{'spies':3}}}");
        assertEquals("setupFailed", ann.error());
        ann.send("{'type':'changeLobby','setup':{'mode':'constructed'}}");
        assertFalse(ann.got("lobby").getAsJsonObject("setup").has("options"));
        ann.send("{'type':'changeLobby','setup':{'options':{'spies':2}}}");
        assertEquals("setupFailed", ann.error());
        ann.send("{'type':'changeLobby','setup':{'mode':'secrets','kind':'tournament'}}");
        assertEquals("setupFailed", ann.error());
    }

    @Test
    void aDeckWithABannedCardIsRefused() throws Exception {
        Files.writeString(Files.createDirectories(tmp.resolve("bans")).resolve("extension.json"), """
            {"id":"bans","name":"Bans","version":"1","protocol":1,"content":{"banLists":"lists"},"modes":[
              {"id":"fair","name":"Fair","base":"constructed","options":[{"id":"list","label":"Bans","kind":"banList","default":""}]}]}""");
        Files.writeString(Files.createDirectories(tmp.resolve("bans/lists")).resolve("Mine.txt"), "Moat");
        server = new TestServer("{}", Extensions.in(tmp));
        String deck = "{'type':'chooseDeck','deck':{'name':'Walls','sections':{'Main':[{'name':'Moat','count':4}]}}}";
        var ann = server.hello("{'name':'Ann'}");
        ann.send("{'type':'createLobby','setup':{'mode':'fair'}}").send("{'type':'changeSeat','seat':1,'for':'ai'}").send(deck);
        assertNull(ann.error(), "no list is chosen");
        ann.send("{'type':'changeLobby','setup':{'options':{'list':'bans:Gone'}}}");
        assertEquals("setupFailed", ann.error());
        ann.send("{'type':'changeLobby','setup':{'options':{'list':'bans:Mine'}}}").send("{'type':'startGame'}");
        assertEquals("illegalDeck", ann.error(), "it was chosen before the list was");
        assertNull(server.games.match);
        ann.send(deck);
        assertEquals("illegalDeck", ann.error());
        ann.send("{'type':'changeLobby','setup':{'allowIllegal':true}}").send(deck).send("{'type':'startGame'}");
        assertNull(ann.error());
        assertNotNull(server.games.match);
    }

    @Test
    void playersNeedAClientThatShowsWhatTheModeSends() {
        var ann = server.hello("{'name':'Ann','supports':['notes']}");
        ann.send("{'type':'createLobby','setup':{'mode':'secrets'}}");
        String id = ann.got("lobby").get("id").getAsString();
        var ben = server.hello("{'name':'Ben'}");
        ben.send("{'type':'joinLobby','lobby':'" + id + "'}");
        assertEquals("cannotShow", ben.error());
        ann.send("{'type':'changeLobby','setup':{'mode':'constructed'}}");
        ben.send("{'type':'joinLobby','lobby':'" + id + "'}");
        assertNull(ben.error());
        ann.got();
        ann.send("{'type':'changeLobby','setup':{'mode':'secrets'}}");
        assertEquals("cannotShow", ann.error());
    }
}
