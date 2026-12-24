package socketforge.solo.gauntlet;

import com.google.gson.JsonObject;
import forge.deck.Deck;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.GameView;
import forge.player.GamePlayerUtil;
import socketforge.Host;
import socketforge.decks.IllegalDeck;
import socketforge.game.MatchSetup;
import socketforge.game.SeatPlan;
import socketforge.play.WebGuiGame;
import socketforge.protocol.Json;
import socketforge.protocol.Messages;
import socketforge.protocol.Request;
import socketforge.protocol.Role;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Forge's gauntlets (Gauntlets): starting, playing and recording them, as Forge's gauntlet screens do.
 *
 * <p>One of Forge's modes (docs/protocol.md, Forge's modes).
 */
public final class GauntletRunner {
    private final Host host;

    public GauntletRunner(Host host) { this.host = host; }

    /** Forge's gauntlets on disk (Gauntlets). */
    private final Gauntlets gauntlets = new Gauntlets();

    /**
     * The gauntlet being played: Forge's GauntletData, the game of it now running, and what the
     * gauntlet does after the last game (null while a game runs).
     */
    private static final class GauntletRun {
        final forge.gamemodes.gauntlet.GauntletData data;
        final int gamesPerMatch;
        volatile int gameNo = -1;
        volatile GauntletProgress.Outcome outcome;
        List<Deck> decks;
        MatchSetup how;
        GauntletRun(forge.gamemodes.gauntlet.GauntletData data, int gamesPerMatch) {
            this.data = data; this.gamesPerMatch = gamesPerMatch;
        }
    }
    public volatile GauntletRun gauntletRun;

    /** A gauntlet message's number of games per round: 1, 3 or 5 (Forge's choices), else Forge's preference. */
    private static int gamesPerMatch(JsonObject m) {
        if (!m.has("gamesPerMatch") || m.get("gamesPerMatch").isJsonNull()) return Gauntlets.gamesPerMatch();
        int n = m.get("gamesPerMatch").getAsInt();
        if (n != 1 && n != 3 && n != 5) throw new IllegalArgumentException("A round is 1, 3 or 5 games.");
        return n;
    }
    /** startGauntlet: a new quick, quick Commander, custom or contest gauntlet, saved by Forge, and its first round. */
    private void startGauntlet(JsonObject m, Request from) {
        String kind = Json.text(m, "kind");
        if (kind == null) throw new IllegalArgumentException("A gauntlet needs a kind: quick, commander, custom or contest.");
        // A custom gauntlet is a Commander gauntlet when the message says so (Forge's Custom Commander Gauntlet).
        boolean commander = kind.equals("commander")
            || kind.equals("custom") && m.has("commander") && m.get("commander").isJsonPrimitive() && m.get("commander").getAsBoolean();
        String deckId = Json.text(m, "deck");
        if (deckId == null) throw new IllegalArgumentException("Choose your deck for the gauntlet.");
        Deck user = host.catalog().get(deckId, commander ? "commander" : "constructed", null);
        int games = gamesPerMatch(m);
        gauntletRun = null;
        host.setupAsker().cancel();
        host.onSetupThread(from, () -> {
            try {
                forge.gamemodes.gauntlet.GauntletData gd = switch (kind) {
                    case "quick", "commander" -> {
                        List<String> types = new ArrayList<>();
                        if (m.has("deckTypes") && m.get("deckTypes").isJsonArray()) m.getAsJsonArray("deckTypes").forEach(e -> types.add(e.getAsString()));
                        int opponents = m.has("opponents") ? m.get("opponents").getAsInt() : GauntletProgress.MIN_OPPONENTS;
                        if (commander) checkCommanderDeck(user);
                        yield gauntlets.quick(user, opponents, types, commander);
                    }
                    case "custom" -> {
                        // Each opponent's deck, in round order, from the deck gallery; a Commander gauntlet's keep to Commander's deck rules.
                        if (!m.has("decks") || !m.get("decks").isJsonArray()) throw new IllegalArgumentException("Choose a deck for each opponent.");
                        List<Deck> opponents = new ArrayList<>();
                        for (var e : m.getAsJsonArray("decks")) {
                            if (!e.isJsonPrimitive()) throw new IllegalArgumentException("An opponent's deck is not a deck id.");
                            opponents.add(host.catalog().get(e.getAsString(), commander ? "commander" : "constructed", null));
                        }
                        GauntletProgress.checkCustom(opponents.size());
                        if (commander) { checkCommanderDeck(user); for (Deck d : opponents) checkCommanderDeck(d); }
                        yield gauntlets.custom(user, opponents, commander);
                    }
                    case "contest" -> {
                        String contest = Json.text(m, "contest");
                        if (contest == null) throw new IllegalArgumentException("Choose one of Forge's gauntlet contests.");
                        yield gauntlets.contest(contest, user);
                    }
                    default -> throw new IllegalArgumentException("Unknown kind of gauntlet: " + kind + ".");
                };
                System.out.printf("Gauntlet %s: %s against %d opponents.%n", gd.getName(), user.getName(), gd.getDecks().size());
                playRound(new GauntletRun(gd, games), from);
            } catch (IllegalDeck e) {
                from.error(e.getMessage(), "illegalDeck");
            } catch (Exception e) {
                System.err.println("Could not start the gauntlet:");
                e.printStackTrace();
                from.error("Could not start the gauntlet: " + e.getMessage(), "setupFailed");
            }
        });
    }

