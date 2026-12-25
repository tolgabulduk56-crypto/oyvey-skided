package dev.ultimatechess.client.gfx;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.TextureFormat;
import dev.ultimatechess.client.UltimateChess;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

/**
 * One texture that holds every glyph, icon, rounded corner and piece used by the interface. Because
 * everything shares it, a whole screen is drawn in a single draw call.
 */
public final class Atlas {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(UltimateChess.MOD_ID, "dynamic/atlas");
    private static final int SIZE = 2048;
    private static final int GAP = 1;

    private static final class Texture extends AbstractTexture {
        Texture() {
            texture = RenderSystem.getDevice().createTexture("Ultimate Chess atlas", 5, TextureFormat.RGBA8, SIZE, SIZE, 1, 1);
            textureView = RenderSystem.getDevice().createTextureView(texture);
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        }
    }

    private static Atlas instance;

    private final Texture texture = new Texture();
    private final NativeImage image = new NativeImage(SIZE, SIZE, false);
    private final Map<Object, Sprite> sprites = new HashMap<>();
    private Sprite white;
    private int shelfX;
    private int shelfY;
    private int shelfHeight;
    private int dirtyTop = Integer.MAX_VALUE;
    private int dirtyBottom;
    private int generation;

    private Atlas() {
        Minecraft.getInstance().getTextureManager().register(ID, texture);
        clear();
    }

    /** The atlas; created on first use on the render thread. */
    public static Atlas get() {
        if (instance == null) {
            instance = new Atlas();
        }
        return instance;
    }

    private void clear() {
        image.fillRect(0, 0, SIZE, SIZE, 0x00FFFFFF);
        sprites.clear();
        shelfX = shelfY = shelfHeight = 0;
        dirtyTop = 0;
        dirtyBottom = SIZE;
        generation++;
        int[] w = new int[16];
        java.util.Arrays.fill(w, -1);
        Sprite s = add("white", 4, 4, w, 0, 0);
        float inset = 1.5f / SIZE;
        white = new Sprite(s.u0() + inset, s.v0() + inset, s.u1() - inset, s.v1() - inset, 1, 1, 0, 0);
    }

    /** Changes whenever sprites handed out before became invalid. */
    public int generation() {
        return generation;
    }

    Sprite white() {
        return white;
    }

    Sprite find(Object key) {
        return sprites.get(key);
    }

    Sprite get(Object key, Supplier<Sprite> factory) {
        Sprite s = sprites.get(key);
        return s != null ? s : factory.get();
    }

    /** Adds ARGB pixels. When the atlas is full it starts over; the current frame may then miss a few sprites. */
    Sprite add(Object key, int w, int h, int[] argb, int offsetX, int offsetY) {
        if (w + GAP > SIZE || h + GAP > SIZE) {
            return white;
        }
        if (shelfX + w + GAP > SIZE) {
            shelfY += shelfHeight;
            shelfX = 0;
            shelfHeight = 0;
        }
        if (shelfY + h + GAP > SIZE) {
            clear();
        }
        int x0 = shelfX;
        int y0 = shelfY;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                image.setPixel(x0 + x, y0 + y, argb[y * w + x]);
            }
        }
        shelfX += w + GAP;
        shelfHeight = Math.max(shelfHeight, h + GAP);
        dirtyTop = Math.min(dirtyTop, y0);
        dirtyBottom = Math.max(dirtyBottom, y0 + h);
        float s = 1f / SIZE;
        Sprite sprite = new Sprite(x0 * s, y0 * s, (x0 + w) * s, (y0 + h) * s, w, h, offsetX, offsetY);
        sprites.put(key, sprite);
        return sprite;
    }

    /** Sends new sprites to the graphics card; call before the quads using them are drawn. */
    public void upload() {
        if (dirtyTop < dirtyBottom) {
            RenderSystem.getDevice().createCommandEncoder()
                    .writeToTexture(texture.getTexture(), image, 0, 0, 0, dirtyTop, SIZE, dirtyBottom - dirtyTop, 0, dirtyTop);
            dirtyTop = Integer.MAX_VALUE;
            dirtyBottom = 0;
        }
    }

    public AbstractTexture texture() {
        return texture;
    }
}
