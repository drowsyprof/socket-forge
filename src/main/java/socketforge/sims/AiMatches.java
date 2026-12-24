package socketforge.sims;

import forge.LobbyPlayer;
import forge.game.Game;
import forge.game.GameEndReason;
import forge.game.GameOutcome;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.Match;
import forge.game.player.RegisteredPlayer;
import forge.player.GamePlayerUtil;

import socketforge.game.AiProfiles;
import socketforge.game.GameStart;
import socketforge.game.MatchSetup;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Games between two of Forge's AIs, played off-screen as Forge's own simulator plays
 * one (forge-gui-desktop SimulateMatch.simulateSingleMatch): a Match of headless games
 * (Game.setNoGUIUser), each given GameRules' sim timeout and ended as a draw past it.
 */
public final class AiMatches {
    private AiMatches() { }

    /** Each game runs on this thread, so a game past its time can be left to stop on its own. */
    private static final ExecutorService GAMES = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "ai-match-game");
        t.setDaemon(true);
        return t;
    });

    /**
     * Plays one game between two AIs as a lobby would have it, and returns the seat that won, or -1
     * for a draw. The rules in Forge's settings count, not the lobby's own.
     */
    public static int playOne(GameStart start) throws InterruptedException {
        MatchSetup how = start.how();
        GameRules rules = new GameRules(how.base() != null ? how.base() : GameType.Constructed);
        rules.setGamesPerMatch(1);
        rules.setAppliedVariants(how.variants());
        List<RegisteredPlayer> players = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            RegisteredPlayer p = how.seat(start.decks().get(i), i, 2, true);
            p.setPlayer(GamePlayerUtil.createAiPlayer(start.seats().get(i).name(), AiProfiles.chosen(start.seats().get(i).aiProfile())));
            players.add(p);
        }
        String label = start.seats().get(0).name() + " vs " + start.seats().get(1).name();
        Played p = play(new Match(rules, players, label), rules.getSimTimeout(), label);
        System.out.printf("Forge's AIs: %s: %s, turn %d.%n", label, p.winner() == null ? "a draw" : p.winner().getName() + " won", p.turn());
        for (int i = 0; i < 2; i++) if (players.get(i).getPlayer() == p.winner()) return i;
        return -1;
    }

    /**
     * What one game came to: the winner, or null for a draw; its last turn; how it ended (Forge's
     * GameEndReason, or "no outcome"); why the loser lost (Forge's GameLossReason: LifeReachedZero,
     * Milled, Poisoned...), or null; whether it ran past its time or failed, each counted a draw.
     */
    record Played(LobbyPlayer winner, int turn, String how, String lost, boolean timedOut, boolean failed) { }

    /**
     * Plays the match's next game off-screen, ended as a draw past timeoutSeconds or when it fails.
     * label names the game in the log.
     */
    static Played play(Match match, int timeoutSeconds, String label) throws InterruptedException {
        Game g = match.createGame();
        g.setNoGUIUser();
        Future<?> f = GAMES.submit(() -> match.startGame(g));
        boolean timedOut = false, failed = false;
        try {
            f.get(timeoutSeconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            System.out.printf("AI match: %s ran past %d s, a draw.%n", label, timeoutSeconds);
            timedOut = true;
            g.setGameOver(GameEndReason.Draw);
            try { f.get(30, TimeUnit.SECONDS); } catch (TimeoutException | java.util.concurrent.ExecutionException ignored) { f.cancel(true); }
        } catch (java.util.concurrent.ExecutionException e) {
            System.err.println("AI match: a game of " + label + " failed, a draw:");
            e.getCause().printStackTrace();
            failed = true;
            g.setGameOver(GameEndReason.Draw);
        }
        GameOutcome o = g.getOutcome();
        LobbyPlayer winner = o == null || o.isDraw() || timedOut || failed ? null : o.getWinningLobbyPlayer();
        String lost = null;
        if (winner != null) for (var e : o) {
            var po = e.getValue().getOutcome();
            if (po != null && po.lossState != null) { lost = po.lossState.name(); break; }
        }
        return new Played(winner, o == null ? 0 : o.getLastTurnNumber(), o == null ? "no outcome" : String.valueOf(o.getWinCondition()), lost, timedOut, failed);
    }
}
