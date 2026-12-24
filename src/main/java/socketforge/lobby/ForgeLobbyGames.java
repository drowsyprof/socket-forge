package socketforge.lobby;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameOutcome;
import forge.gamemodes.match.HostedMatch;
import socketforge.adventure.AdventureDuels;
import socketforge.decks.DeckCatalog;
import socketforge.decks.DeckEditing;
import socketforge.decks.IllegalDeck;
import socketforge.drafts.Draft;
import socketforge.drafts.ForgeDraft;
import socketforge.extensions.AddedCard;
import socketforge.game.AddedCards;
import socketforge.game.AiProfiles;
import socketforge.game.GameStart;
import socketforge.game.GameTools;
import socketforge.game.Games;
import socketforge.game.MatchRun;
import socketforge.game.MatchSetup;
import socketforge.game.SeatDecks;
import socketforge.game.SeatPlan;
import socketforge.game.Table;
import socketforge.game.Tables;
import socketforge.media.Portraits;
import socketforge.play.WebGuiGame;
import socketforge.players.Player;
import socketforge.protocol.Request;
import socketforge.settings.ForgeSettings;
import socketforge.sims.AiMatches;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Plays the lobbies' games on Forge, through Games. */
public final class ForgeLobbyGames implements LobbyGames {
    private final Tables tables;
    private final Games games;
    private final SeatDecks seatDecks;
    private final DeckCatalog catalog;
    private final Supplier<Portraits> portraits;
    private final AdventureDuels adventure;
    /** Plays the games between Forge's AIs, one after another, since each takes much of the computer's work. */
    private final ExecutorService aiGames = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ai-games");
        t.setDaemon(true);
        return t;
    });

    public ForgeLobbyGames(Tables tables, Games games, SeatDecks seatDecks, DeckCatalog catalog, Supplier<Portraits> portraits, AdventureDuels adventure) {
        this.tables = tables;
        this.games = games;
        this.seatDecks = seatDecks;
        this.catalog = catalog;
        this.portraits = portraits;
        this.adventure = adventure;
    }

    @Override public JsonObject checkedSetup(JsonObject setup) {
        MatchSetup how = read(setup);
        if (setup.get("kind").getAsString().equals("draft")) ForgeDraft.check(setup.getAsJsonObject("draft"));
        JsonObject out = setup.deepCopy();
        out.add("rules", (how.rules() != null ? how.rules() : ForgeSettings.defaultRules()).toJson());
        return out;
    }

    /** A lobby's setup, read with a number of seats that suits it. The real number is checked as a game starts. */
    private static MatchSetup read(JsonObject setup) {
        boolean four = setup.has("twoHeadedGiant") && setup.get("twoHeadedGiant").getAsBoolean();
        return MatchSetup.from(setup, four ? 4 : SeatPlan.MAX_SEATS);
    }

    @Override public boolean dealsDecks(JsonObject setup) { return read(setup).dealsDecks(); }

    @Override public JsonObject deck(JsonElement deck, JsonObject setup, boolean saved) {
        JsonObject look = new JsonObject();
        String id = deck.isJsonPrimitive() ? deck.getAsString() : null;
        if ("random".equals(id) || SeatDecks.isForgesRandom(id)) {
            // Forge's own random decks (random:user...) can be ones saved here.
            if (!id.equals("random") && !saved) throw new IllegalArgumentException("The admin of this server doesn't share those decks.");
            look.addProperty("name", "Random deck");
            return look;
        }
        if (id != null && !saved && !DeckCatalog.isForEveryone(id)) throw new IllegalArgumentException("The admin of this server doesn't share that deck.");
        Deck d = id != null ? catalog.get(id) : GameStart.deck(deck.getAsJsonObject());
        MatchSetup how = read(setup);
        String problem = DeckCatalog.tooBig(d);
        if (problem == null) problem = how.problem(d);
        if (problem != null) throw new IllegalDeck("Not legal for " + how.rulesName() + ": " + problem);
        return look(d, how);
    }

    @Override public JsonObject cards(JsonElement deck, boolean saved) {
        if (deck.isJsonObject()) return GameStart.withTags(GameStart.deckForProgram(deck.getAsJsonObject()), deck.getAsJsonObject());
        String id = deck.getAsString();
        if (id.equals("random") || id.equals("none") || SeatDecks.isForgesRandom(id)) return null;
        if (!saved && !DeckCatalog.isForEveryone(id)) throw new IllegalArgumentException("The admin of this server doesn't share that deck.");
        return GameStart.withTags(catalog.get(id), null);
    }

    private static JsonObject look(Deck d, MatchSetup how) {
        JsonObject all = new JsonObject(), look = new JsonObject();
        DeckCatalog.addLook(all, d, how.commanderType() == null ? "constructed" : "commander");
        look.addProperty("name", d.getName());
        look.add("colors", all.get("colors"));
        return look;
    }

    @Override public void checkVanguard(String name) {
        if (forge.model.FModel.getAvatarPool().toFlatList().stream().noneMatch(c -> c.getName().equals(name)))
            throw new IllegalArgumentException("Forge has no Vanguard avatar named " + name + ".");
    }

    @Override public void checkAiProfile(String name) { AiProfiles.chosen(name); }

    @Override public boolean playsAlone(Player p) {
        HostedMatch m = tables.main.match;
        return p.at != null && p.at.table == tables.main && m != null && m.getGame() != null && !m.getGame().isGameOver();
    }

    @Override public void onSetupThread(Runnable work) { games.onSetupThread(work); }

    @Override public Table open() { return tables.open(); }

    @Override public void close(Table t) {
        games.end(t);
        t.run = null;
        tables.close(t);
    }

    @Override public String cardName(String script) { return AddedCards.nameOf(script); }

    @Override public Match match(JsonObject game, List<AddedCard> cards) {
        if (adventure.here()) throw new IllegalArgumentException("This server plays Adventure's duels, and no other games.");
        for (JsonElement e : game.getAsJsonArray("seats")) {
            // A picture Forge doesn't have is no reason not to play.
            JsonObject seat = e.getAsJsonObject();
            if (seat.has("portrait") && !portraits.get().has(seat.get("portrait").getAsInt())) seat.remove("portrait");
        }
        GameStart start = GameStart.read(game, seatDecks, portraits.get(), new AddedCards(cards));
        return (t, over) -> {
            t.run = start.run();
            t.whenStartFails = () -> over.accept(new Over(false, -1));
            try { games.replace(t, start.seats(), start.decks(), start.how(), null, null, null); }
            catch (InterruptedException e) { throw new IllegalStateException(e); }
            tellWhenOver(t, over);
            return t.lastGameId;
        };
    }

    /** Says when every seat's view of the game has ended, so that each has heard how. Forge starts the game later, on its UI thread. */
    private static void tellWhenOver(Table t, Consumer<Over> over) {
        Set<WebGuiGame> playing = ConcurrentHashMap.newKeySet();
        for (WebGuiGame g : t.games) if (g != null) playing.add(g);
        for (WebGuiGame g : Set.copyOf(playing)) g.setAfterFinish(() -> {
            if (playing.remove(g) && playing.isEmpty()) over.accept(new Over(t.run != null && !t.match.getMatch().isMatchOver(), winner(t)));
        });
    }

    /** The seat that won the game which has just ended at a table, or -1. */
    private static int winner(Table t) {
        Game g = t.match.getGame();
        GameOutcome how = g == null ? null : g.getOutcome();
        if (how == null || how.isDraw()) return -1;
        for (int i = 0; i < t.registered.length; i++) if (t.registered[i].getPlayer() == how.getWinningLobbyPlayer()) return i;
        return -1;
    }

    @Override public String next(Table t, Consumer<Over> over) {
        MatchRun run = t.run;
        t.whenStartFails = () -> over.accept(new Over(false, -1));
        games.next(t, run.decks(), run.how());
        tellWhenOver(t, over);
        return t.lastGameId;
    }

    @Override public void playAis(JsonObject game, List<AddedCard> cards, Consumer<Over> over) {
        aiGames.execute(() -> {
            int winner = -1;
            try {
                GameStart start = GameStart.read(game, seatDecks, portraits.get(), new AddedCards(cards));
                winner = AiMatches.playOne(start);
            } catch (InterruptedException e) { return; }
            catch (RuntimeException e) {
                System.err.println("A game between Forge's AIs couldn't be played:");
                e.printStackTrace();
            }
            over.accept(new Over(false, winner));
        });
    }

    @Override public Settled settle(JsonElement deck, JsonObject setup, boolean ai) {
        MatchSetup how = read(setup);
        JsonObject look = new JsonObject();
        if (how.dealsDecks()) {
            look.addProperty("name", how.rulesName());
            return new Settled(deck, look);
        }
        Deck d = deck.isJsonPrimitive() ? seatDecks.one(deck.getAsString(), how, ai) : GameStart.deck(deck.getAsJsonObject());
        String problem = how.problem(d);
        if (problem != null) throw new IllegalDeck(d.getName() + " isn't legal for " + how.rulesName() + ": " + problem);
        return new Settled(GameStart.withTags(d, null), look(d, how));
    }

    @Override public Draft draft(JsonObject setup, int size, Set<Integer> people) { return ForgeDraft.of(setup, size, people); }

    @Override public void end(Table t) { games.end(t); }

    @Override public void endWith(Table t, List<Integer> winners, String reason) { games.endWith(t, winners, reason); }

    @Override public List<Integer> winners(Table t) {
        Game g = t.match == null ? null : t.match.getGame();
        GameOutcome how = g == null ? null : g.getOutcome();
        List<Integer> out = new ArrayList<>();
        if (how == null || how.isDraw()) return out;
        for (int i = 0; i < t.registered.length; i++) if (how.isWinner(t.registered[i])) out.add(i);
        return out;
    }

    @Override public void change(Table t, Request r) { GameTools.run(t, r); }

    @Override public void concede(Table t, int seat) { games.concede(t, seat); }

    @Override public void handToAi(Table t, int seat) { games.handToAi(t, seat); }
}
