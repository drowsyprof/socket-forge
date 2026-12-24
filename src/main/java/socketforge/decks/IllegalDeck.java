package socketforge.decks;

/**
 * A deck isn't legal for the chosen format; the client may offer to start anyway.
 */
public final class IllegalDeck extends IllegalArgumentException {
    public IllegalDeck(String message) { super(message); }
}
