package socketforge.game;

import com.google.gson.JsonObject;
import forge.deck.Deck;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.GameView;
import forge.game.player.RegisteredPlayer;
import forge.gamemodes.match.HostedMatch;
import forge.interfaces.IGameController;
import forge.player.GamePlayerUtil;
import socketforge.decks.DeckCatalog;
import socketforge.forge.HeadlessGui;
import socketforge.forge.UiThread;
import socketforge.play.WebGuiGame;
import socketforge.players.Session;
import socketforge.protocol.Json;
import socketforge.records.GameRecorder;
import socketforge.settings.ForgeSettings;

import java.util.ArrayList;
import java.util.List;

/**
 * Starts Forge's games at the tables, goes on with their matches and ends them. The lobbies' games
 * (ForgeLobbyGames), the admin's own (SoloGames) and every mode's come through here.
 */
public final class Games {
    private final Tables tables;
    private final DeckCatalog catalog;
    /** Records each game as it is played. */
    private final GameRecorder records;

    public Games(Tables tables, DeckCatalog catalog, GameRecorder records) { this.tables = tables; this.catalog = catalog; this.records = records; }

    /** Forge's "enforce deck legality" preference for each match the host starts (DeckLegality); never saved. */
    private final DeckLegality deckLegality = new DeckLegality(
        () -> forge.model.FModel.getPreferences().getPrefBoolean(forge.localinstance.properties.ForgePreferences.FPref.ENFORCE_DECK_LEGALITY),
        on -> forge.model.FModel.getPreferences().setPref(forge.localinstance.properties.ForgePreferences.FPref.ENFORCE_DECK_LEGALITY, String.valueOf(on)));

    /** The games started so far, at every table: the newest one's number. */
    private int count;

