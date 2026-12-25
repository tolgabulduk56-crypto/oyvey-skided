package dev.ultimatechess.core.chess;

/**
 * A two-sided clock driven by an external monotonic time source in milliseconds, which keeps it
 * testable and identical on client and server. Not thread-safe.
 */
public final class ChessClock {
    private final TimeControl control;
    private final long[] remaining = new long[2];
    private int running = -1;
    private long since;

    public ChessClock(TimeControl control) {
        this.control = control;
        remaining[0] = remaining[1] = control.baseSeconds() * 1000L;
    }

    public TimeControl control() {
        return control;
    }

    public boolean isUnlimited() {
        return control.isUnlimited();
    }

    /** Side whose clock is running, or -1. */
    public int running() {
        return running;
    }

    public void start(int side, long now) {
        running = side;
        since = now;
    }

    /** Ends the running side's turn: deducts the time used, adds the increment and starts the other side. */
    public void press(long now) {
        if (running < 0) {
            return;
        }
        remaining[running] = Math.max(0, remaining[running] - (now - since)) + control.incrementSeconds() * 1000L;
        running ^= 1;
        since = now;
    }

    public void stop(long now) {
        if (running >= 0) {
            remaining[running] = Math.max(0, remaining[running] - (now - since));
            running = -1;
        }
    }

    public long remaining(int side, long now) {
        return running == side ? Math.max(0, remaining[side] - (now - since)) : remaining[side];
    }

    public void setRemaining(int side, long millis, long now) {
        remaining[side] = millis;
        if (running == side) {
            since = now;
        }
    }

    public boolean flagged(long now) {
        return !isUnlimited() && running >= 0 && remaining(running, now) <= 0;
    }

    /** "1:23:45", "4:05" or, below 20 seconds, "0:09.7". */
    public static String format(long millis) {
        millis = Math.max(0, millis);
        long s = millis / 1000;
        if (s >= 3600) {
            return String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
        }
        if (millis < 20_000) {
            return String.format(java.util.Locale.ROOT, "0:%02d.%d", s, millis / 100 % 10);
        }
        return String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}
