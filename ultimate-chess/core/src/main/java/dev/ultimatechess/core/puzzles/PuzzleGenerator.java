package dev.ultimatechess.core.puzzles;

import dev.ultimatechess.core.analysis.WinProbability;
import dev.ultimatechess.core.bots.BotPlayer;
import dev.ultimatechess.core.bots.Champion;
import dev.ultimatechess.core.bots.Difficulty;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.coach.Tactics;
import dev.ultimatechess.core.engine.ChessEngine;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.engine.SearchRequest;
import dev.ultimatechess.core.engine.SearchResult;
import dev.ultimatechess.core.engine.See;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;

/**
 * Creates new puzzles without any database: two weak bots play a game, and whenever a mistake leaves
 * exactly one winning move, the position becomes a puzzle. Runs on an engine worker thread.
 */
public final class PuzzleGenerator {
    private static final int VERIFY_DEPTH = 14;
    private static final int MAX_LENGTH = 9;

    private PuzzleGenerator() {
    }

    /** @return a new puzzle, or null when cancelled or when nothing usable turned up in {@code maxGames} games */
    public static Puzzle generate(ChessEngine engine, Random random, int maxGames, BooleanSupplier cancelled) {
        for (int g = 0; g < maxGames; g++) {
            Champion[] all = Champion.values();
            BotPlayer white = new BotPlayer(all[random.nextInt(all.length)], Difficulty.ROOKIE, random);
            BotPlayer black = new BotPlayer(all[random.nextInt(all.length)], Difficulty.ROOKIE, random);
            // Positions from real games are full of tension, so mistakes happen soon after them.
            PuzzleCollection collection = PuzzleCollection.get();
            ChessGame game = collection.size() == 0 ? new ChessGame() : new ChessGame(collection.at(random.nextInt(collection.size())).fen());
            double lastWin = 1;
            while (!game.isOver() && game.size() < 40) {
                if (cancelled.getAsBoolean()) {
                    return null;
                }
                game.play((game.sideToMove() == Position.WHITE ? white : black).choose(game, -1, engine).move());
                if (game.isOver() || game.size() < 3) {
                    continue;
                }
                SearchResult quick = engine.search(SearchRequest.of(game, 9, 0, 2), null);
                double win = WinProbability.of(quick.score());
                // The side to move was not winning before, but now a single move wins.
                if (1 - lastWin < 0.72 && win > 0.75 && isUnique(quick)) {
                    Puzzle p = verify(game, engine);
                    if (p != null) {
                        return p;
                    }
                }
                lastWin = win;
            }
        }
        return null;
    }

    private static boolean isUnique(SearchResult r) {
        if (r.lines().size() < 2) {
            return false;
        }
        Score best = r.lines().get(0).score();
        Score second = r.lines().get(1).score();
        if (best.isWinningMate()) {
            return !second.isWinningMate() || best.mateIn() == 1 && second.mateIn() > 1;
        }
        return best.value() >= 250 && WinProbability.of(best) - WinProbability.of(second) > 0.13 && WinProbability.of(second) < 0.72;
    }

    private static Puzzle verify(ChessGame game, ChessEngine engine) {
        List<Integer> line = new ArrayList<>();
        List<Integer> moves = new ArrayList<>(game.moves());
        Position p = game.position().copy();
        Score first = null;
        while (line.size() < MAX_LENGTH && p.hasLegalMoves()) {
            SearchResult r = engine.search(new SearchRequest(game.startFen(), moves, VERIFY_DEPTH, 4000, 0, 2), null);
            boolean ours = line.size() % 2 == 0;
            if (ours && !isUnique(r) && p.legalMoves().length > 1) {
                break;
            }
            if (first == null) {
                first = r.score();
            }
            int move = r.bestMove();
            line.add(move);
            moves.add(move);
            p.make(move);
        }
        if (line.size() % 2 == 0 && !line.isEmpty()) {
            line.remove(line.size() - 1);
        }
        if (line.isEmpty() || first == null) {
            return null;
        }
        Position start = game.position();
        int firstMove = line.get(0);
        boolean obvious = line.size() == 1 && !first.isWinningMate() && start.capturedType(firstMove) != 0
                && See.evaluate(start, firstMove) >= See.VALUE[start.capturedType(firstMove)];
        if (obvious) {
            return null; // just taking a free piece
        }
        List<String> themes = new ArrayList<>(List.of("generated"));
        if (first.isWinningMate()) {
            themes.add("mateIn" + Math.min(5, first.mateIn()));
        }
        for (Tactics.Finding f : Tactics.of(start, firstMove)) {
            String theme = switch (f.motif()) {
                case FORK -> "fork";
                case PIN -> "pin";
                case SKEWER -> "skewer";
                case DISCOVERED_ATTACK -> "discoveredAttack";
                case DISCOVERED_CHECK -> "discoveredCheck";
                case DOUBLE_CHECK -> "doubleCheck";
                case TRAPPED_PIECE -> "trappedPiece";
                case REMOVES_DEFENDER -> "capturingDefender";
                case PROMOTION -> "promotion";
                case BACK_RANK -> "backRankMate";
                default -> null;
            };
            if (theme != null && !themes.contains(theme)) {
                themes.add(theme);
            }
        }
        boolean sacrifice = See.evaluate(start, firstMove) <= -150;
        if (sacrifice) {
            themes.add("sacrifice");
        }
        boolean quiet = start.capturedType(firstMove) == 0 && !start.givesCheck(firstMove);
        int rating = 850 + line.size() / 2 * 260 + (sacrifice ? 300 : 0) + (quiet ? 250 : 0);
        Position before = game.positionAt(game.size() - 1);
        int setup = game.lastMove() == Move.NONE ? Move.NONE : game.lastMove();
        return new Puzzle("gen-" + Long.toHexString(start.key()), before.toFen(), setup, List.copyOf(line), List.of(),
                Math.min(2600, rating), List.copyOf(themes), Puzzle.Origin.GENERATED, "");
    }
}
