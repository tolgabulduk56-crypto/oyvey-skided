package dev.ultimatechess.core.coach;

import java.util.List;

/**
 * A short training task taken from the player's own game.
 *
 * @param fen      position with the player to move
 * @param solution best line, starting with the move to find
 * @param accepted all first moves that count as correct (UCI ints)
 */
public record Exercise(String fen, String prompt, List<Integer> solution, List<Integer> accepted, Weakness weakness) {
}
