package dev.ultimatechess.client.gfx;

/** Arithmetic on ARGB colors. */
public final class Colors {
    private Colors() {
    }

    public static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int r = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            float x = a >>> shift & 255;
            float y = b >>> shift & 255;
            r |= Math.round(x + (y - x) * t) << shift;
        }
        return r;
    }

    /** Replaces the alpha channel. */
    public static int alpha(int argb, float alpha) {
        return Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24 | argb & 0xFFFFFF;
    }

    /** Multiplies the alpha channel. */
    public static int fade(int argb, float factor) {
        return factor >= 1 ? argb : Math.round((argb >>> 24) * Math.max(0, factor)) << 24 | argb & 0xFFFFFF;
    }

    public static int multiply(int argb, float f) {
        int r = Math.min(255, Math.round((argb >> 16 & 255) * f));
        int g = Math.min(255, Math.round((argb >> 8 & 255) * f));
        int b = Math.min(255, Math.round((argb & 255) * f));
        return argb & 0xFF000000 | r << 16 | g << 8 | b;
    }

    public static float luminance(int argb) {
        return (0.2126f * (argb >> 16 & 255) + 0.7152f * (argb >> 8 & 255) + 0.0722f * (argb & 255)) / 255f;
    }

    /** Parses "#RRGGBB" or "RRGGBB"; returns the fallback for anything else. */
    public static int parse(String s, int fallback) {
        try {
            String h = s.trim().replace("#", "");
            return h.length() == 6 ? 0xFF000000 | Integer.parseInt(h, 16) : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static String hex(int argb) {
        return String.format(java.util.Locale.ROOT, "#%06X", argb & 0xFFFFFF);
    }
}
