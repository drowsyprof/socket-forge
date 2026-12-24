package socketforge.game;

import com.google.gson.JsonObject;
import forge.StaticData;
import forge.card.CardDb;
import forge.deck.Deck;
import forge.item.PaperCard;
import socketforge.decks.DeckCatalog;
import socketforge.decks.DeckEditing;
import socketforge.decks.DeckSections;
import socketforge.media.Portraits;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** A game to start, read from its JSON (`gameSetup` in the protocol): who sits where, how it is set up, and each seat's deck. */
public record GameStart(SeatPlan seats, MatchSetup how, List<Deck> decks) {

    /** Reads and checks one. IllegalDeck says which deck breaks the rules, and IllegalArgumentException what else is wrong. */
    public static GameStart read(JsonObject m, SeatDecks seatDecks, Portraits portraits) { return read(m, seatDecks, portraits, AddedCards.NONE); }

    /** @param added cards that are only in this game */
    public static GameStart read(JsonObject m, SeatDecks seatDecks, Portraits portraits, AddedCards added) {
        JsonObject copy = m.deepCopy();
        Map<String, Deck> listed = takeLists(copy, added);
        SeatPlan seats = SeatPlan.from(copy);
        for (int i = 0; i < seats.size(); i++) AiProfiles.chosen(seats.get(i).aiProfile());
        MatchSetup how = MatchSetup.from(copy, seats.size()).withPortraits(portraits.ofSeats(copy)).withAdded(added);
        return new GameStart(seats, how, seatDecks.of(seats, how, listed));
    }

    /** What the match's next games need, or null for a single game. */
    public MatchRun run() { return how.tuning() instanceof LobbyMatch ? new MatchRun(decks, how) : null; }

    /** Builds the decks that seats give as lists of cards, and puts `list:<seat>` in their place, the id each is returned by. */
    private static Map<String, Deck> takeLists(JsonObject m, AddedCards added) {
        Map<String, Deck> out = new HashMap<>();
        if (!m.has("seats")) return out;
        var seats = m.getAsJsonArray("seats");
        for (int i = 0; i < seats.size(); i++) {
            JsonObject seat = seats.get(i).getAsJsonObject();
            if (!seat.has("deck") || !seat.get("deck").isJsonObject()) continue;
            out.put("list:" + i, deck(seat.getAsJsonObject("deck"), added::get));
            seat.addProperty("deck", "list:" + i);
        }
        return out;
    }

    /** A deck's cards as a client would send them, with the tags it has or the list it was made of gives. */
    public static JsonObject withTags(Deck d, JsonObject from) {
        JsonObject o = DeckEditing.decklist(d);
        o.add("tags", from != null && from.has("tags") ? from.get("tags") : DeckCatalog.tagsJson(d));
        return o;
    }

    /** A deck given as its cards (`decklist`), each found in Forge's card database. */
    public static Deck deck(JsonObject list) { return deck(list, AddedCards.NONE::get); }

    /**
     * A deck given as its cards, for an extension's program: cards that Forge doesn't have stay in it by
     * their names, as they do in a saved deck's file, since the program may make them for its game.
     */
    public static Deck deckForProgram(JsonObject list) {
        CardDb db = StaticData.instance().getCommonCards();
        return deck(list, name -> db.contains(name) ? null : db.createUnsupportedCard(name));
    }

    private static Deck deck(JsonObject list, Function<String, PaperCard> own) {
        Deck d = DeckEditing.build(new Deck(list.has("name") ? list.get("name").getAsString() : "Deck"), DeckSections.parse(list), own);
        DeckCatalog.setTags(d, list);
        return d;
    }
}
