package socketforge.game;

import forge.StaticData;
import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.card.CardRules;
import forge.item.PaperCard;
import socketforge.extensions.AddedCard;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The cards that an extension's program made for one game, as Forge's cards. They are only in that
 * game's decks, and never in Forge's card database, which every table shares. Forge's Rogue mode makes
 * a card the same way (EndlessMode).
 */
public final class AddedCards {
    public static final AddedCards NONE = new AddedCards(List.of());

    private final Map<String, PaperCard> byName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    public AddedCards(List<AddedCard> cards) {
        for (AddedCard c : cards) byName.put(c.name(), new Card(rules(c.script()), c.img()));
    }

    /** The card with this name, or null. */
    public PaperCard get(String name) { return byName.get(name); }

    /** Checks a card's script and returns the card's name. IllegalArgumentException says what is wrong with it. */
    public static String nameOf(String script) {
        String name = rules(script).getName();
        if (StaticData.instance().getCommonCards().contains(name) || StaticData.instance().getVariantCards().contains(name))
            throw new IllegalArgumentException("Forge has a card named " + name + " already.");
        return name;
    }

    private static CardRules rules(String script) {
        if (script.lines().noneMatch(l -> l.startsWith("Name:") && !l.substring(5).isBlank())) throw new IllegalArgumentException("The card's script has no `Name:`.");
        if (script.lines().noneMatch(l -> l.startsWith("Types:") && !l.substring(6).isBlank())) throw new IllegalArgumentException("The card's script has no `Types:`.");
        try { return new CardRules.Reader().readCard(script.lines().toList()); }
        catch (RuntimeException e) { throw new IllegalArgumentException("Forge can't read the card's script: " + e.getMessage()); }
    }

    /** A card that is shown with another's picture, or a token's. Forge takes a card's picture from getImageKey as it enters a game (CardFactory). */
    private static final class Card extends PaperCard {
        private final String img;

        Card(CardRules rules, String img) {
            super(rules, CardEdition.UNKNOWN_CODE, CardRarity.Special);
            this.img = img;
        }

        @Override public String getImageKey(boolean altState) { return img == null ? super.getImageKey(altState) : img; }
    }
}
