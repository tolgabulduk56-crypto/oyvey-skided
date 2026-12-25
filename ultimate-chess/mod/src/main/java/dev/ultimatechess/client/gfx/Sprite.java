package dev.ultimatechess.client.gfx;

/** A rectangle in the {@link Atlas}. Width and height are in pixels, the offsets place glyphs. */
public record Sprite(float u0, float v0, float u1, float v1, int width, int height, int offsetX, int offsetY) {
}
