package socketforge.decks;

import socketforge.decks.KeyCardChoice.Card;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KeyCardChoiceTest {
    private static Card creature(String name, String set, int mv) { return new Card(name, set, false, true, false, false, mv); }
    private static final Card LAND = new Card("Mountain", "M20", false, false, false, true, 0);
    private static final Card SPELL = new Card("Divination", "M19", false, false, false, false, 2);
    private static final Card CHEAP = creature("Grizzly Bears", "M10", 3);
    private static final Card COSTLY = creature("Serra Angel", "M14", 5);

    private static Optional<String> chosen(List<String> keyCards, List<Card> cards) {
        return KeyCardChoice.choose(keyCards, cards).map(c -> c.name() + "|" + c.set());
    }

    @Test
    void theDeckFilesKeyCardComesFirstInThePrintingTheDeckPlays() {
        assertEquals(Optional.of("Grizzly Bears|M10"), chosen(List.of("Grizzly Bears"), List.of(LAND, COSTLY, CHEAP)));
        assertEquals(Optional.of("Grizzly Bears|M10"), chosen(List.of(" grizzly bears "), List.of(COSTLY, CHEAP)), "names match as Forge's own do, trimmed, any case");
    }

    @Test
    void aKeyCardTheDeckDoesntPlayIsPassedOver() {
        assertEquals(Optional.of("Grizzly Bears|M10"), chosen(List.of("Lightning Bolt", "Grizzly Bears"), List.of(COSTLY, CHEAP)), "the first one it plays");
        assertEquals(Optional.of("Serra Angel|M14"), chosen(List.of("Lightning Bolt"), List.of(CHEAP, COSTLY)), "none it plays: the costliest creature");
    }

    @Test
    void withoutOneTheCommanderThenTheCostliestCreature() {
        Card commander = new Card("Felothar the Steadfast", "TDC", true, true, false, false, 3);
        Card signature = new Card("Lightning Bolt", "M11", true, false, false, false, 1);
        Card walker = new Card("Chandra, Torch of Defiance", "KLD", true, false, true, false, 4);
        assertEquals(Optional.of("Felothar the Steadfast|TDC"), chosen(List.of(), List.of(commander, COSTLY)));
        assertEquals(Optional.of("Chandra, Torch of Defiance|KLD"), chosen(List.of(), List.of(signature, walker, COSTLY)), "an Oathbreaker's planeswalker, not its signature spell");
        assertEquals(Optional.of("Serra Angel|M14"), chosen(List.of(), List.of(LAND, CHEAP, COSTLY, SPELL)));
        assertEquals(Optional.of("Divination|M19"), chosen(List.of(), List.of(LAND, SPELL)), "no creature: the first card that isn't a land");
        assertEquals(Optional.empty(), chosen(List.of(), List.of(LAND)));
    }

    @Test
    void anAppSetsOrClearsADecksKeyCardsAndLeavesThemWhenItSaysNothing() {
        forge.deck.Deck d = new forge.deck.Deck("Deck");
        d.addKeyCard("Grizzly Bears");
        DeckCatalog.setKeyCards(d, com.google.gson.JsonParser.parseString("{}").getAsJsonObject());
        assertEquals(List.of("Grizzly Bears"), d.getKeyCards(), "left out: the deck's own stay");
        DeckCatalog.setKeyCards(d, com.google.gson.JsonParser.parseString("{\"keyCards\":[\"Serra Angel\"]}").getAsJsonObject());
        assertEquals(List.of("Serra Angel"), d.getKeyCards(), "replaced");
        DeckCatalog.setKeyCards(d, com.google.gson.JsonParser.parseString("{\"keyCards\":[]}").getAsJsonObject());
        assertEquals(List.of(), d.getKeyCards(), "an empty list clears them");
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
            () -> DeckCatalog.setKeyCards(d, com.google.gson.JsonParser.parseString("{\"keyCards\":[\"A;B\"]}").getAsJsonObject()),
            "a name can't hold the file's separator");
        assertEquals("[]", DeckCatalog.keyCardsJson(d).toString());
    }
}
