package dev.ultimatechess.core.chess;

import java.util.Arrays;

/**
 * A mutable chess position with fully legal move generation, make/unmake and FEN support.
 * Pieces are bytes: type (1-6) plus 8 for black; 0 is an empty square.
 */
public final class Position {
    public static final int WHITE = 0;
    public static final int BLACK = 1;

    public static final int NONE = 0;
    public static final int PAWN = 1;
    public static final int KNIGHT = 2;
    public static final int BISHOP = 3;
    public static final int ROOK = 4;
    public static final int QUEEN = 5;
    public static final int KING = 6;

    public static final int CASTLE_WK = 1;
    public static final int CASTLE_WQ = 2;
    public static final int CASTLE_BK = 4;
    public static final int CASTLE_BQ = 8;

    public static final int MAX_MOVES = 256;
    public static final String START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    private static final String PIECE_CHARS = " PNBRQK  pnbrqk";
    private static final long[][] ZOBRIST_PIECE = new long[15][64];
    private static final long[] ZOBRIST_CASTLE = new long[16];
    private static final long[] ZOBRIST_EP = new long[8];
    private static final long ZOBRIST_SIDE;
    private static final int[] CASTLE_KEEP = new int[64];

    static {
        long seed = 0x9E3779B97F4A7C15L;
        long state = 0x0C4E551DEA5EEDL;
        for (long[] row : ZOBRIST_PIECE) {
            for (int i = 0; i < 64; i++) {
                row[i] = mix(state += seed);
            }
        }
        for (int i = 0; i < 16; i++) {
            ZOBRIST_CASTLE[i] = mix(state += seed);
        }
        for (int i = 0; i < 8; i++) {
            ZOBRIST_EP[i] = mix(state += seed);
        }
        ZOBRIST_SIDE = mix(state + seed);
        Arrays.fill(CASTLE_KEEP, 15);
        CASTLE_KEEP[0] &= ~CASTLE_WQ;
        CASTLE_KEEP[7] &= ~CASTLE_WK;
        CASTLE_KEEP[4] &= ~(CASTLE_WK | CASTLE_WQ);
        CASTLE_KEEP[56] &= ~CASTLE_BQ;
        CASTLE_KEEP[63] &= ~CASTLE_BK;
        CASTLE_KEEP[60] &= ~(CASTLE_BK | CASTLE_BQ);
    }

    private final byte[] squares = new byte[64];
    private final long[] byType = new long[7];
    private final long[] byColor = new long[2];
    private int side;
    private int castling;
    private int ep = -1;
    private int halfmove;
    private int fullmove = 1;
    private long key;

    private long[] historyKeys = new long[32];
    private int[] historyStates = new int[32];
    private int[] historyMoves = new int[32];
    private int ply;

    private Position() {
    }

    private static long mix(long z) {
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        return z ^ z >>> 31;
    }

    public static Position start() {
        return fromFen(START_FEN);
    }

    /** Copies the position together with its history (needed for repetition detection). */
    public Position copy() {
        Position p = new Position();
        System.arraycopy(squares, 0, p.squares, 0, 64);
        System.arraycopy(byType, 0, p.byType, 0, 7);
        p.byColor[0] = byColor[0];
        p.byColor[1] = byColor[1];
        p.side = side;
        p.castling = castling;
        p.ep = ep;
        p.halfmove = halfmove;
        p.fullmove = fullmove;
        p.key = key;
        p.historyKeys = historyKeys.clone();
        p.historyStates = historyStates.clone();
        p.historyMoves = historyMoves.clone();
        p.ply = ply;
        return p;
    }

    // ------------------------------------------------------------------ FEN

