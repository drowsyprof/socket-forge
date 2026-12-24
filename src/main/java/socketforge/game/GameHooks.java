package socketforge.game;

import com.google.gson.JsonObject;

/** What someone outside Forge does with a table's game, such as an extension's program. */
public interface GameHooks {
    /** The hands are kept and the first turn is about to begin. The game goes on when this returns. On the game's thread. */
    void firstTurn();

    /** The game as it is now, with every card shown (`board` in the protocol). Often, and on any thread. */
    void board(JsonObject board);
}
