package dev.ultimatechess.core.chess;

/** Conversion between moves and Standard Algebraic Notation. */
public final class San {
    private static final String LETTERS = "  NBRQK";

    private San() {
    }

    /** SAN of a legal move, including the check or mate suffix. */
    public static String format(Position pos, int move) {
        StringBuilder sb = new StringBuilder(8);
        int from = Move.from(move);
        int to = Move.to(move);
        int type = Position.typeOf(pos.at(from));
        if (pos.isCastling(move)) {
            sb.append(to > from ? "O-O" : "O-O-O");
        } else if (type == Position.PAWN) {
            if (pos.isCapture(move)) {
                sb.append((char) ('a' + Squares.file(from))).append('x');
            }
            sb.append(Squares.name(to));
            if (Move.promotion(move) != 0) {
                sb.append('=').append(LETTERS.charAt(Move.promotion(move)));
            }
        } else {
            sb.append(LETTERS.charAt(type));
            appendDisambiguation(sb, pos, move, type);
            if (pos.isCapture(move)) {
                sb.append('x');
            }
            sb.append(Squares.name(to));
        }
        pos.make(move);
        if (pos.inCheck()) {
            sb.append(pos.hasLegalMoves() ? '+' : '#');
        }
        pos.unmake();
        return sb.toString();
    }

    private static void appendDisambiguation(StringBuilder sb, Position pos, int move, int type) {
        if (type == Position.KING) {
            return;
        }
        int from = Move.from(move);
        boolean ambiguous = false;
        boolean sameFile = false;
        boolean sameRank = false;
        for (int other : pos.legalMoves()) {
            int of = Move.from(other);
            if (of != from && Move.to(other) == Move.to(move) && Position.typeOf(pos.at(of)) == type) {
                ambiguous = true;
                sameFile |= Squares.file(of) == Squares.file(from);
                sameRank |= Squares.rank(of) == Squares.rank(from);
            }
        }
        if (!ambiguous) {
            return;
        }
        if (!sameFile) {
            sb.append((char) ('a' + Squares.file(from)));
        } else if (!sameRank) {
            sb.append((char) ('1' + Squares.rank(from)));
        } else {
            sb.append(Squares.name(from));
        }
    }

    /**
     * Parses SAN leniently: missing check marks, "0-0", "e8Q", "exd6 e.p." and long algebraic
     * ("Ng1-f3") are all accepted. Falls back to UCI. Returns {@link Move#NONE} when no single
     * legal move matches.
     */
    public static int parse(Position pos, String text) {
        String s = text.trim();
        int end = s.length();
        while (end > 0 && "+#!?".indexOf(s.charAt(end - 1)) >= 0) {
            end--;
        }
        s = s.substring(0, end);
        if (s.endsWith("e.p.")) {
            s = s.substring(0, s.length() - 4).trim();
        }
        int home = pos.kingSquare(pos.sideToMove());
        switch (s) {
            case "O-O", "0-0", "o-o" -> {
                return castle(pos, home, home + 2);
            }
            case "O-O-O", "0-0-0", "o-o-o" -> {
                return castle(pos, home, home - 2);
            }
            default -> {
            }
        }
        if (s.length() < 2) {
            return Move.NONE;
        }
        String original = s;
        int type = Position.PAWN;
        int letter = LETTERS.indexOf(s.charAt(0), 2);
        if (letter >= 2) {
            type = letter;
            s = s.substring(1);
        }
        int promo = 0;
        if (type == Position.PAWN && s.length() > 2) {
            int p = "  NBRQ".indexOf(Character.toUpperCase(s.charAt(s.length() - 1)), 2);
            if (p >= 2) {
                promo = p;
                s = s.substring(0, s.length() - 1);
                if (s.endsWith("=")) {
                    s = s.substring(0, s.length() - 1);
                }
            }
        }
        StringBuilder clean = new StringBuilder(4);
        for (char c : s.toCharArray()) {
            if (c != 'x' && c != '-' && c != ':') {
                clean.append(c);
            }
        }
        if (clean.length() < 2) {
            return Move.NONE;
        }
        int to = Squares.parse(clean.substring(clean.length() - 2));
        if (to < 0) {
            return Move.NONE;
        }
        int fromFile = -1;
        int fromRank = -1;
        for (char c : clean.substring(0, clean.length() - 2).toCharArray()) {
            if (c >= 'a' && c <= 'h') {
                fromFile = c - 'a';
            } else if (c >= '1' && c <= '8') {
                fromRank = c - '1';
            } else {
                return Move.NONE;
            }
        }
        int found = Move.NONE;
        for (int m : pos.legalMoves()) {
            int from = Move.from(m);
            if (Move.to(m) != to || Position.typeOf(pos.at(from)) != type
                    || fromFile >= 0 && Squares.file(from) != fromFile
                    || fromRank >= 0 && Squares.rank(from) != fromRank
                    || Move.promotion(m) != promo && !(promo == 0 && Move.promotion(m) == Position.QUEEN)) {
                continue;
            }
            if (found != Move.NONE) {
                return Move.NONE; // ambiguous
            }
            found = m;
        }
        return found != Move.NONE ? found : pos.parseUci(original.toLowerCase());
    }

    private static int castle(Position pos, int from, int to) {
        if (to < 0 || to > 63) {
            return Move.NONE;
        }
        int move = Move.of(from, to);
        return pos.isLegal(move) && pos.isCastling(move) ? move : Move.NONE;
    }

    /** Human-readable piece name in lower case. */
    public static String pieceName(int type) {
        return switch (type) {
            case Position.PAWN -> "pawn";
            case Position.KNIGHT -> "knight";
            case Position.BISHOP -> "bishop";
            case Position.ROOK -> "rook";
            case Position.QUEEN -> "queen";
            case Position.KING -> "king";
            default -> "piece";
        };
    }

    public static String sideName(int color) {
        return color == Position.WHITE ? "White" : "Black";
    }
}
