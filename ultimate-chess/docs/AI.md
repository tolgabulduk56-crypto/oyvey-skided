# AI opponents and coach

## The ten champions

Carlsen, Kasparov, Fischer, Karpov, Capablanca, Tal, Lasker, Anand, Nakamura and Judit Polgár. They are AI opponents inspired by
the playing styles of these players, not the players themselves, and the mod says so wherever they appear.

A move is chosen in four steps (`core/bots`):

1. **Repertoire.** In the opening the bot follows moves that the champion really played, as often as they were played. The
   frequencies were counted from published games. Weak levels leave the book early.
2. **Candidates.** Stockfish supplies several candidate moves with their scores.
3. **Style.** Each candidate is described by eleven features, for example attack on the king, sacrifice, complexity, trades,
   pawn structure, restriction or endgame. The champion's style profile weighs them. A perfectly fitting move may cost a few
   centipawns, a really weaker one is not played for style.
4. **Difficulty.** Weaker levels look less deep, misjudge every candidate by a random amount and now and then overlook the
   opponent's best answer. So they make mistakes like people and do not simply play random moves.

### Difficulty levels

The rating of a level is simulated. It is based on the typical error rate, because engines and people cannot be compared
directly. Measured with games of each level against itself, judged by Stockfish at depth 12:

| Level | Simulated rating | Average loss per move | Errors of 1 pawn or more | Errors of 3 pawns or more |
|---|---|---|---|---|
| Rookie | 800 | 129 cp | 51 % | 8 % |
| Casual | 1200 | 110 cp | 39 % | 6 % |
| Club Player | 1600 | 72 cp | 24 % | 2 % |
| Expert | 2000 | 42 cp | 11 % | 0.5 % |
| Master | 2400 | 34 cp (one game) | 4 % | 0 % |
| Legend | 2800 | not measured | | |

Moves judged per level, from Rookie to Master: 1147, 1380, 891, 584 and 160.

Matches: Casual beat Rookie 20–0, Club Player beat Casual 16–0, and Expert scored 8 out of 12 against Stockfish limited to
2000 (UCI_Elo, 60 ms per move). Stockfish limited to 1350 is clearly stronger than the lower three levels; its rating refers to
engine tournaments. These samples are small, so treat all numbers as a guide. `tools/…/CalibrateBots.java` repeats the matches.

## The coach

`core/coach` turns a review into words. No language model and no internet connection is involved. The explanations are built
from what can be proved on the board: engine lines, attacked and undefended pieces, tactical patterns, king safety, pawn
structure, development and piece activity.

For every inaccuracy, mistake, miss and blunder the coach says

1. what went wrong,
2. why it was a mistake (with the opponent's answer),
3. what the best move was,
4. why that move is better,
5. how to recognise such a situation next time,
6. and offers an exercise: the same position to solve again, followed by puzzles with the same theme.

The level changes vocabulary and depth: *Beginner* gets plain words without numbers, *Intermediate* the names of tactical
ideas and short lines, *Advanced* evaluations and longer lines, *Expert* compact analysis.

### Weaknesses

Every error is assigned to one of 13 habits: loose pieces, overlooked threats, missed tactics, missed checkmates, mating nets,
king safety, unfavourable trades, early queen moves, opening principles, pawn structure, passive pieces, endgame technique and
time management. The coach remembers them over all games in `coach.json`, judges the current form by the last twelve games and
compares it with the twelve before. This decides which advice comes first and which puzzles are suggested.

### Exercises

Positions of your own mistakes appear in *Puzzle Training → My mistakes*. They come back after growing intervals until you
have solved them repeatedly, and the dashboard shows whether you improve at that kind of position.
