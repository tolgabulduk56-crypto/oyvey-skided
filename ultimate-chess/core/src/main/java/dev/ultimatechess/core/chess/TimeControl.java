package dev.ultimatechess.core.chess;

import java.util.List;

/** Base time plus increment, both in seconds. A base of 0 means an untimed game. */
public record TimeControl(int baseSeconds, int incrementSeconds) {
    public static final TimeControl UNLIMITED = new TimeControl(0, 0);

    /** Official presets offered by the user interface. */
    public static final List<TimeControl> PRESETS = List.of(
            of(1, 0), of(2, 1),
            of(3, 0), of(3, 2), of(5, 0), of(5, 3),
            of(10, 0), of(10, 5), of(15, 10),
            of(30, 0));

    public TimeControl {
        if (baseSeconds < 0 || baseSeconds > 6 * 3600 || incrementSeconds < 0 || incrementSeconds > 180) {
            throw new IllegalArgumentException("Unsupported time control " + baseSeconds + "+" + incrementSeconds);
        }
    }

    public static TimeControl of(int minutes, int increment) {
        return new TimeControl(minutes * 60, increment);
    }

    public boolean isUnlimited() {
        return baseSeconds == 0 && incrementSeconds == 0;
    }

    /** Expected duration of one side's game, used to pick the rating category. */
    public int estimatedSeconds() {
        return baseSeconds + 40 * incrementSeconds;
    }

    public RatingCategory category() {
        if (isUnlimited()) {
            return RatingCategory.CLASSICAL;
        }
        int t = estimatedSeconds();
        return t < 180 ? RatingCategory.BULLET
                : t < 600 ? RatingCategory.BLITZ
                : t < 1800 ? RatingCategory.RAPID : RatingCategory.CLASSICAL;
    }

    /** "5+3", "0:30+0" or "Unlimited". */
    public String label() {
        if (isUnlimited()) {
            return "Unlimited";
        }
        String base = baseSeconds % 60 == 0 ? String.valueOf(baseSeconds / 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", baseSeconds / 60, baseSeconds % 60);
        return base + "+" + incrementSeconds;
    }

    /** PGN TimeControl tag value. */
    public String pgn() {
        return isUnlimited() ? "-" : incrementSeconds == 0 ? String.valueOf(baseSeconds) : baseSeconds + "+" + incrementSeconds;
    }

    /** Parses a PGN TimeControl tag; unknown formats (such as correspondence) yield UNLIMITED. */
    public static TimeControl fromPgn(String tag) {
        if (tag == null || !tag.matches("\\d{1,5}(\\+\\d{1,3})?")) {
            return UNLIMITED;
        }
        String[] parts = tag.split("\\+");
        try {
            return new TimeControl(Integer.parseInt(parts[0]), parts.length > 1 ? Integer.parseInt(parts[1]) : 0);
        } catch (IllegalArgumentException e) {
            return UNLIMITED;
        }
    }
}
