package socketforge.game;

import socketforge.solo.puzzle.PuzzleFiles;

/**
 * A puzzle to play: Forge's own, which sets up the board and enforces the goal, and what the client is told of it.
 */
public record PuzzleStart(forge.gamemodes.puzzle.Puzzle forge, PuzzleFiles.Info info) {

}
