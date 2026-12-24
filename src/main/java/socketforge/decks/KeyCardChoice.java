package socketforge.decks;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Which card stands for a deck in a gallery: its `keyCard` (DeckCatalog.addLook). A deck file can name
 * it with Forge's own `KeyCards=` header line (Deck.getKeyCards, names split by ";"): the first of those
 * names that the deck plays, in the printing it plays. Without one it is the commander (a creature or
 * planeswalker first: an Oathbreaker deck's planeswalker, not its signature spell), else the deck's
 * costliest creature, else its first card that isn't a land.
 */
final class KeyCardChoice {
    private KeyCardChoice() {}

    /** A card of the deck, as the choice needs it: commanders first, then the main deck, in order. */
    record Card(String name, String set, boolean commander, boolean creature, boolean planeswalker, boolean land, int manaValue) {}

    static Optional<Card> choose(List<String> keyCards, List<Card> cards) {
        for (String k : keyCards) {
            if (k == null || k.isBlank()) continue;
            String name = k.trim();
            Optional<Card> named = cards.stream().filter(c -> c.name().equalsIgnoreCase(name)).findFirst();
            if (named.isPresent()) return named;
        }
        List<Card> commanders = cards.stream().filter(Card::commander).toList();
        return commanders.stream().filter(c -> c.creature() || c.planeswalker()).findFirst()
            .or(() -> commanders.stream().findFirst())
            .or(() -> cards.stream().filter(Card::creature).max(Comparator.comparingInt(Card::manaValue)))
            .or(() -> cards.stream().filter(c -> !c.land()).findFirst());
    }
}
