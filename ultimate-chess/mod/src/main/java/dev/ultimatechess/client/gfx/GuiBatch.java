package dev.ultimatechess.client.gfx;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix3x2f;

/** Hands quads of a {@link Canvas} to Minecraft's GUI renderer as one element. */
public record GuiBatch(QuadBuffer quads, int from, int to, Matrix3x2f pose, TextureSetup textureSetup, ScreenRectangle bounds) implements GuiElementRenderState {
    /** Submits the canvas; its coordinates are physical pixels. */
    public static void submit(GuiGraphics g, Canvas canvas, int guiScale) {
        Atlas.get().upload();
        int from = 0;
        for (Canvas.Placed p : canvas.pictures()) {
            part(g, canvas, from, p.vertices(), guiScale);
            from = p.vertices();
            g.guiRenderState.submitPicturesInPictureState(p.picture().state(Math.round(p.x0() / guiScale), Math.round(p.y0() / guiScale), Math.round(p.x1() / guiScale), Math.round(p.y1() / guiScale)));
        }
        part(g, canvas, from, canvas.quads().vertices(), guiScale);
    }

    private static void part(GuiGraphics g, Canvas canvas, int from, int to, int guiScale) {
        if (from == to) {
            return;
        }
        Atlas atlas = Atlas.get();
        float s = 1f / guiScale;
        g.guiRenderState.submitGuiElement(new GuiBatch(canvas.quads(), from, to, new Matrix3x2f(g.pose()).scale(s, s),
                TextureSetup.singleTexture(atlas.texture().getTextureView(), atlas.texture().getSampler()),
                new ScreenRectangle(0, 0, g.guiWidth(), g.guiHeight())));
    }

    @Override
    public void buildVertices(VertexConsumer out) {
        for (int i = from; i < to; i++) {
            out.addVertexWith2DPose(pose, quads.x(i), quads.y(i)).setUv(quads.u(i), quads.v(i)).setColor(quads.color(i));
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return RenderPipelines.GUI_TEXTURED;
    }

    @Override
    public ScreenRectangle scissorArea() {
        return null;
    }
}
