package socketforge.solo;

import forge.gamemodes.match.HostedMatch;
import socketforge.Host;
import socketforge.adventure.AdventureDuels;
import socketforge.decks.IllegalDeck;
import socketforge.forge.SetupAsker;
import socketforge.game.GameStart;
import socketforge.game.Games;
import socketforge.game.MatchRun;
import socketforge.game.SeatDecks;
import socketforge.game.Table;
import socketforge.game.Tables;
import socketforge.protocol.Messages;
import socketforge.protocol.Request;
import socketforge.protocol.Role;

/** The admin's own games at the main table (`startSoloGame`), and ending or going on with whatever is played there. */
public final class SoloGames {
    private final Host host;
    private final Tables tables;
    private final Games games;
    private final SeatDecks seatDecks;
    private final SetupAsker setupAsker;
    private final AdventureDuels adventure;

    public SoloGames(Host host, Tables tables, Games games, SeatDecks seatDecks, SetupAsker setupAsker, AdventureDuels adventure) {
        this.host = host;
        this.tables = tables;
        this.games = games;
        this.seatDecks = seatDecks;
        this.setupAsker = setupAsker;
        this.adventure = adventure;
    }

    public void register(Messages messages) {
        messages.on("startSoloGame", Role.ADMIN, this::start);
        messages.on("nextSoloGame", Role.ADMIN, r -> { if (adventure.here()) adventure.nextGame(r); else next(r); });
        messages.on("endSoloGame", Role.ADMIN, r -> {
            if (adventure.here() || !games.end(tables.main)) r.error("No game is running to end.", "noGame");
        });
        messages.on("cancelSetup", Role.ADMIN, r -> {
            setupAsker.cancel();
            host.limited().cancelDraft();
        });
    }

    /** Starts a game. One in progress is conceded first, and the new one starts only after Forge reports the old one finished. */
    private void start(Request r) {
        if (!host.mayStart(r)) return;
        try {
            GameStart game = GameStart.read(r.message.getAsJsonObject("setup"), seatDecks, host.portraits());
            host.limited().endLimitedRun();
            host.endModeRuns();
            // A Sealed setup still waiting on a packet choice would hold this start up for good.
            setupAsker.cancel();
            tables.main.run = game.run();
            r.on(games::onSetupThread, () -> {
                try { games.replace(tables.main, game.seats(), game.decks(), game.how(), null, null, null); }
                catch (Exception e) { failed(r, e); }
            });
        }
        catch (IllegalDeck e) { r.error(e.getMessage(), "illegalDeck"); }
        catch (IllegalArgumentException e) { r.error(e.getMessage(), "setupFailed"); }
    }

    /** The match's next game, as Forge's Continue does after a game of a match (HostedMatch.continueMatch). */
    private void next(Request r) {
        Table t = tables.main;
        MatchRun run = t.run;
        HostedMatch hm = t.match;
        if (run == null || hm == null || hm.getMatch() == null || hm.getMatch().isMatchOver()
            || hm.getGame() != null && !hm.getGame().isGameOver()) {
            r.error("There is no next game in this match.", "noGame");
            return;
        }
        if (!host.mayStart(r)) return;
        r.on(games::onSetupThread, () -> {
            try { games.next(t, run.decks(), run.how()); }
            catch (Exception e) { failed(r, e); }
        });
    }

    private static void failed(Request r, Exception e) {
        System.err.println("Could not start a game:");
        e.printStackTrace();
        r.error("Could not start the game: " + e.getMessage(), "setupFailed");
    }
}
