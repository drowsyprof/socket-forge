package socketforge.records;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SavedGamesTest {
    @TempDir Path folder;
    private int keep = 100;
    private long now = System.currentTimeMillis();

    private SavedGames open() { return new SavedGames(folder, () -> keep, () -> now, Runnable::run); }

    private static JsonObject json(String s) { return JsonParser.parseString(s.replace('\'', '"')).getAsJsonObject(); }

    private static JsonObject info(String id) { return json("{'game':'" + id + "','mode':'constructed','seats':[{'seat':0,'player':'human','cards':{'Main':[]}}]}"); }

    private static JsonArray log() { JsonArray a = new JsonArray(); a.add("Ann won."); return a; }

    private static void play(SavedGames games, String id) {
        SavedGames.Recording r = games.start(info(id));
        r.playedBy(List.of("p1"));
        for (int i = 0; i < 5; i++) for (int twice = 0; twice < 2; twice++) r.board(json("{'turn':" + i + "}"));
        r.finish(json("{'winner':'Ann'}"), log());
    }

    @Test void aGameIsThereAfterARestart() throws IOException {
        SavedGames games = open();
        SavedGames.Recording r = games.start(info("1"));
        r.board(json("{'turn':1}"));
        assertFalse(games.has("1"), "not before it is over");
        r.cards(0, json("{'Main':[{'name':'Shock','count':1}]}"));
        r.finish(json("{'winner':'Ann'}"), log());
        play(games, "2");
        assertTrue(games.played("p1", "2"));
        assertFalse(games.played("p1", "1"));

        SavedGames again = open();
        JsonArray list = again.list(id -> true);
        assertEquals("2", list.get(0).getAsJsonObject().get("game").getAsString(), "the newest first");
        assertEquals(5, list.get(0).getAsJsonObject().get("boards").getAsInt(), "the same board twice counts once");
        assertFalse(list.toString().contains("cards"));
        assertTrue(again.get("1").toString().contains("Shock"), "the deck as it was played");
        assertEquals("Ann won.", again.get("1").getAsJsonArray("log").get(0).getAsString());
        assertFalse(again.played("p1", "2"), "players are new after a restart");
    }

    @Test void boardsComeInParts() throws IOException {
        SavedGames games = open();
        play(games, "1");
        assertEquals("[{\"turn\":3},{\"turn\":4}]", games.boards("1", 3, 20).toString());
        assertEquals("[{\"turn\":0}]", games.boards("1", 0, 1).toString());
        assertEquals("[]", games.boards("1", 5, 20).toString());
    }

    @Test void theOldestGoWhenThereAreTooMany() {
        SavedGames games = open();
        keep = 2;
        for (String id : List.of("1", "2", "3")) play(games, id);
        assertFalse(games.has("1") || Files.exists(folder.resolve("1")));
        assertTrue(games.has("2") && games.has("3"));
        keep = 0;
        assertNull(games.start(info("4")));
    }

    @Test void aGameThatWasCutOffIsntKept() throws IOException {
        SavedGames games = open();
        SavedGames.Recording r = games.start(info("1"));
        r.abandon();
        r.finish(json("{}"), log());
        assertFalse(games.has("1"));
        assertEquals(0, Files.list(folder).count());

        SavedGames.Recording old = games.start(info("2"));
        open();
        assertTrue(Files.exists(folder.resolve("2.part")), "another server may be playing it");
        old.abandon();
        Files.createDirectories(folder.resolve("3.part"));
        Files.setLastModifiedTime(folder.resolve("3.part"), FileTime.fromMillis(now - 2 * 86_400_000L));
        open();
        assertFalse(Files.exists(folder.resolve("3.part")));
    }

    @Test void onlyAKnownIdReachesAFile() throws IOException {
        SavedGames games = open();
        Files.writeString(folder.resolve("game.json"), "{}");
        assertThrows(IllegalArgumentException.class, () -> games.get(".."));
        assertThrows(IllegalArgumentException.class, () -> games.delete("../x"));
        play(games, "1");
        games.delete("1");
        assertFalse(Files.exists(folder.resolve("1")));
    }

    @Test void aGameThatCantBeSavedStopsNothing() throws IOException {
        Path file = Files.writeString(folder.resolve("a file"), "");
        SavedGames games = new SavedGames(file, () -> 5, () -> now, Runnable::run);
        play(games, "1");
        assertFalse(games.has("1"));
    }

    @Test void withoutAFolderNothingIsSaved() {
        SavedGames none = new SavedGames(null, () -> 5, () -> now, Runnable::run);
        assertNull(none.start(info("1")));
        assertEquals(0, none.list(id -> true).size());
    }
}
