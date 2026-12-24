package socketforge.lobby;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import socketforge.drafts.Draft;
import socketforge.extensions.AddedCard;
import socketforge.game.Table;
import socketforge.players.Player;
import socketforge.protocol.Request;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * What lobbies need of Forge: checking their setups and decks, and playing their games.
 * ForgeLobbyGames does it. The tests of lobbies have one of their own, so they need no Forge.
 */
public interface LobbyGames {
    /** A lobby's setup (`lobbySetup`) with every rule given. IllegalArgumentException says why Forge can't play it. */
    JsonObject checkedSetup(JsonObject setup);

    /** Whether this setup deals everyone a deck, so nobody chooses one. */
    boolean dealsDecks(JsonObject setup);

    /**
     * What others see of a deck someone chose (`lobbyDeck`). IllegalDeck says why the setup doesn't
     * allow it, and IllegalArgumentException why it can't be played at all.
     *
     * @param deck  a deck's id, or its cards
     * @param saved whether whoever chose it may use the decks saved on this computer
     */
    JsonObject deck(JsonElement deck, JsonObject setup, boolean saved);

    /** A deck's cards (`decklist`), with its tags, or null for one that is picked at random. Throws as `deck` does. */
    JsonObject cards(JsonElement deck, boolean saved);

    /** Checks the name of a Vanguard avatar. IllegalArgumentException says that Forge has none. */
    void checkVanguard(String name);

    /** Checks the name of one of Forge's AI profiles, likewise. */
    void checkAiProfile(String name);

    /** Whether the admin is playing at the main table. */
    boolean playsAlone(Player p);

    /** Runs work on the thread where every game starts. */
    void onSetupThread(Runnable work);

    /** Opens a table for a match. */
    Table open();

    /** Ends a table's game, if one is running, and closes it. */
    void close(Table t);

    /** Checks the script of a card for one game, and returns the card's name. IllegalArgumentException says what is wrong with it. */
    String cardName(String script);

    /**
     * Reads a match to start (`gameSetup`) and finds its decks, which can take a while. Throws as `deck` does.
     *
     * @param cards cards that are only in this match
     */
    Match match(JsonObject game, List<AddedCard> cards);

    /** A match that is ready to start. */
    interface Match {
        /**
         * Starts it at a table where its players sit. Returns the game's id.
         *
         * @param over told when the game is over, or that Forge couldn't start it
         */
        String start(Table t, Consumer<Over> over);
    }

    /**
     * How a game ended.
     *
     * @param goesOn whether Forge's match has another game to come
     * @param winner the seat that won it, or -1 for a draw or a game that didn't start
     */
    record Over(boolean goesOn, int winner) { }

    /** Starts the match's next game at its table, as `start` does. */
    String next(Table t, Consumer<Over> over);

    /**
     * Plays one game between two of Forge's AIs, out of sight, and tells how it ended. One comes after
     * another, so this can take a while. It doesn't throw: a game that can't be played is a draw.
     *
     * @param game  a `gameSetup` with two seats
     * @param cards cards that are only in this game
     */
    void playAis(JsonObject game, List<AddedCard> cards, Consumer<Over> over);

    /**
     * A seat's deck for a whole tournament. Throws as `deck` does.
     *
     * @param deck what `gameSetup` has: a deck's id, its cards, or a kind of random one
     */
    Settled settle(JsonElement deck, JsonObject setup, boolean ai);

    /** A deck that stays the same: its cards, and what others see of it (`lobbyDeck`). */
    record Settled(JsonElement deck, JsonObject look) { }

    /**
     * Sets up a draft and opens its first packs, which can take a while. IllegalArgumentException says
     * why it can't be drafted.
     *
     * @param setup  a `draftSetup`
     * @param people the seats of people, of the `size` there are
     */
    Draft draft(JsonObject setup, int size, Set<Integer> people);

    /** Ends a table's game as a draw. */
    void end(Table t);

    /** Ends a table's game with these seats as its winners, or as a draw without any. */
    void endWith(Table t, List<Integer> winners, String reason);

    /** The seats that won the game which has just ended at a table. */
    List<Integer> winners(Table t);

    /** Looks at a table's game, or changes it, as an extension's program asks (GameTools). */
    void change(Table t, Request r);

    /** Concedes for a seat of a table's game. */
    void concede(Table t, int seat);

    /** Has Forge's AI play a seat for the rest of the game. */
    void handToAi(Table t, int seat);
}
