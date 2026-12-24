package socketforge.extensions;

/**
 * A card that an extension's program made for one game (`registerCard`). No Forge objects:
 * socketforge.game.AddedCards makes Forge's cards of them.
 *
 * @param name   the name its script gives it, which the game's decks use
 * @param script the card in Forge's card script language
 * @param img    the key of the picture it is shown with, or null for one of its own
 */
public record AddedCard(String name, String script, String img) { }