    /** The thread the lobbies' games are started on. What Forge asks the admin holds up a thread of its own (Main), and not this one. */
    private final java.util.concurrent.ExecutorService setup = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "SocketForge-Setup");
        t.setDaemon(true);
        return t;
    });

    /** Runs work on the thread that starts the lobbies' games. */
    public void onSetupThread(Runnable work) { setup.execute(work); }

    /** The number of the game started last, at any table. */
    public int number() { return count; }

    /** A number for a game Forge started itself (AdventureDuels). */
    public int nextNumber() { return ++count; }

    /**
     * Ends the game at a table, if one is running, and starts one with these seats and decks (one deck
     * per seat). Connections' seats each get a WebGuiGame on their seat's session; Forge's AI plays
     * the rest.
     *
     * @param puzzle the puzzle the game plays (startPuzzle), or null
     * @param matchRules the match's rules (a gauntlet round's GameType and number of games), or null for a single game
     * @param starter starts the match instead, on Forge's UI thread, for a mode Forge starts its own matches for
     *     (Planar Conquest's ConquestController.startBattle): it gets the first seat's view and returns the match; or null
     */
    public synchronized void replace(Table t, SeatPlan unnamed, List<Deck> decks, MatchSetup how, PuzzleStart puzzle, GameRules matchRules,
                 java.util.function.Function<WebGuiGame, HostedMatch> starter) throws InterruptedException {
        // Any other start ends a match of several games: `next` has nothing to continue.
        if (!(how.tuning() instanceof LobbyMatch)) t.run = null;
        endRunning(t);
        forget(t);
        SeatPlan seats = SeatLooks.apply(t, unnamed, decks, how, catalog.campaign());
        t.art.setBackground(null);
        t.art.setVariants(how.variants().stream().map(v -> Variants.code(v.name())).filter(java.util.Objects::nonNull).toList());
        t.art.setPuzzle(puzzle == null ? null : puzzle.info().toJson());
        int gameNo = ++count;
        for (Session x : t.sessions) x.setGame(gameNo);
        WebGuiGame[] next = new WebGuiGame[seats.size()];
        forge.LobbyPlayer[] lobby = lobbyPlayers(t, seats, gameNo, how, next);
        // A game between Forge's AIs is watched from the first seat, through a view Forge plays no player for.
        WebGuiGame watcher = null;
        if (seats.onlyAis()) {
            watcher = new WebGuiGame(t.session(0), gameNo, how.teams() == null ? -1 : how.teams()[0], lobby[0]);
            watcher.watchAs(seats.get(0).name());
            next[0] = watcher;
        }
        // Open seats start unclaimed; whoever held one in the last game claims again (the app's claims).
        tables.gameStarted(t, seats);
        String[] names = new String[seats.size()];
        for (int i = 0; i < names.length; i++) names[i] = decks.get(i).getName();
        t.deckNames = names;
        t.matchPlan = seats;
        announce(t, seats, decks, how, gameNo, next);
        WebGuiGame spectator = watcher;
        UiThread.post(() -> SetupFailure.guard(() -> {
            // Forge's deck legality between games: off for a lobby match with no deck rules (Open), else the player's own (DeckLegality).
            deckLegality.forMatch(noDeckRules(how));
            if (starter == null) { startMatch(t, seats, decks, how, puzzle, matchRules, gameNo, lobby, next, spectator); return; }
            useRules(how, null);
            t.match = starter.apply(next[0]);
            t.registered = t.match == null || t.match.getMatch() == null ? new RegisteredPlayer[0] : t.match.getMatch().getPlayers().toArray(new RegisteredPlayer[0]);
            System.out.printf("Game %d started: %s vs %s.%n", gameNo, seats.get(0).name(), seats.size() > 1 ? seats.get(1).name() : "?");
        }, message -> startFailed(t, message)));
    }

    /**
     * Ends the game running at a table, if any, before another starts there: every seat we play
     * concedes, then the game ends for whoever is left.
     */
    private void endRunning(Table t) throws InterruptedException {
        WebGuiGame[] old = t.games;
        WebGuiGame oldFirst = null;
        for (WebGuiGame o : old) if (o != null) { o.cancelQuestions(); if (oldFirst == null) oldFirst = o; }
        GameView oldView = oldFirst == null ? null : oldFirst.getGameView();
        if (oldView != null && !oldView.isGameOver()) {
            // Every seat we play concedes, then the game ends for everyone: with several of Forge's
            // AIs left, they would otherwise play it on to the end in the background.
            HostedMatch oldMatch = t.match;
            UiThread.post(() -> {
                // A watching view plays no seat, so it has nothing to concede.
                for (WebGuiGame o : old) if (o != null && !o.watchesOnly()) { IGameController c = o.getGameController(); if (c != null) c.concede(); }
                endForEveryone(oldMatch, forge.game.GameEndReason.AllHumansLost);
            });
            if (!oldFirst.awaitFinished(5000)) System.err.println("Old game did not finish within 5 seconds; starting anyway.");
        }
    }

    /** Forge's player for each seat, with the view of each connection's seat put in `next`. */
    private forge.LobbyPlayer[] lobbyPlayers(Table t, SeatPlan seats, int gameNo, MatchSetup how, WebGuiGame[] next) {
        int n = seats.size();
        forge.LobbyPlayer[] lobby = new forge.LobbyPlayer[n];
        boolean guiPlayerUsed = false;
        for (int i = 0; i < n; i++) {
            SeatPlan.Seat s = seats.get(i);
            if (s.connected()) {
                // The first seat we play at the main table is Forge's own GUI player, as in a one-seat game; the
                // others get their own, as does every seat at a match's tables, whose games run beside it.
                if (!guiPlayerUsed && t.isMain()) {
                    lobby[i] = GamePlayerUtil.getGuiPlayer();
                    lobby[i].setName(s.name());
                    guiPlayerUsed = true;
                } else {
                    lobby[i] = new forge.player.LobbyPlayerHuman(s.name());
                }
                next[i] = seatGui(t, seats, i, gameNo, how, lobby[i]);
            } else {
                lobby[i] = GamePlayerUtil.createAiPlayer(s.name(), AiProfiles.chosen(s.aiProfile()));
            }
        }
        return lobby;
    }

    /** A game's number, id and seats, set at its table and told to every seat before Forge starts it. */
    private void announce(Table t, SeatPlan seats, List<Deck> decks, MatchSetup how, int gameNo, WebGuiGame[] next) {
        for (WebGuiGame g : next) if (g != null) g.setTable(next);
        t.plan = seats;
        t.games = next;
        t.lastGameId = records.startRecording(t, seats, t.deckNames, decks, how, gameNo, next);
        JsonObject started = new JsonObject();
        started.addProperty("type", "started");
        started.addProperty("game", t.lastGameId);
        t.sendAll(started);
        tables.sendSeats(t);
    }

    /** Builds each seat's player and the match's rules as Forge's lobby does, and starts the match. On Forge's UI thread. */
    private static void startMatch(Table t, SeatPlan seats, List<Deck> decks, MatchSetup how, PuzzleStart puzzle, GameRules matchRules,
                                   int gameNo, forge.LobbyPlayer[] lobby, WebGuiGame[] next, WebGuiGame spectator) {
        int n = seats.size();
        boolean watched = seats.onlyAis();
        List<RegisteredPlayer> players = new ArrayList<>();
        java.util.Map<RegisteredPlayer, forge.gui.interfaces.IGuiGame> guis = new java.util.HashMap<>();
        for (int i = 0; i < n; i++) {
            RegisteredPlayer rp = how.seat(decks.get(i), i, n, !seats.get(i).connected());
            if (how.tuning() != null) how.tuning().seat(i, rp);
            // How the seat starts beyond its deck (SeatStart): its hand, life and starting cards.
            SeatStarts.apply(seats.get(i).start(), rp, how.added());
            rp.setPlayer(lobby[i]);
            // A puzzle's hands are its own: no opening hand is drawn (PuzzleScreen).
            if (puzzle != null) rp.setStartingHand(0);
            players.add(rp);
            if (next[i] != null && next[i] != spectator) guis.put(rp, next[i]);
        }
        t.registered = players.toArray(new RegisteredPlayer[0]);
        // With no human seat, Socket Forge starts each game itself (WatchedMatch).
        t.match = watched ? new WatchedMatch() : new HostedMatch();
        // With no human seat, Forge plays AI against AI and asks its GUI for a view to watch with
        // (HostedMatch.startGame); it paces the AI's moves for watching (FControlGamePlayback).
        GameRules rules = matchRules != null ? matchRules : new GameRules(puzzle != null ? GameType.Puzzle : how.base() != null ? how.base() : GameType.Constructed);
        // The lobby's rules, or Options' (GameRulesChoice).
        useRules(how, rules);
        if (how.tuning() != null) how.tuning().rules(rules);
        if (how.tuning() != null) {
            // A mode's own setup as the first turn starts (MatchTuning.started).
            HostedMatch hm = t.match;
            MatchTuning tuning = how.tuning();
            hm.setStartGameHook(() -> {
                tuning.started(hm.getGame());
                if (t.hooks != null) t.hooks.firstTurn();
            });
        }
        if (puzzle != null) {
            // As Forge's PuzzleScreen: one game, the puzzle's board put in place as it starts, and a win saved as solved.
            rules.setGamesPerMatch(1);
            HostedMatch hm = t.match;
            hm.setStartGameHook(() -> puzzle.forge().applyToGame(hm.getGame()));
            hm.setEndGameHook(() -> {
                forge.game.Game g = hm.getGame();
                if (g != null && g.getOutcome() != null) puzzle.forge().savePuzzleSolve(g.getOutcome().isWinner(GamePlayerUtil.getGuiPlayer()));
            });
        }
        if (watched) {
            HeadlessGui.setNextGuiGame(spectator);
            // Ours are single games. With no human seat, Forge plays the match's next game on its own
            // once one ends (HostedMatch.startGame: "let AI decide next game"); a won game ends a
            // one-game match and leaves the result showing, and WatchedMatch ends it after a draw.
            rules.setGamesPerMatch(1);
        }
        try {
            t.match.startMatch(rules, how.variants(), players, guis, null);
        } finally {
            HeadlessGui.setNextGuiGame(null);
        }
        // With a human seat, its view did this as Forge made the game (seatGui).
        if (watched) SharedRules.keep(t.match.getGame(), rules(how));
        List<String> table = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            String who = seats.get(i).player().code();
            if (lobby[i] instanceof forge.ai.LobbyPlayerAi ai) who += " " + ai.getAiProfile();
            table.add(seats.get(i).name() + " (" + who + ", " + decks.get(i).getName() + ")");
        }
        System.out.printf("Game %d started: %s.%n", gameNo, String.join(" vs ", table));
    }

    /**
     * Starts the next game of a table's match, as Forge's Continue does after a game
     * (HostedMatch.continueMatch). Each game gets fresh views, so it has its own game number and game
     * record, as a new game would.
     */
    public synchronized void next(Table t, List<Deck> decks, MatchSetup how) {
        HostedMatch hm = t.match;
        RegisteredPlayer[] regs = t.registered;
        SeatPlan seats = t.matchPlan;
        if (hm == null || seats == null || hm.getMatch() == null || hm.getMatch().isMatchOver()) throw new IllegalStateException("No match to continue.");
        for (WebGuiGame o : t.games) if (o != null) o.cancelQuestions();
        forget(t);
        int n = seats.size(), gameNo = ++count;
        for (Session x : t.sessions) x.setGame(gameNo);
        WebGuiGame[] next = new WebGuiGame[n];
        for (int i = 0; i < n; i++) if (seats.get(i).connected()) next[i] = seatGui(t, seats, i, gameNo, how, regs[i].getPlayer());
        tables.gameStarted(t, seats);
        announce(t, seats, decks, how, gameNo, next);
        UiThread.post(() -> SetupFailure.guard(() -> {
            java.util.Map<RegisteredPlayer, forge.gui.interfaces.IGuiGame> guis = new java.util.HashMap<>();
            for (int i = 0; i < n; i++) if (next[i] != null) guis.put(regs[i], next[i]);
            setMatchGuis(hm, guis);
            deckLegality.forMatch(noDeckRules(how));
            useRules(how, null);
            if (hm instanceof WatchedMatch w) w.nextGame(); else hm.continueMatch();
            System.out.printf("Game %d started: game %d of the match.%n", gameNo, hm.getMatch().getOutcomes().size() + 1);
        }, message -> startFailed(t, message)));
    }

    /** The rules a game is played by: its own, or the ones in Forge's settings. */
    private static GameRulesChoice rules(MatchSetup how) { return how.rules() != null ? how.rules() : ForgeSettings.defaultRules(); }

    private static boolean noDeckRules(MatchSetup how) { return how.allowIllegal() && how.tuning() instanceof LobbyMatch; }

    /** Puts a match's rules in place, right before Forge makes a game of it. */
    private static void useRules(MatchSetup how, GameRules match) {
        SharedRules.apply(rules(how));
        ForgeSettings.applyRules(rules(how), match);
    }

    /** The view for a connection's seat, with the seat's options (SeatPlan.Seat). */
    private WebGuiGame seatGui(Table t, SeatPlan seats, int i, int gameNo, MatchSetup how, forge.LobbyPlayer player) {
        SeatPlan.Seat s = seats.get(i);
        WebGuiGame gui = new WebGuiGame(t.session(i), gameNo, how.teams() == null ? -1 : how.teams()[i], player);
        // The person's own prompt settings, as their page last sent them (SeatPrompts).
        gui.setPersonal(t.session(i).personal);
        // Sideboarding between a match's games asks the seat's connection, unless the seat says not to
        // (`sideboarding`) or the lobby match is set not to sideboard (LobbyMatch).
        gui.setSideboarding(s.sideboarding() && !(how.tuning() instanceof LobbyMatch lm && !lm.sideboarding()));
        gui.setLimits(how.limits());
        // One of the seats is enough to keep the game to its rules.
        if (seats.seats().stream().filter(SeatPlan.Seat::connected).findFirst().orElse(null) == s) gui.setOnGame(g -> SharedRules.keep(g, rules(how)));
        gui.setOnSideboarded((mainCards, side) -> {
            Deck d = new Deck("sideboarded");
            d.getMain().add(mainCards);
            d.getOrCreate(forge.deck.DeckSection.Sideboard).add(side);
            records.seatCards(t, i, d);
        });
        return gui;
    }

    /**
     * A game that failed as Forge started it (SetupFailure): every page is told, so none waits on
     * it, and its game record is ended as abandoned.
     */
    private void startFailed(Table t, String message) {
        records.abandoned(t);
        t.sendAll(Json.error(message, "setupFailed"));
        Runnable told = t.whenStartFails;
        if (told != null) told.run();
    }

    /** Concedes for a seat whose player has left. */
    public void concede(Table t, int seat) {
        WebGuiGame gui = t.gameFor(seat);
        if (gui == null || gui.watchesOnly()) return;
        UiThread.post(() -> {
            IGameController c = gui.getGameController();
            if (c != null) c.concede();
            // A question still open gets Forge's default answer, so the game goes on without them.
            gui.ending();
        });
    }

    /**
     * Forge's AI takes a seat over for the rest of the game, as Forge's own server does it when a player
     * doesn't come back (FServerManager.convertToAI): a new AI controller, then the seat's waiting input
     * cleared so the game thread goes on.
     */
    public void handToAi(Table t, int seat) {
        HostedMatch hm = t.match;
        WebGuiGame gui = t.gameFor(seat);
        RegisteredPlayer rp = seat < t.registered.length ? t.registered[seat] : null;
        if (hm == null || gui == null || rp == null || t.plan.get(seat).player() == SeatPlan.Player.AI) return;
        t.plan = t.plan.handedToAi(seat);
        UiThread.post(() -> {
            forge.game.Game g = hm.getGame();
            if (g == null) return;
            for (forge.game.player.Player p : g.getPlayers()) {
                if (p.getRegisteredPlayer() != rp || !(p.getController() instanceof forge.player.PlayerControllerHuman human)) continue;
                p.dangerouslySetController(new forge.ai.PlayerControllerAi(g, p, new forge.ai.LobbyPlayerAi(p.getName(), null)));
                gui.handedToAi();
                human.getInputQueue().clearInputs();
            }
            for (WebGuiGame x : t.games) if (x != null) x.markDirty();
        });
        tables.sendSeats(t);
    }

    /**
     * Gives a match's next game its views. HostedMatch keeps the views it was started with for every
     * game of the match, in its private field {@code guis} (forge-gui HostedMatch, read again by
     * startGame for each game); a Forge upgrade that renames it fails here and in WebHostForgeTest.
     */
    static void setMatchGuis(HostedMatch hm, java.util.Map<RegisteredPlayer, forge.gui.interfaces.IGuiGame> guis) {
        try {
            java.lang.reflect.Field f = HostedMatch.class.getDeclaredField("guis");
            f.setAccessible(true);
            f.set(hm, guis);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Forge's HostedMatch has no guis field to give the next game its views", e);
        }
    }

    /**
     * Ends a table's game for everyone still in it, as a draw, if one is running: false when none is.
     * Forge's thread may be waiting on one of our questions, even before the game is set up (its
     * notices about the AI's decks); those are answered first, then the game ends once it exists.
     */
    public boolean end(Table at) {
        if (at.match == null) return false;
        HostedMatch hm = at.match;
        WebGuiGame[] current = at.games;
        for (WebGuiGame g : current) if (g != null) g.ending();
        Thread ender = new Thread(() -> {
            for (int i = 0; i < 100 && hm.getGame() == null; i++) {
                try { Thread.sleep(100); } catch (InterruptedException e) { return; }
            }
            // No one has lost: the game ends with no winner, as an agreed draw does (DrawOfferCoordinator).
            UiThread.post(() -> endForEveryone(hm, forge.game.GameEndReason.Draw));
        }, "SocketForge-EndGame");
        ender.setDaemon(true);
        ender.start();
        return true;
    }

    /**
     * Ends a match's game for everyone still in it, as Forge's own client does when the people in a
     * game leave it (AbstractGuiGame.concede: "Leaving after losing ends the game for everyone still
     * in it"): game over for the given reason, then the waiting inputs released.
     * Call on the UI thread.
     */
    static void endForEveryone(HostedMatch hm, forge.game.GameEndReason reason) {
        forge.game.Game g = hm == null ? null : hm.getGame();
        if (g == null || g.isGameOver()) return;
        g.getAction().invoke(() -> {
            // A draw marks everyone still in the game as drawing first, as Forge's agreed draw does
            // (DrawOfferCoordinator.resolve); without it, the players left are counted as winners.
            if (reason == forge.game.GameEndReason.Draw) for (forge.game.player.Player p : g.getPlayers()) p.intentionalDraw();
            g.setGameOver(reason);
            forge.gamemodes.match.DrawOfferCoordinator.releaseInputQueues(g);
        });
    }

    /**
     * Ends a table's game with these seats as its winners, as Forge ends one that a card wins: everyone
     * else loses, and the winners win by a spell's effect of this name (GameOutcome counts every player whose
     * outcome is a win). Without winners it is a draw.
     */
    public void endWith(Table t, List<Integer> winners, String reason) {
        HostedMatch hm = t.match;
        if (winners.isEmpty()) { end(t); return; }
        forge.game.Game g = hm == null ? null : hm.getGame();
        if (g == null || g.isGameOver()) return;
        List<RegisteredPlayer> won = winners.stream().map(i -> {
            if (i >= t.registered.length) throw new IllegalArgumentException("The game has no seat " + i + ".");
            return t.registered[i];
        }).toList();
        g.getAction().invoke(() -> {
            if (g.isGameOver()) return;
            for (forge.game.player.Player p : g.getRegisteredPlayers()) {
                if (won.contains(p.getRegisteredPlayer())) p.altWinBySpellEffect(reason);
                else if (p.getOutcome() == null) p.concede();
            }
            g.setGameOver(forge.game.GameEndReason.WinsGameSpellEffect);
            forge.gamemodes.match.DrawOfferCoordinator.releaseInputQueues(g);
        });
    }

    /** Drops what every seat of a table keeps from the last game, so a connection that joins doesn't get it. */
    public void forget(Table t) {
        for (Session s : t.sessions) {
            s.forget("gameOver");
            s.forget("state");
            s.forget("prompt");
            s.forget("seats");
            s.forget("gauntlet");
            s.forgetPrefix("ask:");
        }
    }
}
