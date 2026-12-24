package socketforge.drafts;

import java.util.List;

/** A booster draft that is ready to begin. ForgeDraft is Forge's. */
public interface Draft {
    /** Its packs, for a DraftTable. */
    DraftTable.Pod pod();

    /** What is drafted, to show, or null. */
    String product();

    /**
     * What each seat drafted, in order, with a deck built from it. For after the last pick. Building
     * the decks takes a while.
     *
     * @param names what to call each seat's deck
     */
    List<DraftedDeck> finish(List<String> names);
}
