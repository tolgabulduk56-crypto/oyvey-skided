package dev.ultimatechess.core.puzzles;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Readable names for the theme tags of the puzzle collection. */
public final class PuzzleThemes {
    private static final Map<String, String> NAMES = new LinkedHashMap<>();
    /** Themes offered in the puzzle menu, grouped by topic. */
    public static final Map<String, List<String>> GROUPS = new LinkedHashMap<>();

    static {
        String[][] names = {
                {"mateIn1", "Mate in 1"}, {"mateIn2", "Mate in 2"}, {"mateIn3", "Mate in 3"}, {"mateIn4", "Mate in 4"}, {"mateIn5", "Mate in 5+"},
                {"fork", "Fork"}, {"pin", "Pin"}, {"skewer", "Skewer"}, {"discoveredAttack", "Discovered attack"},
                {"discoveredCheck", "Discovered check"}, {"doubleCheck", "Double check"}, {"deflection", "Deflection"},
                {"attraction", "Attraction"}, {"sacrifice", "Sacrifice"}, {"hangingPiece", "Hanging piece"}, {"trappedPiece", "Trapped piece"},
                {"capturingDefender", "Capture the defender"}, {"interference", "Interference"}, {"intermezzo", "In-between move"},
                {"clearance", "Clearance"}, {"xRayAttack", "X-ray attack"}, {"quietMove", "Quiet move"}, {"defensiveMove", "Defensive move"},
                {"zugzwang", "Zugzwang"}, {"promotion", "Promotion"}, {"underPromotion", "Underpromotion"}, {"advancedPawn", "Advanced pawn"},
                {"enPassant", "En passant"}, {"castling", "Castling"}, {"exposedKing", "Exposed king"}, {"kingsideAttack", "Kingside attack"},
                {"queensideAttack", "Queenside attack"}, {"attackingF2F7", "Attack on f2/f7"}, {"collinearMove", "Collinear move"},
                {"opening", "Opening"}, {"middlegame", "Middlegame"}, {"endgame", "Endgame"}, {"pawnEndgame", "Pawn endgame"},
                {"rookEndgame", "Rook endgame"}, {"queenEndgame", "Queen endgame"}, {"bishopEndgame", "Bishop endgame"},
                {"knightEndgame", "Knight endgame"}, {"queenRookEndgame", "Queen and rook endgame"},
                {"backRankMate", "Back-rank mate"}, {"smotheredMate", "Smothered mate"}, {"anastasiaMate", "Anastasia's mate"},
                {"arabianMate", "Arabian mate"}, {"bodenMate", "Boden's mate"}, {"doubleBishopMate", "Double bishop mate"},
                {"dovetailMate", "Dovetail mate"}, {"hookMate", "Hook mate"}, {"operaMate", "Opera mate"}, {"morphysMate", "Morphy's mate"},
                {"pillsburysMate", "Pillsbury's mate"}, {"epauletteMate", "Epaulette mate"}, {"swallowstailMate", "Swallow's tail mate"},
                {"triangleMate", "Triangle mate"}, {"vukovicMate", "Vukovic mate"}, {"cornerMate", "Corner mate"},
                {"killBoxMate", "Kill box mate"}, {"blindSwineMate", "Blind swine mate"}, {"balestraMate", "Balestra mate"},
                {"oneMove", "One move"}, {"ownGame", "From your games"}, {"generated", "Engine generated"}};
        for (String[] n : names) {
            NAMES.put(n[0], n[1]);
        }
        GROUPS.put("Checkmates", List.of("mateIn1", "mateIn2", "mateIn3", "mateIn4", "mateIn5"));
        GROUPS.put("Tactics", List.of("fork", "pin", "skewer", "discoveredAttack", "doubleCheck", "deflection", "attraction", "sacrifice",
                "hangingPiece", "trappedPiece", "capturingDefender", "interference", "intermezzo", "clearance", "xRayAttack", "quietMove",
                "defensiveMove", "zugzwang", "promotion", "underPromotion", "exposedKing", "attackingF2F7"));
        GROUPS.put("Mating patterns", List.of("backRankMate", "smotheredMate", "anastasiaMate", "arabianMate", "bodenMate", "doubleBishopMate",
                "dovetailMate", "hookMate", "operaMate", "morphysMate", "pillsburysMate", "epauletteMate", "swallowstailMate", "triangleMate",
                "vukovicMate", "cornerMate", "killBoxMate", "blindSwineMate", "balestraMate"));
        GROUPS.put("Game phase", List.of("opening", "middlegame", "endgame", "pawnEndgame", "rookEndgame", "queenEndgame", "bishopEndgame",
                "knightEndgame", "queenRookEndgame"));
    }

    private PuzzleThemes() {
    }

    public static String name(String theme) {
        return NAMES.getOrDefault(theme, theme);
    }
}
