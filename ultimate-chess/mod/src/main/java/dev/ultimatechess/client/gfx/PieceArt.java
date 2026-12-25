package dev.ultimatechess.client.gfx;

import com.mojang.blaze3d.platform.NativeImage;
import dev.ultimatechess.core.chess.Position;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

/** Two-dimensional piece sets. */
public enum PieceArt {
    /** Colin M.L. Burnett's well-known diagram pieces. */
    CLASSIC("Classic"),
    /** Pictures of the mod's own three-dimensional pieces. */
    STAUNTON("Staunton"),
    /** Flat silhouettes without inner lines. */
    FLAT("Flat"),
    /** Blocky pixel art. */
    PIXEL("Pixel");

    private record Key(PieceArt art, int piece, int size) {
    }

    /** Sheet with one row per color and one column per piece type, pawn first. */
    private static NativeImage staunton;

    public final String title;

    PieceArt(String title) {
        this.title = title;
    }

    Sprite sprite(int piece, int size) {
        Key key = new Key(this, piece, size);
        return Atlas.get().get(key, () -> Atlas.get().add(key, size, size, pixels(piece, size), 0, 0));
    }

    private int[] pixels(int piece, int size) {
        boolean black = piece >= 8;
        int type = piece & 7;
        String name = (black ? "b" : "w") + " PNBRQK".charAt(type);
        return switch (this) {
            case CLASSIC -> VectorImage.piece(name).image(size, (rgb, stroke) -> black
                    ? rgb == 0 ? stroke ? 0x1A1817 : 0x4A4644 : 0xEDE8E0
                    : rgb == 0 ? 0x24211F : 0xFBF9F4);
            case FLAT -> VectorImage.piece("w" + " PNBRQK".charAt(type)).image(size, (rgb, stroke) -> black ? 0x35322F : stroke && type != Position.KING ? 0xF4F1EA : 0xF4F1EA);
            case STAUNTON -> resample(sheet(), type - 1, black ? 1 : 0, size);
            case PIXEL -> PixelPieces.render(type, black, size);
        };
    }

    private static NativeImage sheet() {
        if (staunton == null) {
            try (InputStream in = PieceArt.class.getResourceAsStream("/assets/ultimatechess/ui/staunton.png")) {
                staunton = NativeImage.read(in);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return staunton;
    }

    /** Scales a tile of the sheet with an area filter on premultiplied colors. */
    private static int[] resample(NativeImage sheet, int column, int row, int size) {
        int tile = sheet.getWidth() / 6;
        int[] out = new int[size * size];
        float step = tile / (float) size;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float r = 0;
                float g = 0;
                float b = 0;
                float a = 0;
                float total = 0;
                float left = x * step;
                float top = y * step;
                for (int j = (int) top; j < Math.min(tile, Math.ceil(top + step)); j++) {
                    float wy = Math.min(j + 1, top + step) - Math.max(j, top);
                    for (int i = (int) left; i < Math.min(tile, Math.ceil(left + step)); i++) {
                        float w = wy * (Math.min(i + 1, left + step) - Math.max(i, left));
                        int c = sheet.getPixel(column * tile + i, row * tile + j);
                        float ca = (c >>> 24) * w;
                        r += (c >> 16 & 255) * ca;
                        g += (c >> 8 & 255) * ca;
                        b += (c & 255) * ca;
                        a += ca;
                        total += w;
                    }
                }
                out[y * size + x] = a <= 0 ? 0x302820 : Math.round(a / total) << 24 | Math.round(r / a) << 16 | Math.round(g / a) << 8 | Math.round(b / a);
            }
        }
        return out;
    }
}