    /** A Commander gauntlet's deck keeps to Commander's deck rules. */
    private static void checkCommanderDeck(Deck d) {
        String p = GameType.Commander.getDeckFormat().getDeckConformanceProblem(d);
        if (p != null) throw new IllegalDeck("Not legal for Commander. " + d.getName() + ": " + p);
    }

    /**
     * playGauntlet: the next game of a saved gauntlet. In the middle of a round's match, the match's
     * next game; otherwise the round after the last completed one, as Forge's load screen starts it.
     * A saved gauntlet with no deck of the player's takes `deck`, as Forge asks for one.
     */
    private void playGauntlet(JsonObject m, Request from) {
        String name = Json.text(m, "name");
        GauntletRun run = gauntletRun;
        String deckId = Json.text(m, "deck");
        int games = gamesPerMatch(m);
        host.setupAsker().cancel();
        if (run != null && run.data.getName().equals(name) && run.outcome == GauntletProgress.Outcome.NEXT_GAME) {
            run.outcome = null;
            host.onSetupThread(from, () -> {
                try {
                    var outcomes = host.mainTable().match.getMatch();
                    int played = outcomes.getOutcomes().size(), won = outcomes.getGamesWonBy(GamePlayerUtil.getGuiPlayer());
                    host.continueMatch(run.decks, run.how);
                    run.gameNo = host.gameNo();
                    watchGauntletGame(run, won, played - won);
                } catch (Exception e) {
                    System.err.println("Could not start the round's next game:");
                    e.printStackTrace();
                    from.error("Could not start the next game: " + e.getMessage(), "setupFailed");
                }
            });
            return;
        }
        gauntletRun = null;
        host.onSetupThread(from, () -> {
            try {
                forge.gamemodes.gauntlet.GauntletData gd = run != null && run.data.getName().equals(name) && run.outcome == GauntletProgress.Outcome.NEXT_ROUND
                    ? run.data : gauntlets.load(name);
                if (deckId != null && gd.getUserDeck() == null) {
                    Deck user = host.catalog().get(deckId, gd.isCommanderGauntlet() ? "commander" : "constructed", null);
                    gd.setUserDeck(user);
                    forge.gamemodes.gauntlet.GauntletIO.saveGauntlet(gd);
                }
                if (gd.getUserDeck() == null) throw new IllegalArgumentException(name + " has no deck of yours: choose one.");
                playRound(new GauntletRun(gd, games), from);
            } catch (Exception e) {
                System.err.println("Could not continue the gauntlet:");
                e.printStackTrace();
                from.error("Could not continue the gauntlet: " + e.getMessage(), "setupFailed");
            }
        });
    }

    /**
     * A gauntlet's round: the player's deck in the first seat against the round's opponent, Forge's AI,
     * in a match of the round's games under GameType Gauntlet or CommanderGauntlet, as
     * GauntletData.startRound starts it (Commander applied as a variant for a Commander gauntlet).
     */
    private void playRound(GauntletRun run, Request from) throws InterruptedException {
        var gd = run.data;
        if (gd.isCommanderGauntlet()) checkCommanderDeck(gd.getUserDeck());
        Deck opponent = gd.getDecks().get(gd.getCompleted());
        JsonObject seatsJson = new JsonObject();
        seatsJson.addProperty("deck", "gauntlet");
        com.google.gson.JsonArray opps = new com.google.gson.JsonArray();
        opps.add("gauntlet");
        seatsJson.add("opponents", opps);
        EnumSet<GameType> variants = gd.isCommanderGauntlet() ? EnumSet.of(GameType.Commander) : EnumSet.noneOf(GameType.class);
        run.how = new MatchSetup(variants, null, true, null, -1, null, null);
        run.decks = List.of(gd.getUserDeck(), opponent);
        GameRules rules = new GameRules(gd.isCommanderGauntlet() ? GameType.CommanderGauntlet : GameType.Gauntlet);
        rules.setGamesPerMatch(run.gamesPerMatch);
        gauntletRun = run;
        host.replaceGame(SeatPlan.from(seatsJson), run.decks, run.how, null, rules, null);
        run.gameNo = host.gameNo();
        watchGauntletGame(run, 0, 0);
    }

    /**
     * Tells the first seat where the gauntlet stands as its game starts, and hears the game's end.
     * won, lost: the round's games so far.
     */
    private void watchGauntletGame(GauntletRun run, int won, int lost) {
        WebGuiGame first = host.mainTable().games.length > 0 ? host.mainTable().games[0] : null;
        if (first == null) return;
        int gameNo = run.gameNo;
        first.setAfterFinish(() -> {
            try { gauntletGameOver(run, gameNo, first.getGameView()); }
            catch (RuntimeException e) { System.err.println("Could not record the gauntlet's game:"); e.printStackTrace(); }
        });
        host.session(0).send(gauntletMessage(run, first.gameId(), won, lost, null));
    }

