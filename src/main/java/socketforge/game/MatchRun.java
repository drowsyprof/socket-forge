package socketforge.game;

import forge.deck.Deck;

import java.util.List;

/**
 * A match of several games: the decks and setup it started with, which its next game (nextSoloGame) uses again.
 */
public record MatchRun(List<Deck> decks, MatchSetup how) {

}
