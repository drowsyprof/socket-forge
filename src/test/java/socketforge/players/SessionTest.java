package socketforge.players;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import socketforge.records.GameId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class SessionTest {
    private static JsonObject gameOver(int number, String winner) {
        JsonObject m = new JsonObject();
        m.addProperty("type", "gameOver");
        m.addProperty("key", "gameOver");
        m.addProperty("game", GameId.of(number, 1));
        m.addProperty("winner", winner);
        return m;
    }

    @Test
    void aReplacedGameThatEndsLaterIsNotKeptForTheNewGamesPages() {
        Session seat = new Session(0);
        seat.setGame(2); // game 2 replaced game 1
        seat.send(gameOver(1, "Kalemne")); // Forge finishes game 1 later
        assertNull(seat.kept("gameOver"), "game 1's end would be resent on reconnect and shown with game 2");
        seat.send(gameOver(2, "You"));
        assertEquals("You", seat.kept("gameOver").get("winner").getAsString());
    }

    @Test
    void messagesWithoutAGameNumberStillGoOut() {
        Session seat = new Session(0);
        seat.setGame(3);
        JsonObject seats = new JsonObject();
        seats.addProperty("type", "seats");
        seats.addProperty("key", "seats");
        seat.send(seats);
        assertNotNull(seat.kept("seats"));
    }
}
