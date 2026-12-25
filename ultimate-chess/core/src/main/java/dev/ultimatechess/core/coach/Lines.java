package dev.ultimatechess.core.coach;

import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import java.util.List;

/** Prints engine lines as readable notation. */
public final class Lines {
    private Lines() {
    }

    /** "12. Nf3 Nc6 13. Bb5" */
    public static String format(Position start, List<Integer> line, int maxPlies) {
        Position p = start.copy();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(maxPlies, line.size()); i++) {
            int move = line.get(i);
            if (!p.isLegal(move)) {
                break;
            }
            if (i > 0) {
                sb.append(' ');
            }
            if (p.sideToMove() == Position.WHITE) {
                sb.append(p.fullmoveNumber()).append(". ");
            } else if (i == 0) {
                sb.append(p.fullmoveNumber()).append("... ");
            }
            sb.append(San.format(p, move));
            p.make(move);
        }
        return sb.toString();
    }

    public static String san(Position start, int move) {
        return San.format(start, move);
    }
}
