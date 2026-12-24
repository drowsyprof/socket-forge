package socketforge.protocol;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import socketforge.decks.IllegalDeck;
import socketforge.drafts.Draft;
import socketforge.drafts.FakeDraft;
import socketforge.extensions.AddedCard;
import socketforge.game.Table;
import socketforge.game.Tables;
import socketforge.lobby.LobbyGames;
import socketforge.players.Player;
import socketforge.protocol.Request;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Games for the tests of lobbies: it notes what it is asked to do, and ends a game when a test says so. */
final class FakeLobbyGames implements LobbyGames {
    private final Tables tables;
    /** What was done, in order. */
    final List<String> done = new ArrayList<>();
    /** The match started last. */
    JsonObject match;
    /** Every game that was started, with the table it is at and the cards made for it. Games between Forge's AIs have no table. */
    record Started(Table table, JsonObject game, List<AddedCard> cards, Consumer<Over> over) { }
    final List<Started> started = new ArrayList<>();
    /** The draft made last. */
    FakeDraft draft;
    private int count;
    boolean adminPlaysAlone;
    /** Run as a game's decks are looked for, which is when something else can happen. */
    Runnable whileReading = () -> { };

    FakeLobbyGames(Tables tables) { this.tables = tables; }

    /** Ends the game. */
    void over(boolean anotherToCome) { started.get(started.size() - 1).over.accept(new Over(anotherToCome, -1)); }

    @Override public JsonObject checkedSetup(JsonObject setup) {
        if (setup.get("mode").getAsString().equals("nonsense")) throw new IllegalArgumentException("Unknown mode: nonsense");
        if (!setup.has("rules")) setup.add("rules", TestServer.json("{'mulligan':'London','undo':'Free'}"));
        return setup;
    }

    @Override public boolean dealsDecks(JsonObject setup) { return setup.has("variants") && setup.toString().contains("momir"); }

    @Override public JsonObject deck(JsonElement deck, JsonObject setup, boolean saved) {
        String name = deck.isJsonPrimitive() ? deck.getAsString() : deck.getAsJsonObject().get("name").getAsString();
        if (name.equals("illegal")) throw new IllegalDeck("Not legal.");
        if (name.startsWith("mine:") && !saved) throw new IllegalArgumentException("Not shared.");
        JsonObject look = new JsonObject();
        look.addProperty("name", name);
        return look;
    }

    @Override public JsonObject cards(JsonElement deck, boolean saved) {
        if (deck.isJsonObject()) return deck.getAsJsonObject();
        if (deck.getAsString().equals("random")) return null;
        JsonObject o = TestServer.json("{'sections':{}}");
        o.add("name", deck);
        return o;
    }

    @Override public void endWith(Table t, List<Integer> winners, String reason) { done.add("won by " + winners + ": " + reason); over(false); }
    @Override public List<Integer> winners(Table t) { return List.of(0); }
    @Override public void change(Table t, Request r) { done.add(r.type); }
    @Override public void checkVanguard(String name) { }
    @Override public void checkAiProfile(String name) { }
    @Override public boolean playsAlone(Player p) { return p.admin && adminPlaysAlone; }
    @Override public void onSetupThread(Runnable work) { work.run(); }
    @Override public Table open() { return tables.open(); }
    @Override public void close(Table t) { done.add("close"); tables.close(t); }

    /** Forge's part of this is in AddedCardsTest. */
    @Override public String cardName(String script) {
        if (!script.startsWith("Name:")) throw new IllegalArgumentException("The card's script has no `Name:`.");
        return script.lines().findFirst().orElseThrow().substring(5);
    }

    @Override public Match match(JsonObject game, List<AddedCard> cards) {
        whileReading.run();
        return (t, over) -> {
            match = game;
            started.add(new Started(t, game, cards, over));
            return "game-" + ++count;
        };
    }

    @Override public String next(Table t, Consumer<Over> over) { started.add(new Started(t, null, List.of(), over)); return "game-" + ++count; }
    @Override public void playAis(JsonObject game, List<AddedCard> cards, Consumer<Over> over) { started.add(new Started(null, game, cards, over)); }

    @Override public Settled settle(JsonElement deck, JsonObject setup, boolean ai) {
        JsonObject cards = TestServer.json("{'sections':{}}");
        if (deck != null) cards.add("name", deck.isJsonPrimitive() ? deck : deck.getAsJsonObject().get("name"));
        return new Settled(cards, deck == null ? TestServer.json("{'name':'dealt'}") : deck(deck, setup, true));
    }

    @Override public Draft draft(JsonObject setup, int size, Set<Integer> people) {
        whileReading.run();
        return draft = new FakeDraft(people, size);
    }

    @Override public void end(Table t) { done.add("end"); over(false); }
    @Override public void concede(Table t, int seat) { done.add("concede " + seat); }
    @Override public void handToAi(Table t, int seat) { done.add("ai " + seat); }
}
