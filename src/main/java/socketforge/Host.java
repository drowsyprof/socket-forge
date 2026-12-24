package socketforge;

import com.google.gson.JsonObject;
import forge.deck.Deck;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.GameView;
import forge.gamemodes.match.HostedMatch;
import socketforge.decks.DeckCatalog;
import socketforge.forge.HeadlessGui;
import socketforge.forge.SetupAsker;
import socketforge.game.MatchSetup;
import socketforge.game.PuzzleStart;
import socketforge.game.SeatPlan;
import socketforge.game.Table;
import socketforge.media.Portraits;
import socketforge.net.HttpServer;
import socketforge.play.WebGuiGame;
import socketforge.players.Session;
import socketforge.protocol.Request;
import socketforge.records.GameRecorder;
import socketforge.solo.limited.LimitedRunner;

import java.util.List;
import java.util.function.Function;

/**
 * What Main offers the classes that run Forge's modes for the admin (the runners), and GameRecorder.
 * They reach it only through this, so Main's own state stays private and what each class needs from
 * it is listed in one place.
 */
public interface Host {

    // ---------- Games and tables ----------

    /** Runs work on the thread that sets up the admin's own games. */
    void onSetupThread(Runnable work);

    /** As onSetupThread, for a request: it is finished when the work is. */
    default void onSetupThread(Request r, Runnable work) { r.on(this::onSetupThread, work); }

    /**
     * Whether the admin may start a game of their own at the main table now, having brought them back to
     * it. False, with an error sent, inside Adventure and while their lobby plays.
     */
    boolean mayStart(Request from);

    /** Starts a game at the main table, ending the one there. */
    void replaceGame(SeatPlan seats, List<Deck> decks, MatchSetup how) throws InterruptedException;

    /** As above, with a puzzle, the match's rules, or a mode that starts Forge's match itself (see Games.replace). */
    void replaceGame(SeatPlan seats, List<Deck> decks, MatchSetup how, PuzzleStart puzzle, GameRules matchRules,
                     Function<WebGuiGame, HostedMatch> starter) throws InterruptedException;

    /** As above, at a table. */
    void replaceGame(Table t, SeatPlan seats, List<Deck> decks, MatchSetup how, PuzzleStart puzzle, GameRules matchRules,
                     Function<WebGuiGame, HostedMatch> starter) throws InterruptedException;

    /** The next game of the main table's match. */
    void continueMatch(List<Deck> decks, MatchSetup how);

    /** The next game of a table's match. */
    void continueMatch(Table t, List<Deck> decks, MatchSetup how);

    /** Ends the main table's game, if any, and forgets it. */
    void forgetGame();

    /** Lets nextSoloGame continue this lobby-style match (a match of games started with decks as lists). */
    void playAsLobbyMatch(List<Deck> decks, MatchSetup how);

    /** The number of the game started last, at any table. */
    int gameNo();

    /** The main table, 0. */
    Table mainTable();

    /** Ends the limited run and gauntlet in progress: another game is starting. */
    void endModeRuns();

    /** Tells the modes a game ended: a limited round or a quest duel may be waiting on it. */
    void gameFinished(int gameNo, String firstSeatName, GameView view);

    // ---------- Forge's questions outside a game ----------

    /** Sends Forge's setup dialogs to the host's page. */
    SetupAsker setupAsker();

    /** Who answers Forge's dialogs outside a game from now on (HeadlessGui.setChooser); null for Forge's defaults. */
    void askThrough(HeadlessGui.Chooser chooser);

    // ---------- Seats and pages ----------

    /** A seat of the main table. */
    Session session(int seat);

    void sendAll(JsonObject m);

    void sendSeats();

    void sendDecks();

    // ---------- Shared parts ----------

    DeckCatalog catalog();

    Portraits portraits();

    GameRecorder records();

    LimitedRunner limited();

    /** Sends an event to the connections that asked to hear every table's. */
    void sendEvents(JsonObject m);
}
