package dev.ultimatechess.core.library;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Pgn;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.RatingCategory;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.opening.OpeningBook;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A saved game.
 *
 * @param time       end time in epoch milliseconds
 * @param playerSide side of the local player, or -1 when both or neither side is the local player
 * @param moves      moves in UCI notation separated by spaces
 * @param clocks     remaining time after each move in tenths of a second, or null
 * @param accuracy   White's and Black's accuracy once the game has been reviewed, or null
 * @param ratingDiff rating change of the local player, 0 for unrated games
 */
public record GameRecord(String id, long time, Source source, String white, String black, int whiteRating, int blackRating,
                         int playerSide, String timeControl, String startFen, String moves, List<Long> clocks,
                         GameResult result, EndReason reason, String eco, String opening, double[] accuracy, int ratingDiff, String link) {
    /** Where a game was played. */
    public enum Source {
        LOCAL("Local board"),
        AI("Against AI"),
        ONLINE_RANKED("Ranked"),
        ONLINE_FRIENDLY("Friendly"),
        DIRECT("Direct Link"),
        CHESS_COM("Chess.com"),
        IMPORT("Imported");

        private final String label;

        Source(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public static GameRecord of(ChessGame game, Source source, String white, String black, int whiteRating, int blackRating,
                                int playerSide, TimeControl control, long time) {
        StringBuilder moves = new StringBuilder();
        List<Long> clocks = new java.util.ArrayList<>();
        boolean timed = false;
        for (ChessGame.Ply ply : game.plies()) {
            moves.append(moves.isEmpty() ? "" : " ").append(Move.uci(ply.move()));
            clocks.add(ply.clockMillis() < 0 ? -1 : ply.clockMillis() / 100);
            timed |= ply.clockMillis() >= 0;
        }
        OpeningBook.Opening opening = OpeningBook.get().classify(game);
        return new GameRecord(UUID.randomUUID().toString().substring(0, 13), time, source, white, black, whiteRating, blackRating, playerSide,
                control.pgn(), game.isStandardStart() ? null : game.startFen(), moves.toString(), timed ? clocks : null, game.result(), game.reason(),
                opening == null ? "" : opening.eco(), opening == null ? "" : opening.name(), null, 0, null);
    }

    public GameRecord withId(String newId) {
        return new GameRecord(newId, time, source, white, black, whiteRating, blackRating, playerSide, timeControl, startFen, moves, clocks,
                result, reason, eco, opening, accuracy, ratingDiff, link);
    }

    public GameRecord withAccuracy(double w, double b) {
        return new GameRecord(id, time, source, white, black, whiteRating, blackRating, playerSide, timeControl, startFen, moves, clocks,
                result, reason, eco, opening, new double[]{w, b}, ratingDiff, link);
    }

    public GameRecord withRatingDiff(int diff) {
        return new GameRecord(id, time, source, white, black, whiteRating, blackRating, playerSide, timeControl, startFen, moves, clocks,
                result, reason, eco, opening, accuracy, diff, link);
    }

    public GameRecord withLink(String url) {
        return new GameRecord(id, time, source, white, black, whiteRating, blackRating, playerSide, timeControl, startFen, moves, clocks,
                result, reason, eco, opening, accuracy, ratingDiff, url);
    }

    /** Rebuilds the full game. */
    public ChessGame toGame() {
        ChessGame game = new ChessGame(startFen == null ? Position.START_FEN : startFen);
        if (!moves.isBlank()) {
            String[] uci = moves.split(" ");
            for (int i = 0; i < uci.length; i++) {
                long clock = clocks == null || i >= clocks.size() || clocks.get(i) < 0 ? -1 : clocks.get(i) * 100;
                if (!game.play(game.position().parseUci(uci[i]), clock)) {
                    break;
                }
            }
        }
        if (result.isDecided()) {
            game.finish(result, reason);
        }
        return game;
    }

    public int plies() {
        return moves.isBlank() ? 0 : (int) moves.chars().filter(c -> c == ' ').count() + 1;
    }

    public TimeControl control() {
        return TimeControl.fromPgn(timeControl);
    }

    public RatingCategory category() {
        return control().category();
    }

    public String name(int side) {
        return side == Position.WHITE ? white : black;
    }

    public int rating(int side) {
        return side == Position.WHITE ? whiteRating : blackRating;
    }

    /** Opponent's name, or "White vs Black" when the game has no local player. */
    public String opponent() {
        return playerSide < 0 ? white + " vs " + black : name(playerSide ^ 1);
    }

    /** 1 win, 0 draw, -1 loss for the local player; 0 as well when there is none. */
    public int outcome() {
        return playerSide < 0 || !result.isDecided() || result == GameResult.DRAW ? 0 : result.scoreFor(playerSide) == 1 ? 1 : -1;
    }

    public String toPgn() {
        Map<String, String> tags = new LinkedHashMap<>();
        tags.put("Event", source.label() + " game");
        tags.put("Site", link != null ? link : "Minecraft (Ultimate Chess)");
        tags.put("Date", DateTimeFormatter.ofPattern("yyyy.MM.dd").withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(time)));
        tags.put("Round", "-");
        tags.put("White", white);
        tags.put("Black", black);
        if (whiteRating > 0) {
            tags.put("WhiteElo", String.valueOf(whiteRating));
        }
        if (blackRating > 0) {
            tags.put("BlackElo", String.valueOf(blackRating));
        }
        tags.put("TimeControl", timeControl);
        if (!eco.isEmpty()) {
            tags.put("ECO", eco);
            tags.put("Opening", opening);
        }
        if (reason != EndReason.NONE && reason != EndReason.IMPORTED) {
            tags.put("Termination", ChessGame.describe(result, reason));
        }
        return Pgn.write(tags, toGame());
    }

    /** Converts a parsed PGN game; {@code playerName} decides which side belongs to the local player. */
    public static GameRecord fromPgn(Pgn.Parsed p, Source source, String playerName, long fallbackTime) {
        String white = p.tag("White", "White");
        String black = p.tag("Black", "Black");
        int side = playerName == null || playerName.isBlank() ? -1 : white.equalsIgnoreCase(playerName) ? Position.WHITE
                : black.equalsIgnoreCase(playerName) ? Position.BLACK : -1;
        long time = fallbackTime;
        String date = p.tag("UTCDate", p.tag("Date"));
        if (date.matches("\\d{4}\\.\\d{2}\\.\\d{2}")) {
            try {
                String clock = p.tag("UTCTime", "12:00:00");
                time = LocalDate.parse(date.replace('.', '-')).atTime(java.time.LocalTime.parse(clock)).toInstant(ZoneOffset.UTC).toEpochMilli();
            } catch (java.time.DateTimeException ignored) {
                // keep the fallback
            }
        }
        GameRecord r = of(p.game(), source, white, black, p.intTag("WhiteElo"), p.intTag("BlackElo"), side,
                TimeControl.fromPgn(p.tag("TimeControl")), time);
        String link = p.tag("Link", p.tag("Site"));
        return link.startsWith("https://") ? r.withLink(link) : r;
    }
}
