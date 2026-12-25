package dev.ultimatechess.core.bots;

import java.util.List;

/**
 * AI opponents inspired by the historical playing styles of great players. They are not the actual
 * players and do not claim to be: strength comes from the engine, openings from the public record of
 * their games, and preferences from {@link StyleProfile}.
 */
public enum Champion {
    CARLSEN("Magnus Carlsen", "Norway", "born 1990", "World Champion 2013\u20132023", "Peak rating 2882", 0xFF4FA3E0,
            "The Universal Player",
            "Squeezes tiny advantages for hours. Any opening is good enough as long as it leads to a playable position, and even equal endgames are dangerous.",
            "Flexible: 1.e4, 1.d4 and 1.Nf3 systems", "Solid Spanish structures, Sicilian Sveshnikov, Queen's Gambit setups",
            List.of("Keeps the game going in equal positions", "Improves every piece before acting", "Converts small endgame advantages"),
            new StyleProfile(0.15, 0, -0.1, 0.2, 0.5, 0.3, 0.55, 0.3, 0.5, 0.7, 0)),
    KASPAROV("Garry Kasparov", "Russia", "born 1963", "World Champion 1985\u20132000", "Peak rating 2851", 0xFFE0564F,
            "The Boss",
            "Dynamic pressure from move one. Prepares sharp openings deeply, grabs the initiative and never lets go of it.",
            "1.d4 and 1.e4 main lines", "Sicilian Najdorf, King's Indian and Gr\u00fcnfeld",
            List.of("Fights for the initiative", "Gives material for activity", "Attacks when pieces outnumber the defenders"),
            new StyleProfile(0.7, 0.5, 0.6, -0.4, 0.1, 0.4, 0.9, 0.1, 0.1, -0.2, 0.2)),
    FISCHER("Bobby Fischer", "United States", "1943\u20132008", "World Champion 1972\u20131975", "Peak rating 2785", 0xFFE8B84A,
            "Crystal Clear",
            "Direct and precise. Plays the best square for every piece in open positions and turns the advantage into a clean technical win.",
            "1.e4 \u2013 \"best by test\"", "Sicilian Najdorf, King's Indian",
            List.of("Prefers open, clear positions", "Active bishops and rooks", "Punishes every loose move"),
            new StyleProfile(0.35, 0.1, 0, 0.15, 0.5, 0.3, 0.85, 0.2, 0.2, 0.4, 0.6)),
    KARPOV("Anatoly Karpov", "Russia", "born 1951", "World Champion 1975\u20131985", "Peak rating 2780", 0xFF6FBF73,
            "The Boa Constrictor",
            "Takes away one square after another. Your pieces lose their moves long before you lose material.",
            "1.e4 early in his career, later 1.d4", "Caro-Kann, Queen's Indian, Nimzo-Indian",
            List.of("Restricts your counterplay first", "Avoids unnecessary complications", "Targets weak pawns patiently"),
            new StyleProfile(-0.1, -0.3, -0.6, 0.1, 0.7, 0.4, 0.2, 0.6, 1.0, 0.4, -0.1)),
    CAPABLANCA("Jos\u00e9 Ra\u00fal Capablanca", "Cuba", "1888\u20131942", "World Champion 1921\u20131927", "Played before official ratings", 0xFFC9A26B,
            "The Chess Machine",
            "Makes chess look simple. Exchanges the right pieces, reaches a slightly better endgame and wins it without giving you a chance.",
            "Queen's Gambit, Ruy Lopez", "Classical 1...e5 and Orthodox Queen's Gambit",
            List.of("Simplifies into good endgames", "Sound structure, no weaknesses", "Avoids risk"),
            new StyleProfile(-0.1, -0.3, -0.8, 0.7, 0.7, 0.1, 0.35, 0.5, 0.2, 0.9, 0)),
    TAL("Mikhail Tal", "Latvia", "1936\u20131992", "World Champion 1960\u20131961", "Peak rating 2705", 0xFFB565E0,
            "The Magician from Riga",
            "Sacrifices first and asks questions later. The attack may not be sound, but finding the refutation over the board is another matter.",
            "1.e4, open and sharp", "Sicilian, Modern Benoni, King's Indian",
            List.of("Sacrifices pieces for the attack", "Keeps the queens on", "Creates chaos when the position is calm"),
            new StyleProfile(1.0, 1.2, 1.0, -0.8, -0.3, 0.2, 0.4, -0.3, 0, -0.6, 0.3)),
    LASKER("Emanuel Lasker", "Germany", "1868\u20131941", "World Champion 1894\u20131921", "Played before official ratings", 0xFF8FA3B8,
            "The Fighter",
            "Looks for the move that is hardest to answer. Defends stubbornly, sets practical problems and is at home in complicated endgames.",
            "Ruy Lopez Exchange, Queen's Gambit", "1...e5, French and Steinitz setups",
            List.of("Chooses practical problems over beauty", "Resourceful defense", "Strong, active endgames"),
            new StyleProfile(0.2, 0.15, 0.55, -0.1, 0, 0.1, 0.45, 0.2, 0.2, 0.4, 0)),
    ANAND("Viswanathan Anand", "India", "born 1969", "World Champion 2007\u20132013", "Peak rating 2817", 0xFF59C1B0,
            "The Lightning Kid",
            "Fast, accurate and versatile. Active piece play from excellent preparation, with tactics ready behind every natural move.",
            "1.e4 for most of his career, later 1.d4", "Semi-Slav, Najdorf, Berlin and Marshall Spanish",
            List.of("Quick development and active pieces", "Precise calculation", "Comfortable in open positions"),
            new StyleProfile(0.4, 0.2, 0.3, 0, 0.2, 0.3, 0.75, 0.2, 0.1, 0.1, 0.5)),
    NAKAMURA("Hikaru Nakamura", "United States", "born 1987", "Five-time U.S. Champion", "Peak rating 2816", 0xFFE07B4F,
            "The Speed Demon",
            "Thrives in sharp and unusual positions. Sets trap after trap and defends the worst positions with cold blood.",
            "Everything, including the Bird and early queen adventures", "King's Indian, Dutch, solid Queen's Gambit lines",
            List.of("Seeks unbalanced positions", "Tactical tricks at every moment", "Resilient defense"),
            new StyleProfile(0.5, 0.35, 0.75, -0.25, 0, 0.1, 0.5, 0.1, 0, 0.1, 0.1)),
    POLGAR("Judit Polg\u00e1r", "Hungary", "born 1976", "Strongest woman in chess history", "Peak rating 2735", 0xFFE0699F,
            "The Attacker",
            "Aims straight at the king. Opens lines, brings every piece into the attack and calculates without mercy.",
            "1.e4 with open Sicilians", "Sicilian, King's Indian",
            List.of("Attacks the king early", "Opens files with pawn storms", "Sacrifices when the king is exposed"),
            new StyleProfile(1.0, 0.65, 0.45, -0.4, 0, 0.3, 0.6, -0.1, 0, -0.3, 0.35));

