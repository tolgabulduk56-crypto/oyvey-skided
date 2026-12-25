package dev.ultimatechess.core.coach;

import java.util.List;

/** Recurring problems the coach tracks across games. */
public enum Weakness {
    HANGING_PIECES("Loose pieces", "You frequently leave your pieces undefended.",
            "Before every move, look at each of your pieces and ask: is it attacked, and is it protected?",
            "Do a five-second safety check before you let go of a piece: what can your opponent capture?",
            List.of("hangingPiece", "trappedPiece", "defensiveMove"), "Undefended pieces"),
    ALLOWED_TACTICS("Overlooked threats", "You often overlook your opponent's tactical threats.",
            "After your opponent moves, ask what that move threatens before you think about your own plans.",
            "Look for two of your pieces standing on the same line or within reach of a knight: that is where forks, pins and skewers come from.",
            List.of("fork", "pin", "skewer", "discoveredAttack"), "Seeing threats"),
    MISSED_TACTICS("Missed tactics", "You missed several tactical opportunities.",
            "On every move check forcing moves first: checks, then captures, then threats.",
            "Undefended pieces and an exposed king are the signal that a tactic may exist.",
            List.of("fork", "pin", "skewer", "discoveredAttack", "deflection", "attraction"), "Winning tactics"),
    MISSED_MATE("Missed checkmates", "You missed a forced checkmate.",
            "When the enemy king has few squares, calculate every check to the end.",
            "Count the escape squares of the king. With two or fewer, start looking for a mate.",
            List.of("mateIn1", "mateIn2", "mateIn3"), "Checkmate patterns"),
    ALLOWED_MATE("Mating nets", "You walked into forced checkmates.",
            "Give your king an escape square and keep a defender near it.",
            "If your king is stuck behind its own pawns or several enemy pieces point at it, treat every check as dangerous.",
            List.of("backRankMate", "mateIn2", "defensiveMove"), "Defending the king"),
    KING_SAFETY("King safety", "You neglected king safety.",
            "Castle early and do not push the pawns in front of your king without a concrete reason.",
            "Compare both kings: if yours has fewer pawns in front of it or open lines next to it, defend first.",
            List.of("exposedKing", "kingsideAttack", "defensiveMove"), "King safety"),
    BAD_TRADES("Unfavourable trades", "You exchanged pieces without a clear positional reason.",
            "Trade when you are ahead in material or when it removes an active enemy piece; otherwise keep the tension.",
            "Before you trade, compare the two pieces: which one is more active, and who gets the better structure afterwards?",
            List.of("intermezzo", "clearance", "capturingDefender"), "Good exchanges"),
    EARLY_QUEEN("Early queen moves", "You moved your queen too early in the opening.",
            "Develop knights and bishops first; an early queen gets chased and costs you time.",
            "If minor pieces are still at home in the first eight moves, a queen move is rarely the best one.",
            List.of("opening", "trappedPiece"), "Opening development"),
    OPENING_PRINCIPLES("Opening principles", "You lose time in the opening.",
            "Control the center, develop every minor piece once and castle before you attack.",
            "Ask whether your move develops a new piece, fights for the center or helps you castle. If none applies, look again.",
            List.of("opening", "attackingF2F7"), "Opening principles"),
    PAWN_STRUCTURE("Pawn structure", "You create lasting pawn weaknesses.",
            "Pawns cannot move back: avoid isolated and doubled pawns unless you get something for them.",
            "After every pawn move or pawn capture, check which squares and pawns can no longer be defended by a pawn.",
            List.of("advancedPawn", "pawnEndgame"), "Pawn play"),
    PIECE_ACTIVITY("Passive pieces", "Your pieces end up on passive squares.",
            "Improve your worst placed piece: find the one with the fewest moves and give it a better square.",
            "When there is no tactic, find your least active piece. That is usually the one to move.",
            List.of("quietMove", "clearance"), "Piece activity"),
    ENDGAME_TECHNIQUE("Endgame technique", "You lose ground in endgames.",
            "Activate your king, push passed pawns and place rooks behind them.",
            "Once the queens are gone, the king becomes a fighting piece: bring it to the center.",
            List.of("rookEndgame", "pawnEndgame", "queenEndgame", "bishopEndgame", "knightEndgame"), "Endgames"),
    TIME_MANAGEMENT("Time management", "You lose games on the clock.",
            "Play the opening quickly, and stop to think only when the position changes character.",
            "If you have used more than half of your time by move 15, start playing simple, solid moves.",
            List.of("oneMove", "mateIn1", "hangingPiece"), "Fast decisions");

    private final String title;
    private final String statement;
    private final String advice;
    private final String recognition;
    private final List<String> puzzleThemes;
    private final String trainingName;

    Weakness(String title, String statement, String advice, String recognition, List<String> puzzleThemes, String trainingName) {
        this.title = title;
        this.statement = statement;
        this.advice = advice;
        this.recognition = recognition;
        this.puzzleThemes = puzzleThemes;
        this.trainingName = trainingName;
    }

    public String title() {
        return title;
    }

    /** What the coach says when this weakness keeps coming back. */
    public String statement() {
        return statement;
    }

    public String advice() {
        return advice;
    }

    /** How to notice the situation in future games. */
    public String recognition() {
        return recognition;
    }

    /** Themes of the bundled puzzles that train this weakness. */
    public List<String> puzzleThemes() {
        return puzzleThemes;
    }

    public String trainingName() {
        return trainingName;
    }
}
