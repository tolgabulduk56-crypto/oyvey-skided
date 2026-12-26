# Game analysis

The code is in `core/analysis` (`GameAnalyzer`, `MoveClass`, `WinProbability`). All analysis runs on the player's computer.
There is no limit, no account and no paid level.

## Search

Every position of the game is searched with the three best lines. The depth is set in the settings:

| Quality | Depth | Time limit per position |
|---|---|---|
| Fast | 12 | 0.4 s |
| Standard | 16 | 1.5 s |
| Deep | 20 | 6 s |

Two things make the result better than separate searches of the same depth:

1. **From the last move to the first.** The engine keeps its hash table, so it already knows what happened later when it
   looks at an earlier position. Otherwise a deep combination is easily called a blunder because the search ends one move
   before its point.
2. **Scores are carried back.** The position after a move says more about this move than the search before it. So the score of
   the move that was played is always the one of the following position, and the score of a position is the better one of the
   played move and the best other line.

## From scores to win chances

A pawn matters a lot in an equal position and little when a player is a rook ahead. So moves are not judged by centipawns but
by the expected result between 0 and 1, with the curve that Lichess fitted on human games:

    win = 1 / (1 + exp(-0.00368208 * centipawns))

The *loss* of a move is the win chance of the best move minus the win chance of the played one.

## Classification

The first matching rule counts.

| Class | Rule |
|---|---|
| Book | The position before and after the move is known opening theory and the loss is below 0.10 |
| Best Move | The only legal move |
| Brilliant!! | Loss below 0.02, the position stays at least equal (win chance 0.45 or more), the game was not already decided without it (other moves below 0.97), and the move offers a piece: a static exchange evaluation shows that the opponent can win at least two pawns' worth of pieces. Pawn sacrifices never count |
| Great Move | The best move, every other move is at least 0.15 worse, and the position is neither lost nor won anyway. Recaptures, taking a free piece and checkmate do not count, because they are easy to find |
| Best Move | The engine's first choice, or a move that turns out to be at least as good |
| Miss | A forced mate in six or less was not played although the position stays good, or the opponent's last move was an error and this move does not punish it |
| Excellent / Good | Loss below 0.02 / 0.05 |
| Inaccuracy / Mistake / Blunder | Loss below 0.10 / below 0.20 / 0.20 or more |

## Report

- **Accuracy**: every move gets `103.1668 * exp(-0.04354 * loss%) - 3.1669 + 1` points (0 to 100). The result is the mean of a
  weighted average, in which moves in volatile phases count more, and the harmonic mean, which punishes single bad moves.
  This is the published method of Lichess. The phases (opening, middlegame, endgame) use the same formula with their moves.
- **Average centipawn loss**: scores are capped at ten pawns, so a slip in a won game does not ruin the number.
- **Missed tactics**: the best move mated by force or won decisive material (at least two pawns ahead and 1.5 pawns better than
  the played move), but another move was played.
- **Critical positions**: brilliant and great moves, mistakes, misses and blunders. The review jumps between them.
- **Performance rating**: an estimate from average loss and accuracy (60 % / 40 %). It needs ten moves. One game says little
  about strength, so read it as "played like".
- **Phases**: the endgame begins with six or fewer pieces besides kings and pawns. The middlegame begins with trades down to ten
  pieces, with development after move 6, or after move 12.

## After the review

Mistakes, misses and blunders go to the coach (`AI.md`), which turns them into advice and into exercises for the puzzle page.
