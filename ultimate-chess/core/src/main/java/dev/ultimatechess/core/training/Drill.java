package dev.ultimatechess.core.training;

import dev.ultimatechess.core.chess.Position;
import java.util.List;

/**
 * A standard position to practice against the engine.
 *
 * @param goal     what counts as success
 * @param maxMoves moves the player has for the goal; for draws, the number of moves to hold out
 */
public record Drill(String id, Category category, String title, String fen, Goal goal, int maxMoves, String lesson, String hint) {
    /** Groups in the training menu. */
    public enum Category {
        CHECKMATES("Basic checkmates"),
        PAWN_ENDGAMES("Pawn endgames"),
        ROOK_ENDGAMES("Rook endgames"),
        OTHER_ENDGAMES("Minor pieces and queens");

        private final String label;

        Category(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** What the player has to achieve. */
    public enum Goal {
        MATE("Checkmate the king"),
        WIN("Win the position"),
        DRAW("Hold the draw");

        private final String label;

        Goal(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** The player always has the side to move in the start position. */
    public int side() {
        return Position.fromFen(fen).sideToMove();
    }

    public static final List<Drill> ALL = List.of(
            new Drill("mate-queen", Category.CHECKMATES, "King and queen", "8/8/8/4k3/8/8/8/3QK3 w - - 0 1", Goal.MATE, 25,
                    "The queen alone cannot mate. Use her to shrink the box around the king, then bring your own king close.",
                    "Place the queen a knight's move away from the king and follow him. Leave him a square when he is in the corner, or it is stalemate."),
            new Drill("mate-two-rooks", Category.CHECKMATES, "Two rooks (ladder)", "8/8/8/4k3/8/8/8/R3K2R w - - 0 1", Goal.MATE, 15,
                    "Two rooks mate without any help: one rook holds a rank, the other one gives check on the next rank.",
                    "When the king attacks a rook, swing it to the far side of the board on the same rank."),
            new Drill("mate-rook", Category.CHECKMATES, "King and rook", "8/8/8/4k3/8/8/8/R3K3 w - - 0 1", Goal.MATE, 35,
                    "Your king does the work, the rook cuts off ranks and files. Checks only help when the kings face each other.",
                    "Wait until the kings stand opposite each other, then check with the rook. The king has to step back one rank."),
            new Drill("mate-bishops", Category.CHECKMATES, "Two bishops", "8/8/8/4k3/8/8/8/2B1KB2 w - - 0 1", Goal.MATE, 45,
                    "Side by side, the bishops build a wall the king cannot cross. Drive him into a corner with your king close by.",
                    "Keep the bishops on neighboring diagonals and gain space with the king."),
            new Drill("mate-bishop-knight", Category.CHECKMATES, "Bishop and knight", "8/8/8/4k3/8/8/8/2B1K1N1 w - - 0 1", Goal.MATE, 50,
                    "The hardest basic mate. It only works in a corner of the bishop's color, so the king first has to be driven there.",
                    "The knight covers the squares of the color your bishop does not control. The W-maneuver along the edge forces the king out of the wrong corner."),
            new Drill("pawn-square", Category.PAWN_ENDGAMES, "Rule of the square", "8/8/8/8/P6k/8/8/7K w - - 0 1", Goal.WIN, 15,
                    "Draw a square from the pawn to its promotion rank. If the enemy king cannot step into it, the pawn runs through.",
                    "The black king is outside the square. Do not waste a single move."),
            new Drill("pawn-key-squares", Category.PAWN_ENDGAMES, "King in front of the pawn", "4k3/8/4K3/4P3/8/8/8/8 w - - 0 1", Goal.WIN, 20,
                    "A king on the sixth rank in front of its pawn always wins, whoever is to move.",
                    "Step aside with the king first, then advance the pawn."),
            new Drill("pawn-opposition-win", Category.PAWN_ENDGAMES, "Taking the opposition", "8/4k3/8/8/4K3/8/4P3/8 w - - 0 1", Goal.WIN, 30,
                    "When the kings face each other with one square in between, the side that does not have to move holds the opposition.",
                    "Lead with the king, not with the pawn. The pawn move is your spare tempo."),
            new Drill("pawn-opposition-draw", Category.PAWN_ENDGAMES, "Holding with the opposition", "8/8/8/4k3/4P3/4K3/8/8 b - - 0 1", Goal.DRAW, 15,
                    "The defender draws by staying in front of the pawn and answering every king step with the opposition.",
                    "Retreat straight back, never diagonally, and face the enemy king when he steps forward."),
            new Drill("pawn-breakthrough", Category.PAWN_ENDGAMES, "Pawn breakthrough", "8/ppp5/8/PPP5/6k1/8/8/6K1 w - - 0 1", Goal.WIN, 30,
                    "Three pawns against three: a sacrifice opens the road for one of them, because the kings are too far away.",
                    "Start with the pawn in the middle."),
            new Drill("rook-lucena", Category.ROOK_ENDGAMES, "Lucena position", "3K4/3P2k1/8/8/8/8/2r5/5R2 w - - 0 1", Goal.WIN, 25,
                    "The most important winning position with rooks: your king hides from the checks behind a bridge built by the rook.",
                    "Bring the rook to the fourth rank first. Then the king comes out and the rook blocks the checks."),
            new Drill("rook-philidor", Category.ROOK_ENDGAMES, "Philidor defense", "4k3/R7/7r/3KP3/8/8/8/8 b - - 0 1", Goal.DRAW, 18,
                    "Keep the rook on the sixth rank so the enemy king cannot advance. Once the pawn steps forward, give checks from behind.",
                    "Stay on the sixth rank until the pawn reaches it, then go all the way back with the rook."),
            new Drill("rook-vs-pawn", Category.ROOK_ENDGAMES, "Rook against pawn", "8/3K4/8/8/2kp4/8/8/7R w - - 0 1", Goal.WIN, 30,
                    "The rook alone cannot stop a pawn supported by its king. Bring your own king back in time.",
                    "Cut off or check only when it gains time; every king move towards the pawn counts."),
            new Drill("queen-vs-pawn", Category.OTHER_ENDGAMES, "Queen against a pawn on the seventh", "7K/8/8/8/1Q6/8/3pk3/8 w - - 0 1", Goal.WIN, 30,
                    "Force the king to step in front of his pawn with checks. Each time he does, your king gets a free move.",
                    "Approach with the queen in a zigzag: pin, check, pin, until the king has to block the pawn."),
            new Drill("wrong-bishop", Category.OTHER_ENDGAMES, "The wrong bishop", "8/8/5k2/8/8/5B2/7P/6K1 b - - 0 1", Goal.DRAW, 15,
                    "A rook pawn and a bishop that does not control the promotion square cannot win against a king in the corner.",
                    "Run to h8 and never leave the corner again."));
}
