package socketforge.adventure;

import com.google.gson.JsonObject;
import forge.game.GameView;
import socketforge.game.Games;
import socketforge.game.Tables;
import socketforge.play.WebGuiGame;
import socketforge.players.Session;
import socketforge.protocol.Request;

/**
 * The duels of Forge's Adventure, when it runs this process and starts the matches: this server only
 * seats the player. Elsewhere it does nothing but say so.
 */
public final class AdventureDuels {
    private final Tables tables;
    private final Games games;
    private final boolean here;

    public AdventureDuels(Tables tables, Games games, boolean here) { this.tables = tables; this.games = games; this.here = here; }

    /** True when another Forge front end (Adventure) runs this process and starts the matches. */
    public boolean here() { return here; }

    /** Whether a start is refused because this server plays only Adventure's duels, having told the seat so. */
    public boolean refuses(Request from) {
        if (here) from.error("This host plays Adventure's duels. Start one from the Adventure window.", "setupFailed");
        return here;
    }

    /** The next game of the Adventure match just played, waiting on nextSoloGame; null when none. */
    private volatile Runnable next;

    /**
     * A new seat for a match the front end is about to start: the IGuiGame to give Forge for the
     * human player. The browser is told a game started, as for one of ours.
     *
     * @param afterFinish given the finished game's view after each game's gameover message is sent;
     *     between the games of a match (an Adventure boss's best of three), only once the page asks
     *     for the next game (nextSoloGame), as Forge's win/lose screen waits for its Continue
     */
    public forge.gui.interfaces.IGuiGame seat(java.util.function.Consumer<GameView> afterFinish) {
        for (WebGuiGame old : tables.main.games) if (old != null) old.cancelQuestions();
        games.forget(tables.main);
        next = null;
        Session first = tables.session(0);
        WebGuiGame g = new WebGuiGame(first, games.nextNumber(), -1, null);
        for (Session x : tables.main.sessions) x.setGame(games.number());
        g.setAfterFinish(() -> {
            GameView v = g.getGameView();
            boolean over;
            try { over = v == null || v.isMatchOver(); } catch (RuntimeException e) { over = true; }
            if (over) { next = null; afterFinish.accept(v); return; }
            // Forge would start the match's next game now (DuelBridge); the page would miss it and
            // Adventure would wait on it. nextSoloGame starts it, and the page hears it started.
            next = () -> {
                for (Session x : tables.main.sessions) {
                    x.forget("gameOver");
                    x.forget("state");
                    x.forget("prompt");
                    x.forgetPrefix("ask:");
                }
                g.nextGameOfMatch();
                JsonObject started = new JsonObject();
                started.addProperty("type", "started");
                started.addProperty("game", g.gameId());
                tables.main.sendAll(started);
                afterFinish.accept(v);
            };
        });
        tables.main.plan = null;
        tables.main.games = new WebGuiGame[]{g};
        JsonObject started = new JsonObject();
        started.addProperty("type", "started");
        started.addProperty("game", g.gameId());
        first.send(started);
        return g;
    }

    /** Starts the Adventure match's next game (seat). */
    public void nextGame(Request from) {
        Runnable start = next;
        next = null;
        if (start == null) { from.error("There is no next game in this match.", "setupFailed"); return; }
        start.run();
    }
}