    /** @throws IllegalArgumentException when the FEN is malformed or describes an impossible position */
    public static Position fromFen(String fen) {
        String[] parts = fen.trim().split("\\s+");
        Position p = new Position();
        String[] ranks = parts[0].split("/");
        if (ranks.length != 8) {
            throw new IllegalArgumentException("FEN must describe 8 ranks: " + fen);
        }
        for (int i = 0; i < 8; i++) {
            int file = 0;
            for (char c : ranks[i].toCharArray()) {
                if (c >= '1' && c <= '8') {
                    file += c - '0';
                    continue;
                }
                int piece = c == ' ' ? -1 : PIECE_CHARS.indexOf(c);
                if (piece < 1 || file > 7) {
                    throw new IllegalArgumentException("Invalid piece placement in FEN: " + fen);
                }
                p.put(Squares.of(file++, 7 - i), piece);
            }
            if (file != 8) {
                throw new IllegalArgumentException("Rank does not have 8 squares in FEN: " + fen);
            }
        }
        if (Long.bitCount(p.pieces(WHITE, KING)) != 1 || Long.bitCount(p.pieces(BLACK, KING)) != 1) {
            throw new IllegalArgumentException("Each side needs exactly one king: " + fen);
        }
        if ((p.byType[PAWN] & 0xFF000000000000FFL) != 0) {
            throw new IllegalArgumentException("Pawns cannot stand on the first or last rank: " + fen);
        }
        String stm = parts.length > 1 ? parts[1] : "w";
        if (!stm.equals("w") && !stm.equals("b")) {
            throw new IllegalArgumentException("Invalid side to move in FEN: " + fen);
        }
        p.side = stm.equals("b") ? BLACK : WHITE;
        if (p.side == BLACK) {
            p.key ^= ZOBRIST_SIDE;
        }
        String rights = parts.length > 2 ? parts[2] : "-";
        if (rights.indexOf('K') >= 0 && p.squares[4] == KING && p.squares[7] == ROOK) {
            p.castling |= CASTLE_WK;
        }
        if (rights.indexOf('Q') >= 0 && p.squares[4] == KING && p.squares[0] == ROOK) {
            p.castling |= CASTLE_WQ;
        }
        if (rights.indexOf('k') >= 0 && p.squares[60] == (KING | 8) && p.squares[63] == (ROOK | 8)) {
            p.castling |= CASTLE_BK;
        }
        if (rights.indexOf('q') >= 0 && p.squares[60] == (KING | 8) && p.squares[56] == (ROOK | 8)) {
            p.castling |= CASTLE_BQ;
        }
        p.key ^= ZOBRIST_CASTLE[p.castling];
        if (p.isAttacked(p.kingSquare(p.side ^ 1), p.side)) {
            throw new IllegalArgumentException("The side not to move is in check: " + fen);
        }
        int epSquare = parts.length > 3 ? Squares.parse(parts[3]) : -1;
        if (epSquare >= 0 && Squares.relativeRank(p.side, epSquare) == 5 && p.squares[epSquare] == 0
                && p.squares[epSquare ^ 8] == piece(p.side ^ 1, PAWN)) {
            p.setEpIfCapturable(epSquare);
        }
        try {
            p.halfmove = parts.length > 4 ? Math.max(0, Integer.parseInt(parts[4])) : 0;
            p.fullmove = parts.length > 5 ? Math.max(1, Integer.parseInt(parts[5])) : 1;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid move counters in FEN: " + fen);
        }
        return p;
    }

