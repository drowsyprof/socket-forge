package socketforge.drafts;

import com.google.gson.JsonObject;

/** The cards someone drafted, and the deck they have from them. It never changes: `with` makes another. */
public interface DraftedDeck {
    /** Whether it is from a Commander draft. */
    boolean commander();

    /** The deck as `decklist` has it, with the other cards in its sideboard. */
    JsonObject decklist();

    /** What everyone sees of it (`lobbyDeck`). */
    JsonObject look();

    /** What its drafter sees of it: the fields of `draftedDeck`. */
    JsonObject details();

    /**
     * The same cards with another deck made of them. IllegalDeck says why it can't be played, and
     * IllegalArgumentException that there is no such card.
     *
     * @param decklist the main deck, and the commander. Any sideboard in it is ignored
     */
    DraftedDeck with(JsonObject decklist);
}
