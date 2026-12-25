package dev.ultimatechess.client.gfx;

import net.minecraft.client.gui.render.state.pip.PictureInPictureRenderState;

/** Something three-dimensional that Minecraft draws between two parts of a {@link Canvas}. */
public interface Picture {
    /** Area in coordinates of Minecraft's own interface scale. */
    PictureInPictureRenderState state(int x0, int y0, int x1, int y1);
}