    public static boolean isValidFen(String fen) {
        try {
            fromFen(fen);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public String toFen() {
        return toEpd() + ' ' + halfmove + ' ' + fullmove;
    }

    /** The first four FEN fields: identifies a position regardless of the move counters. */
    public String toEpd() {
        StringBuilder sb = new StringBuilder(80);
        for (int r = 7; r >= 0; r--) {
            int empty = 0;
            for (int f = 0; f < 8; f++) {
                int pc = squares[Squares.of(f, r)];
                if (pc == 0) {
                    empty++;
                    continue;
                }
                if (empty > 0) {
                    sb.append(empty);
                    empty = 0;
                }
                sb.append(PIECE_CHARS.charAt(pc));
            }
            if (empty > 0) {
                sb.append(empty);
            }
            if (r > 0) {
                sb.append('/');
            }
        }
        sb.append(side == WHITE ? " w " : " b ");
        if (castling == 0) {
            sb.append('-');
        } else {
            for (int i = 0; i < 4; i++) {
                if ((castling & 1 << i) != 0) {
                    sb.append("KQkq".charAt(i));
                }
            }
        }
        return sb.append(' ').append(ep < 0 ? "-" : Squares.name(ep)).toString();
    }

    // ------------------------------------------------------------ accessors

    public static int piece(int color, int type) {
        return color == WHITE ? type : type | 8;
    }

    public static int typeOf(int piece) {
        return piece & 7;
    }

    public static int colorOf(int piece) {
        return piece >> 3;
    }

    public static char charOf(int piece) {
        return PIECE_CHARS.charAt(piece);
    }

    /** Piece on a square, 0 when empty. */
    public int at(int sq) {
        return squares[sq];
    }

    public long pieces(int color, int type) {
        return byColor[color] & byType[type];
    }

    public long pieces(int color) {
        return byColor[color];
    }

    public long piecesOfType(int type) {
        return byType[type];
    }

    public long occupied() {
        return byColor[0] | byColor[1];
    }

    public int kingSquare(int color) {
        return Long.numberOfTrailingZeros(byColor[color] & byType[KING]);
    }

    public int sideToMove() {
        return side;
    }

    public int castlingRights() {
        return castling;
    }

    /** En passant target square, or -1. Only set when a legal en passant capture exists. */
    public int epSquare() {
        return ep;
    }

    public int halfmoveClock() {
        return halfmove;
    }

    public int fullmoveNumber() {
        return fullmove;
    }

    public long key() {
        return key;
    }

    /** Number of moves made on this object since it was created. */
    public int historySize() {
        return ply;
    }

    public int lastMove() {
        return ply == 0 ? Move.NONE : historyMoves[ply - 1];
    }

    public int count(int color, int type) {
        return Long.bitCount(byColor[color] & byType[type]);
    }

    // ------------------------------------------------------- board mutation

    private void put(int sq, int piece) {
        long b = 1L << sq;
        squares[sq] = (byte) piece;
        byType[piece & 7] |= b;
        byColor[piece >> 3] |= b;
        key ^= ZOBRIST_PIECE[piece][sq];
    }

    private void remove(int sq) {
        int piece = squares[sq];
        long b = 1L << sq;
        squares[sq] = 0;
        byType[piece & 7] ^= b;
        byColor[piece >> 3] ^= b;
        key ^= ZOBRIST_PIECE[piece][sq];
    }

    private void setEpIfCapturable(int target) {
        ep = -1;
        long attackers = Attacks.pawn(side ^ 1, target) & pieces(side, PAWN);
        while (attackers != 0) {
            int from = Long.numberOfTrailingZeros(attackers);
            attackers &= attackers - 1;
            if (isEpLegal(from, target)) {
                ep = target;
                key ^= ZOBRIST_EP[target & 7];
                return;
            }
        }
    }

    private boolean isEpLegal(int from, int target) {
        int them = side ^ 1;
        int victim = target ^ 8;
        long occ = (occupied() ^ 1L << from ^ 1L << victim) | 1L << target;
        int king = kingSquare(side);
        long enemy = byColor[them] & ~(1L << victim);
        return (Attacks.rook(king, occ) & (byType[ROOK] | byType[QUEEN]) & enemy) == 0
                && (Attacks.bishop(king, occ) & (byType[BISHOP] | byType[QUEEN]) & enemy) == 0
                && (Attacks.knight(king) & byType[KNIGHT] & enemy) == 0
                && (Attacks.pawn(side, king) & byType[PAWN] & enemy) == 0;
    }

    private void saveState(int move, int captured) {
        if (ply == historyKeys.length) {
            historyKeys = Arrays.copyOf(historyKeys, ply * 2);
            historyStates = Arrays.copyOf(historyStates, ply * 2);
            historyMoves = Arrays.copyOf(historyMoves, ply * 2);
        }
        historyKeys[ply] = key;
        historyStates[ply] = captured | castling << 4 | ep + 1 << 8 | halfmove << 15;
        historyMoves[ply++] = move;
    }

    /** Plays a legal move. The caller is responsible for the legality of the move. */
    public void make(int move) {
        int from = move & 63;
        int to = move >>> 6 & 63;
        int promo = move >>> 12 & 7;
        int piece = squares[from];
        int type = piece & 7;
        int captured = squares[to];
        boolean epCapture = type == PAWN && to == ep && captured == 0;
        if (epCapture) {
            captured = piece(side ^ 1, PAWN);
        }
        saveState(move, captured);
        if (ep >= 0) {
            key ^= ZOBRIST_EP[ep & 7];
            ep = -1;
        }
        halfmove = type == PAWN || captured != 0 ? 0 : halfmove + 1;
        if (epCapture) {
            remove(to ^ 8);
        } else if (captured != 0) {
            remove(to);
        }
        remove(from);
        put(to, promo == 0 ? piece : piece(side, promo));
        if (type == KING && Math.abs(from - to) == 2) {
            int rookFrom = to > from ? to + 1 : to - 2;
            int rookTo = to > from ? to - 1 : to + 1;
            int rook = squares[rookFrom];
            remove(rookFrom);
            put(rookTo, rook);
        }
        int rights = castling & CASTLE_KEEP[from] & CASTLE_KEEP[to];
        if (rights != castling) {
            key ^= ZOBRIST_CASTLE[castling] ^ ZOBRIST_CASTLE[rights];
            castling = rights;
        }
        if (side == BLACK) {
            fullmove++;
        }
        side ^= 1;
        key ^= ZOBRIST_SIDE;
        if (type == PAWN && Math.abs(from - to) == 16) {
            setEpIfCapturable(from + to >>> 1);
        }
    }

    public void unmake() {
        int move = historyMoves[--ply];
        int state = historyStates[ply];
        side ^= 1;
        if (side == BLACK) {
            fullmove--;
        }
        castling = state >>> 4 & 15;
        ep = (state >>> 8 & 127) - 1;
        halfmove = state >>> 15;
        if (move != Move.NONE) {
            int from = move & 63;
            int to = move >>> 6 & 63;
            int captured = state & 15;
            int piece = move >>> 12 == 0 ? squares[to] : piece(side, PAWN);
            remove(to);
            put(from, piece);
            if ((piece & 7) == KING && Math.abs(from - to) == 2) {
                int rookFrom = to > from ? to + 1 : to - 2;
                int rookTo = to > from ? to - 1 : to + 1;
                int rook = squares[rookTo];
                remove(rookTo);
                put(rookFrom, rook);
            }
            if (captured != 0) {
                boolean epCapture = (piece & 7) == PAWN && to == ep && (from & 7) != (to & 7);
                put(epCapture ? to ^ 8 : to, captured);
            }
        }
        key = historyKeys[ply];
    }

    /** Passes the turn; only meaningful for search and threat detection, never while in check. */
    public void makeNull() {
        saveState(Move.NONE, 0);
        if (ep >= 0) {
            key ^= ZOBRIST_EP[ep & 7];
            ep = -1;
        }
        halfmove++;
        if (side == BLACK) {
            fullmove++;
        }
        side ^= 1;
        key ^= ZOBRIST_SIDE;
    }

    // --------------------------------------------------------------- attacks

    /** All pieces of both colors attacking a square for the given occupancy. */
    public long attackersTo(int sq, long occ) {
        return Attacks.pawn(BLACK, sq) & pieces(WHITE, PAWN)
                | Attacks.pawn(WHITE, sq) & pieces(BLACK, PAWN)
                | Attacks.knight(sq) & byType[KNIGHT]
                | Attacks.king(sq) & byType[KING]
                | Attacks.bishop(sq, occ) & (byType[BISHOP] | byType[QUEEN])
                | Attacks.rook(sq, occ) & (byType[ROOK] | byType[QUEEN]);
    }

    public boolean isAttacked(int sq, int byColor) {
        return isAttacked(sq, byColor, occupied());
    }

    public boolean isAttacked(int sq, int by, long occ) {
        long enemy = byColor[by];
        return (Attacks.knight(sq) & byType[KNIGHT] & enemy) != 0
                || (Attacks.pawn(by ^ 1, sq) & byType[PAWN] & enemy) != 0
                || (Attacks.king(sq) & byType[KING] & enemy) != 0
                || (Attacks.bishop(sq, occ) & (byType[BISHOP] | byType[QUEEN]) & enemy) != 0
                || (Attacks.rook(sq, occ) & (byType[ROOK] | byType[QUEEN]) & enemy) != 0;
    }

    public long checkers() {
        return attackersTo(kingSquare(side), occupied()) & byColor[side ^ 1];
    }

    public boolean inCheck() {
        return isAttacked(kingSquare(side), side ^ 1);
    }

    /** Pieces of {@code color} that shield their own king from an enemy slider. */
    public long pinned(int color) {
        int king = kingSquare(color);
        long occ = occupied();
        long enemy = byColor[color ^ 1];
        long snipers = (Attacks.rook(king, 0) & (byType[ROOK] | byType[QUEEN])
                | Attacks.bishop(king, 0) & (byType[BISHOP] | byType[QUEEN])) & enemy;
        long result = 0;
        while (snipers != 0) {
            int s = Long.numberOfTrailingZeros(snipers);
            snipers &= snipers - 1;
            long blockers = Attacks.between(king, s) & occ;
            if (blockers != 0 && (blockers & blockers - 1) == 0) {
                result |= blockers & byColor[color];
            }
        }
        return result;
    }

    /** Squares attacked by the piece standing on {@code sq}. */
    public long attacksFrom(int sq) {
        int piece = squares[sq];
        int type = piece & 7;
        return type == PAWN ? Attacks.pawn(piece >> 3, sq) : Attacks.piece(type, sq, occupied());
    }

    // ------------------------------------------------------- move generation

    public int[] legalMoves() {
        int[] buffer = new int[MAX_MOVES];
        return Arrays.copyOf(buffer, generate(buffer, false));
    }

    public int[] legalMovesFrom(int sq) {
        int[] all = legalMoves();
        int n = 0;
        for (int m : all) {
            if (Move.from(m) == sq) {
                all[n++] = m;
            }
        }
        return Arrays.copyOf(all, n);
    }

    public boolean hasLegalMoves() {
        return generate(new int[MAX_MOVES], false) > 0;
    }

    public boolean isLegal(int move) {
        for (int m : legalMoves()) {
            if (m == move) {
                return true;
            }
        }
        return false;
    }

    /** Returns the legal move matching UCI notation, or {@link Move#NONE}. */
    public int parseUci(String uci) {
        int move = Move.parseCoordinates(uci);
        if (move == Move.NONE) {
            return Move.NONE;
        }
        if (isLegal(move)) {
            return move;
        }
        // Accept "e7e8" as a queen promotion and king-takes-rook castling (e1h1).
        int queen = move | QUEEN << 12;
        if (Move.promotion(move) == 0 && isLegal(queen)) {
            return queen;
        }
        int from = Move.from(move);
        int to = Move.to(move);
        if (squares[from] == piece(side, KING) && squares[to] == piece(side, ROOK)) {
            int castle = Move.of(from, to > from ? from + 2 : from - 2);
            return isLegal(castle) ? castle : Move.NONE;
        }
        return Move.NONE;
    }

    /**
     * Writes all legal moves to {@code out} and returns how many there are.
     *
     * @param tacticalOnly only captures and queen promotions (used by quiescence search)
     */
    public int generate(int[] out, boolean tacticalOnly) {
        int n = 0;
        int us = side;
        int them = us ^ 1;
        long own = byColor[us];
        long enemy = byColor[them];
        long occ = own | enemy;
        int king = kingSquare(us);
        long checkers = attackersTo(king, occ) & enemy;

        long kingTargets = Attacks.king(king) & ~own;
        if (tacticalOnly) {
            kingTargets &= enemy;
        }
        long occNoKing = occ ^ 1L << king;
        while (kingTargets != 0) {
            int to = Long.numberOfTrailingZeros(kingTargets);
            kingTargets &= kingTargets - 1;
            if (!isAttacked(to, them, occNoKing)) {
                out[n++] = king | to << 6;
            }
        }
        if ((checkers & checkers - 1) != 0) {
            return n; // double check: only the king can move
        }

        long mask = ~own;
        if (checkers != 0) {
            int checker = Long.numberOfTrailingZeros(checkers);
            mask = checkers | Attacks.between(king, checker);
        } else if (!tacticalOnly) {
            n = generateCastling(out, n, us, them, occ);
        }
        long pinned = pinned(us);

        long targets = tacticalOnly ? mask & enemy : mask;
        for (int type = KNIGHT; type <= QUEEN; type++) {
            long pieces = own & byType[type];
            while (pieces != 0) {
                int from = Long.numberOfTrailingZeros(pieces);
                pieces &= pieces - 1;
                long att = Attacks.piece(type, from, occ) & targets;
                if ((pinned & 1L << from) != 0) {
                    att &= Attacks.line(king, from);
                }
                while (att != 0) {
                    int to = Long.numberOfTrailingZeros(att);
                    att &= att - 1;
                    out[n++] = from | to << 6;
                }
            }
        }

        long pawns = own & byType[PAWN];
        int up = us == WHITE ? 8 : -8;
        while (pawns != 0) {
            int from = Long.numberOfTrailingZeros(pawns);
            pawns &= pawns - 1;
            long allowed = (pinned & 1L << from) != 0 ? mask & Attacks.line(king, from) : mask;
            int relRank = Squares.relativeRank(us, from);
            long captures = Attacks.pawn(us, from) & enemy & allowed;
            while (captures != 0) {
                int to = Long.numberOfTrailingZeros(captures);
                captures &= captures - 1;
                n = addPawnMove(out, n, from, to, relRank == 6, tacticalOnly);
            }
            int one = from + up;
            if ((occ & 1L << one) == 0) {
                if ((allowed & 1L << one) != 0 && (!tacticalOnly || relRank == 6)) {
                    n = addPawnMove(out, n, from, one, relRank == 6, tacticalOnly);
                }
                if (relRank == 1 && !tacticalOnly) {
                    int two = one + up;
                    if ((occ & 1L << two) == 0 && (allowed & 1L << two) != 0) {
                        out[n++] = from | two << 6;
                    }
                }
            }
            if (ep >= 0 && (Attacks.pawn(us, from) & 1L << ep) != 0 && isEpLegal(from, ep)) {
                out[n++] = from | ep << 6;
            }
        }
        return n;
    }

    private static int addPawnMove(int[] out, int n, int from, int to, boolean promotes, boolean tacticalOnly) {
        int m = from | to << 6;
        if (!promotes) {
            out[n++] = m;
            return n;
        }
        out[n++] = m | QUEEN << 12;
        if (!tacticalOnly) {
            out[n++] = m | KNIGHT << 12;
            out[n++] = m | ROOK << 12;
            out[n++] = m | BISHOP << 12;
        }
        return n;
    }

    private int generateCastling(int[] out, int n, int us, int them, long occ) {
        int home = us == WHITE ? 4 : 60;
        int kingside = us == WHITE ? CASTLE_WK : CASTLE_BK;
        int queenside = us == WHITE ? CASTLE_WQ : CASTLE_BQ;
        if ((castling & kingside) != 0 && (occ & 3L << home + 1) == 0
                && !isAttacked(home + 1, them, occ) && !isAttacked(home + 2, them, occ)) {
            out[n++] = home | home + 2 << 6;
        }
        if ((castling & queenside) != 0 && (occ & 7L << home - 3) == 0
                && !isAttacked(home - 1, them, occ) && !isAttacked(home - 2, them, occ)) {
            out[n++] = home | home - 2 << 6;
        }
        return n;
    }

    // --------------------------------------------------------- move queries

    public boolean isCapture(int move) {
        return squares[Move.to(move)] != 0
                || (squares[Move.from(move)] & 7) == PAWN && Move.to(move) == ep && ep >= 0;
    }

    public boolean isEnPassant(int move) {
        return ep >= 0 && Move.to(move) == ep && (squares[Move.from(move)] & 7) == PAWN
                && Squares.file(Move.from(move)) != Squares.file(Move.to(move));
    }

    public boolean isCastling(int move) {
        return (squares[Move.from(move)] & 7) == KING && Math.abs(Move.from(move) - Move.to(move)) == 2;
    }

    /** Type of the piece a move would capture, or 0. */
    public int capturedType(int move) {
        return isEnPassant(move) ? PAWN : squares[Move.to(move)] & 7;
    }

    public boolean givesCheck(int move) {
        make(move);
        boolean check = inCheck();
        unmake();
        return check;
    }

    // --------------------------------------------------------- draw & mate

    /** How many times the current position occurred, including now. */
    public int repetitions() {
        int count = 1;
        int limit = Math.max(0, ply - halfmove);
        for (int i = ply - 2; i >= limit; i -= 2) {
            if (historyKeys[i] == key) {
                count++;
            }
        }
        return count;
    }

    public boolean isCheckmate() {
        return inCheck() && !hasLegalMoves();
    }

    public boolean isStalemate() {
        return !inCheck() && !hasLegalMoves();
    }

    /** Neither side can possibly deliver mate. */
    public boolean isInsufficientMaterial() {
        if ((byType[PAWN] | byType[ROOK] | byType[QUEEN]) != 0) {
            return false;
        }
        long minors = byType[KNIGHT] | byType[BISHOP];
        if (Long.bitCount(minors) <= 1) {
            return true;
        }
        long light = 0x55AA55AA55AA55AAL;
        long bishops = byType[BISHOP];
        return byType[KNIGHT] == 0 && ((bishops & light) == 0 || (bishops & ~light) == 0);
    }

    /** Whether {@code color} still has enough material to win if the opponent runs out of time. */
    public boolean hasMatingMaterial(int color) {
        if ((byColor[color] & (byType[PAWN] | byType[ROOK] | byType[QUEEN])) != 0) {
            return true;
        }
        int knights = count(color, KNIGHT);
        int bishops = count(color, BISHOP);
        if (knights + bishops <= 1) {
            return false;
        }
        return bishops > 0 || knights > 2 || Long.bitCount(byColor[color ^ 1]) > 1;
    }

    @Override
    public String toString() {
        return toFen();
    }
}