    public static final String DISCLAIMER = "AI opponents inspired by historical playing styles. They are not the actual players and are not endorsed by them.";

    private final String fullName;
    private final String country;
    private final String years;
    private final String title;
    private final String peak;
    private final int color;
    private final String nickname;
    private final String profile;
    private final String whiteOpenings;
    private final String blackOpenings;
    private final List<String> tendencies;
    private final StyleProfile style;

    Champion(String fullName, String country, String years, String title, String peak, int color, String nickname, String profile,
             String whiteOpenings, String blackOpenings, List<String> tendencies, StyleProfile style) {
        this.fullName = fullName;
        this.country = country;
        this.years = years;
        this.title = title;
        this.peak = peak;
        this.color = color;
        this.nickname = nickname;
        this.profile = profile;
        this.whiteOpenings = whiteOpenings;
        this.blackOpenings = blackOpenings;
        this.tendencies = tendencies;
        this.style = style;
    }

    /** Lower-case id used in data files. */
    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public String fullName() {
        return fullName;
    }

    /** "Kasparov AI": the name shown on boards and in saved games, so nobody mistakes the bot for the person. */
    public String botName() {
        return fullName.substring(fullName.lastIndexOf(' ') + 1) + " AI";
    }

    public String country() {
        return country;
    }

    public String years() {
        return years;
    }

    public String title() {
        return title;
    }

    public String peak() {
        return peak;
    }

    /** ARGB accent color of the profile card. */
    public int color() {
        return color;
    }

    public String nickname() {
        return nickname;
    }

    public String profile() {
        return profile;
    }

    public String whiteOpenings() {
        return whiteOpenings;
    }

    public String blackOpenings() {
        return blackOpenings;
    }

    public List<String> tendencies() {
        return tendencies;
    }

    public StyleProfile style() {
        return style;
    }

    public static Champion byId(String id) {
        for (Champion c : values()) {
            if (c.id().equals(id)) {
                return c;
            }
        }
        return null;
    }
}