    /**
     * After a gauntlet's game, what GauntletWinLoseController.showOutcome does: the round's record,
     * and at the end of its match the next round saved, or the gauntlet ended (a quick one's save
     * deleted, any other reset). A game cut off by another start isn't counted.
     */
    private void gauntletGameOver(GauntletRun run, int gameNo, GameView g) {
        if (gauntletRun != run || run.gameNo != gameNo || g == null) return;
        var gd = run.data;
        forge.LobbyPlayer me = GamePlayerUtil.getGuiPlayer();
        if (gd.getEventRecords() == null) gd.setEventRecords(new ArrayList<>());
        List<String> records = gd.getEventRecords();
        while (records.size() < gd.getDecks().size()) records.add("");
        int won = g.getGamesWonBy(me), before = g.getNumPlayedGamesInMatch();
        var after = GauntletProgress.afterGame(gd.getName(), gd.getCompleted(), gd.getDecks().size(), won, before, g.isMatchOver(), g.isMatchWonBy(me));
        records.set(gd.getCompleted(), after.record());
        gd.setCompleted(after.completed());
        JsonObject msg = gauntletMessage(run, host.mainTable().lastGameId, won, before + 1 - won, after.outcome());
        switch (after.outcome()) {
            case NEXT_GAME -> { } // Forge saves only at the end of a match.
            case NEXT_ROUND -> { gd.stamp(); forge.gamemodes.gauntlet.GauntletIO.saveGauntlet(gd); }
            case COMPLETE, FAILED -> {
                if (after.deleteSave()) forge.gamemodes.gauntlet.GauntletIO.getGauntletFile(gd).delete();
                else gd.reset();
            }
        }
        run.outcome = after.outcome();
        System.out.printf("Gauntlet %s: %s, %s.%n", gd.getName(), after.record(), after.outcome().code);
        host.session(0).send(msg);
    }

    /** The gauntlet message: the gauntlet, its round and match so far, and after a game what comes next. */
    private static JsonObject gauntletMessage(GauntletRun run, String game, int won, int lost, GauntletProgress.Outcome outcome) {
        var gd = run.data;
        JsonObject m = Gauntlets.summary(gd);
        m.addProperty("type", "gauntlet");
        m.addProperty("key", "gauntlet");
        m.addProperty("game", game);
        int round = outcome == null || outcome == GauntletProgress.Outcome.NEXT_GAME ? gd.getCompleted() : gd.getCompleted() - 1;
        m.addProperty("round", round);
        m.addProperty("gamesPerMatch", run.gamesPerMatch);
        JsonObject games = new JsonObject();
        games.addProperty("won", won);
        games.addProperty("lost", lost);
        m.add("games", games);
        if (outcome != null) m.addProperty("outcome", outcome.code);
        return m;
    }
    /** quitGauntlet: leaving between two games of a round's match abandons the gauntlet (GauntletWinLoseController.actionOnQuit). */
    private void quitGauntlet() {
        GauntletRun run = gauntletRun;
        gauntletRun = null;
        if (run != null && run.outcome == GauntletProgress.Outcome.NEXT_GAME) run.data.reset();
    }

    public void register(Messages messages) {
        messages.on(List.of("listGauntlets", "startGauntlet", "playGauntlet", "quitGauntlet", "deleteGauntlet", "renameGauntlet"), Role.ADMIN, this::message);
    }

    /** The messages for Forge's gauntlets (Messages, after the host's checks of who may send them). */
    void message(Request r) {
        JsonObject m = r.message;
        switch (r.type) {
            case "listGauntlets" -> {
                try { r.send(gauntlets.listJson()); }
                catch (RuntimeException | LinkageError e) { System.err.println("Could not read Forge's gauntlets: " + e); r.error("Could not read Forge's gauntlets: " + e.getMessage(), "gauntletFailed"); }
            }
            case "startGauntlet", "playGauntlet" -> {
                if (!host.mayStart(r)) return;
                try { if (r.type.equals("startGauntlet")) startGauntlet(m, r); else playGauntlet(m, r); }
                catch (IllegalDeck e) { r.error(e.getMessage(), "illegalDeck"); }
                catch (IllegalArgumentException e) { r.error(e.getMessage(), "setupFailed"); }
            }
            case "quitGauntlet" -> quitGauntlet();
            case "deleteGauntlet" -> {
                try { gauntlets.delete(Json.text(m, "name")); }
                catch (IllegalArgumentException | IllegalStateException e) { r.error(e.getMessage(), "gauntletFailed"); }
                r.send(gauntlets.listJson());
            }
            case "renameGauntlet" -> {
                GauntletRun run = gauntletRun;
                try { gauntlets.rename(Json.text(m, "name"), Json.text(m, "to"), run == null ? null : run.data); }
                catch (IllegalArgumentException | IllegalStateException e) { r.error(e.getMessage(), "gauntletFailed"); }
                r.send(gauntlets.listJson());
            }
            default -> throw new IllegalArgumentException("Not a message for GauntletRunner: " + r.type);
        }
    }
}
