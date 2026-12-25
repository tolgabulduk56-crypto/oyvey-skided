package dev.ultimatechess.core.chess;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads and writes Portable Game Notation. Variations are skipped, clock comments are kept. */
public final class Pgn {
    private static final Pattern CLOCK = Pattern.compile("\\[%clk\\s+(\\d+):(\\d{1,2}):(\\d{1,2})(?:\\.(\\d+))?]");
    private static final int MAX_GAMES = 5000;
    private static final int MAX_PLIES = 1200;

    private Pgn() {
    }

    /** A parsed game: its tags and the replayed moves. */
    public record Parsed(Map<String, String> tags, ChessGame game) {
        public String tag(String name) {
            return tags.getOrDefault(name, "");
        }

        public String tag(String name, String fallback) {
            String v = tags.get(name);
            return v == null || v.isBlank() || v.equals("?") ? fallback : v;
        }

        public int intTag(String name) {
            try {
                return Integer.parseInt(tag(name).trim());
            } catch (NumberFormatException e) {
                return 0;
            }
        }
    }

    /** Result of an import: the readable games and one message per rejected game. */
    public record Import(List<Parsed> games, List<String> errors) {
    }

    /** Parses exactly one game. @throws IllegalArgumentException when it is not valid PGN */
    public static Parsed parse(String text) {
        Import result = parseAll(text);
        if (result.games().isEmpty()) {
            throw new IllegalArgumentException(result.errors().isEmpty() ? "No game found in the PGN text." : result.errors().get(0));
        }
        return result.games().get(0);
    }

    public static Import parseAll(String text) {
        List<Parsed> games = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Reader reader = new Reader(text.startsWith("\uFEFF") ? text.substring(1) : text);
        int index = 0;
        while (games.size() < MAX_GAMES && reader.skipToGame()) {
            index++;
            try {
                Parsed parsed = reader.readGame();
                if (parsed.game().size() > 0 || !parsed.tags().isEmpty()) {
                    games.add(parsed);
                }
            } catch (IllegalArgumentException e) {
                errors.add("Game " + index + ": " + e.getMessage());
                reader.skipRestOfGame();
            }
        }
        return new Import(games, errors);
    }

    private static final class Reader {
        private final String s;
        private int i;

        Reader(String s) {
            this.s = s;
        }

        private void skipSpace() {
            while (i < s.length()) {
                char c = s.charAt(i);
                if (Character.isWhitespace(c)) {
                    i++;
                } else if (c == '%' && (i == 0 || s.charAt(i - 1) == '\n')) {
                    skipLine();
                } else {
                    return;
                }
            }
        }

        private void skipLine() {
            while (i < s.length() && s.charAt(i) != '\n') {
                i++;
            }
        }

        boolean skipToGame() {
            skipSpace();
            return i < s.length();
        }

        /** Error recovery: continue at the next tag section that follows a blank line. */
        void skipRestOfGame() {
            while (i < s.length()) {
                skipLine();
                i = Math.min(s.length(), i + 1);
                if (i < s.length() && s.charAt(i) == '[' && s.startsWith("[Event", i)) {
                    return;
                }
            }
        }

        Parsed readGame() {
            Map<String, String> tags = new LinkedHashMap<>();
            skipSpace();
            while (i < s.length() && s.charAt(i) == '[') {
                readTag(tags);
                skipSpace();
            }
            String fen = tags.getOrDefault("FEN", Position.START_FEN);
            String variant = tags.getOrDefault("Variant", "Standard");
            if (!variant.equalsIgnoreCase("Standard") && !variant.equalsIgnoreCase("Chess")
                    && !variant.equalsIgnoreCase("From Position")) {
                throw new IllegalArgumentException("Variant \"" + variant + "\" is not supported.");
            }
            ChessGame game = new ChessGame(fen);
            GameResult result = readMoves(game);
            if (result == null) {
                result = GameResult.fromPgn(tags.get("Result"));
            }
            if (!game.isOver() && result.isDecided()) {
                game.finish(result, guessReason(tags, result));
            }
            return new Parsed(tags, game);
        }

        private static EndReason guessReason(Map<String, String> tags, GameResult result) {
            String t = tags.getOrDefault("Termination", "").toLowerCase();
            if (t.contains("resignation") || t.contains("resign")) {
                return EndReason.RESIGNATION;
            }
            if (t.contains("insufficient")) {
                return t.contains("time") ? EndReason.TIMEOUT_VS_INSUFFICIENT : EndReason.INSUFFICIENT_MATERIAL;
            }
            if (t.contains("on time") || t.contains("time forfeit")) {
                return EndReason.TIMEOUT;
            }
            if (t.contains("abandon")) {
                return EndReason.ABANDONED;
            }
            if (t.contains("agreement") && result == GameResult.DRAW) {
                return EndReason.AGREEMENT;
            }
            return EndReason.IMPORTED;
        }

        private void readTag(Map<String, String> tags) {
            int close = i;
            boolean quoted = false;
            while (close < s.length() && (quoted || s.charAt(close) != ']')) {
                char c = s.charAt(close);
                if (c == '\\' && quoted) {
                    close++;
                } else if (c == '"') {
                    quoted = !quoted;
                } else if (c == '\n') {
                    break;
                }
                close++;
            }
            if (close >= s.length() || s.charAt(close) != ']') {
                throw new IllegalArgumentException("Unterminated tag pair.");
            }
            String body = s.substring(i + 1, close).trim();
            i = close + 1;
            int q1 = body.indexOf('"');
            int q2 = body.lastIndexOf('"');
            if (q1 > 0 && q2 > q1) {
                tags.put(body.substring(0, q1).trim(), body.substring(q1 + 1, q2).replace("\\\"", "\"").replace("\\\\", "\\"));
            }
        }

