package dev.ultimatechess.core.protocol;

import java.util.List;

/** Fixed phrases instead of free chat: friendly by design and nothing to moderate. */
public final class Reactions {
    public static final List<String> PHRASES = List.of("Good luck!", "Have fun!", "Nice move!", "Good game!", "Well played!", "Thanks!", "Oops...", "Wow!");

    private Reactions() {
    }

    public static String phrase(int index) {
        return index >= 0 && index < PHRASES.size() ? PHRASES.get(index) : "";
    }
}
