package dev.ultimatechess.client.gfx;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import java.nio.IntBuffer;

/** A weight of the Inter typeface. Glyphs are rasterized on demand at the exact pixel size. */
public enum Font {
    REGULAR("inter-regular"), SEMIBOLD("inter-semibold"), BOLD("inter-bold");

    private static final int MISSING = Integer.MIN_VALUE;

    private final String file;
    private ByteBuffer data;
    private STBTTFontinfo info;
    private float ascent;
    private float capHeight;
    private final Int2IntOpenHashMap glyphs = new Int2IntOpenHashMap();
    private final Int2IntOpenHashMap advances = new Int2IntOpenHashMap();
    private final Long2IntOpenHashMap kerning = new Long2IntOpenHashMap();

    Font(String file) {
        this.file = file;
    }

    private void load() {
        if (info != null) {
            return;
        }
        try (InputStream in = Font.class.getResourceAsStream("/assets/ultimatechess/ui/" + file + ".otf")) {
            byte[] bytes = in.readAllBytes();
            data = MemoryUtil.memAlloc(bytes.length).put(bytes).flip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        STBTTFontinfo f = STBTTFontinfo.malloc();
        if (!STBTruetype.stbtt_InitFont(f, data)) {
            throw new IllegalStateException("Cannot read the font " + file);
        }
        info = f;
        glyphs.defaultReturnValue(MISSING);
        advances.defaultReturnValue(MISSING);
        kerning.defaultReturnValue(MISSING);
        try (MemoryStack s = MemoryStack.stackPush()) {
            IntBuffer a = s.mallocInt(1);
            IntBuffer d = s.mallocInt(1);
            IntBuffer g = s.mallocInt(1);
            STBTruetype.stbtt_GetFontVMetrics(info, a, d, g);
            float em = STBTruetype.stbtt_ScaleForMappingEmToPixels(info, 1);
            ascent = a.get(0) * em;
            IntBuffer y1 = s.mallocInt(1);
            STBTruetype.stbtt_GetCodepointBox(info, 'H', null, null, null, y1);
            capHeight = y1.get(0) * em;
        }
    }

    /** Height of capital letters relative to the font size; used to center text vertically. */
    float capHeight() {
        load();
        return capHeight;
    }

    float ascent() {
        load();
        return ascent;
    }

    private int glyph(int codepoint) {
        load();
        int g = glyphs.get(codepoint);
        if (g == MISSING) {
            g = STBTruetype.stbtt_FindGlyphIndex(info, codepoint);
            if (g == 0 && codepoint != '?') {
                g = glyph('?');
            }
            glyphs.put(codepoint, g);
        }
        return g;
    }

    private int advance(int glyph) {
        int a = advances.get(glyph);
        if (a == MISSING) {
            try (MemoryStack s = MemoryStack.stackPush()) {
                IntBuffer w = s.mallocInt(1);
                STBTruetype.stbtt_GetGlyphHMetrics(info, glyph, w, null);
                a = w.get(0);
            }
            advances.put(glyph, a);
        }
        return a;
    }

    private int kern(int left, int right) {
        long key = (long) left << 32 | right;
        int k = kerning.get(key);
        if (k == MISSING) {
            k = STBTruetype.stbtt_GetGlyphKernAdvance(info, left, right);
            kerning.put(key, k);
        }
        return k;
    }

    /** Width in pixels at a font size in pixels. */
    public float width(String text, float size) {
        load();
        float em = STBTruetype.stbtt_ScaleForMappingEmToPixels(info, 1);
        int units = 0;
        int previous = 0;
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            int g = glyph(c);
            units += advance(g) + (previous == 0 ? 0 : kern(previous, g));
            previous = g;
        }
        return units * em * size;
    }

    interface GlyphSink {
        void glyph(Sprite sprite, int x, int y);
    }

    /** Lays out a line and emits its glyphs with whole pixel positions relative to the baseline start. */
    void draw(String text, float x, int baseline, float size, GlyphSink sink) {
        load();
        float scale = STBTruetype.stbtt_ScaleForMappingEmToPixels(info, size);
        int previous = 0;
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            int g = glyph(c);
            if (previous != 0) {
                x += kern(previous, g) * scale;
            }
            previous = g;
            if (c != ' ' && c != 0xA0) {
                // Small text is positioned in quarter pixels, otherwise the spacing looks uneven.
                int whole = (int) Math.floor(x);
                int part = size > 40 ? 0 : (int) ((x - whole) * 4);
                Sprite s = sprite(g, size, part);
                if (s.width() > 0) {
                    sink.glyph(s, whole + s.offsetX(), baseline + s.offsetY());
                }
            }
            x += advance(g) * scale;
        }
    }

    private record Key(Font font, int glyph, int size, int part) {
    }

    private static final Sprite EMPTY = new Sprite(0, 0, 0, 0, 0, 0, 0, 0);

    private Sprite sprite(int glyph, float size, int part) {
        Key key = new Key(this, glyph, Math.round(size * 8), part);
        Sprite s = Atlas.get().find(key);
        return s != null ? s : rasterize(key, glyph, size, part / 4f);
    }

    private Sprite rasterize(Key key, int glyph, float size, float shift) {
        float scale = STBTruetype.stbtt_ScaleForMappingEmToPixels(info, size);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer x0 = stack.mallocInt(1);
            IntBuffer y0 = stack.mallocInt(1);
            IntBuffer x1 = stack.mallocInt(1);
            IntBuffer y1 = stack.mallocInt(1);
            STBTruetype.stbtt_GetGlyphBitmapBoxSubpixel(info, glyph, scale, scale, shift, 0, x0, y0, x1, y1);
            int w = x1.get(0) - x0.get(0);
            int h = y1.get(0) - y0.get(0);
            if (w <= 0 || h <= 0) {
                return EMPTY;
            }
            ByteBuffer coverage = MemoryUtil.memCalloc(w * h);
            try {
                STBTruetype.stbtt_MakeGlyphBitmapSubpixel(info, coverage, w, h, w, scale, scale, shift, 0, glyph);
                int[] argb = new int[w * h];
                for (int i = 0; i < argb.length; i++) {
                    // A little extra weight, since light text on dark ground looks thinner than it is.
                    float a = (float) Math.pow((coverage.get(i) & 255) / 255f, 0.85);
                    argb[i] = Math.round(a * 255) << 24 | 0xFFFFFF;
                }
                return Atlas.get().add(key, w, h, argb, x0.get(0), y0.get(0));
            } finally {
                MemoryUtil.memFree(coverage);
            }
        }
    }
}
