package dev.ultimatechess.core.analysis;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Position;

/** The three phases of a chess game. */
public enum GamePhase {
    OPENING("Opening"),
    MIDDLEGAME("Middlegame"),
    ENDGAME("Endgame");

    private final String label;

    GamePhase(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /**
     * Assigns a phase to every ply. The endgame starts when at most six pieces other than kings and
     * pawns remain; the middlegame starts once pieces are traded, developed, or after move 12.
     * Phases never go backwards.
     */
    public static GamePhase[] split(ChessGame game) {
        GamePhase[] out = new GamePhase[game.size()];
        Position p = Position.fromFen(game.startFen());
        GamePhase current = OPENING;
        for (int i = 0; i < out.length; i++) {
            if (current != ENDGAME) {
                int pieces = pieceCount(p);
                if (pieces <= 6) {
                    current = ENDGAME;
                } else if (pieces <= 10 || p.fullmoveNumber() > 12 || p.fullmoveNumber() > 6 && developed(p)) {
                    current = MIDDLEGAME;
                }
            }
            out[i] = current;
            p.make(game.plies().get(i).move());
        }
        return out;
    }

    public static GamePhase of(Position p) {
        int pieces = pieceCount(p);
        return pieces <= 6 ? ENDGAME : pieces <= 10 || p.fullmoveNumber() > 12 ? MIDDLEGAME : OPENING;
    }

    private static int pieceCount(Position p) {
        return Long.bitCount(p.occupied() & ~p.piecesOfType(Position.PAWN) & ~p.piecesOfType(Position.KING));
    }

    private static boolean developed(Position p) {
        long whiteBack = p.pieces(Position.WHITE) & 0xFFL;
        long blackBack = p.pieces(Position.BLACK) & 0xFFL << 56;
        return Long.bitCount(whiteBack) < 4 || Long.bitCount(blackBack) < 4;
    }
}