        /** Returns the result token, or null when the game simply stops. */
        private GameResult readMoves(ChessGame game) {
            int depth = 0;
            int pendingMove = Move.NONE;
            long pendingClock = -1;
            while (true) {
                skipSpace();
                if (i >= s.length() || depth == 0 && s.charAt(i) == '[') {
                    flush(game, pendingMove, pendingClock);
                    return null;
                }
                char c = s.charAt(i);
                if (c == '{') {
                    int end = s.indexOf('}', i);
                    if (end < 0) {
                        throw new IllegalArgumentException("Unterminated comment.");
                    }
                    if (depth == 0) {
                        Matcher m = CLOCK.matcher(s.substring(i + 1, end));
                        if (m.find()) {
                            pendingClock = clockMillis(m);
                        }
                    }
                    i = end + 1;
                } else if (c == ';') {
                    skipLine();
                } else if (c == '(') {
                    depth++;
                    i++;
                } else if (c == ')') {
                    depth = Math.max(0, depth - 1);
                    i++;
                } else {
                    int start = i;
                    while (i < s.length() && !Character.isWhitespace(s.charAt(i)) && "{}();".indexOf(s.charAt(i)) < 0) {
                        i++;
                    }
                    if (i == start) {
                        i++;
                        continue;
                    }
                    if (depth > 0) {
                        continue;
                    }
                    String token = s.substring(start, i);
                    switch (token) {
                        case "1-0", "0-1", "1/2-1/2", "*" -> {
                            flush(game, pendingMove, pendingClock);
                            return GameResult.fromPgn(token);
                        }
                        default -> {
                        }
                    }
                    token = token.replaceFirst("^\\d+\\.*", "");
                    if (token.isEmpty() || token.startsWith("$") || token.chars().allMatch(ch -> ".!?+-=".indexOf(ch) >= 0)) {
                        continue;
                    }
                    flush(game, pendingMove, pendingClock);
                    pendingClock = -1;
                    if (game.size() >= MAX_PLIES) {
                        throw new IllegalArgumentException("The game is too long.");
                    }
                    pendingMove = San.parse(game.position(), token);
                    if (pendingMove == Move.NONE) {
                        throw new IllegalArgumentException("Illegal or unreadable move \"" + token + "\" at move "
                                + game.position().fullmoveNumber() + ".");
                    }
                }
            }
        }

        private static void flush(ChessGame game, int move, long clock) {
            if (move == Move.NONE) {
                return;
            }
            if (game.isOver()) {
                // Files may continue after a claimable draw that was not claimed over the board.
                throw new IllegalArgumentException("Moves continue after the game ended " + game.reason().text() + ".");
            }
            game.play(move, clock);
        }

        private static long clockMillis(Matcher m) {
            long ms = Long.parseLong(m.group(1)) * 3_600_000 + Long.parseLong(m.group(2)) * 60_000 + Long.parseLong(m.group(3)) * 1000;
            String fraction = m.group(4);
            if (fraction != null) {
                ms += Math.round(Double.parseDouble("0." + fraction) * 1000);
            }
            return ms;
        }
    }

    // --------------------------------------------------------------- writer

    private static final List<String> ROSTER = List.of("Event", "Site", "Date", "Round", "White", "Black", "Result");

    public static String write(Map<String, String> tags, ChessGame game) {
        Map<String, String> all = new LinkedHashMap<>();
        for (String name : ROSTER) {
            all.put(name, tags.getOrDefault(name, name.equals("Date") ? "????.??.??" : "?"));
        }
        all.put("Result", game.result().pgn());
        tags.forEach((k, v) -> {
            if (!k.equals("Result") && v != null && !v.isEmpty()) {
                all.put(k, v);
            }
        });
        if (!game.isStandardStart()) {
            all.put("SetUp", "1");
            all.put("FEN", game.startFen());
        }
        StringBuilder sb = new StringBuilder(1024);
        all.forEach((k, v) -> sb.append('[').append(k).append(" \"")
                .append(v.replace("\\", "\\\\").replace("\"", "\\\"")).append("\"]\n"));
        sb.append('\n');
        Position start = Position.fromFen(game.startFen());
        int number = start.fullmoveNumber();
        boolean white = start.sideToMove() == Position.WHITE;
        List<String> tokens = new ArrayList<>();
        boolean needNumber = true;
        for (ChessGame.Ply ply : game.plies()) {
            if (white) {
                tokens.add(number + ". " + ply.san());
            } else {
                tokens.add(needNumber ? number + "... " + ply.san() : ply.san());
            }
            needNumber = false;
            if (ply.clockMillis() >= 0) {
                long s = ply.clockMillis() / 1000;
                tokens.add(String.format(java.util.Locale.ROOT, "{[%%clk %d:%02d:%02d.%d]}", s / 3600, s / 60 % 60, s % 60, ply.clockMillis() / 100 % 10));
                needNumber = true;
            }
            if (!white) {
                number++;
            }
            white = !white;
        }
        tokens.add(game.result().pgn());
        int column = 0;
        for (String token : tokens) {
            if (column > 0 && column + token.length() + 1 > 80) {
                sb.append('\n');
                column = 0;
            } else if (column > 0) {
                sb.append(' ');
                column++;
            }
            sb.append(token);
            column += token.length();
        }
        return sb.append('\n').toString();
    }
}
