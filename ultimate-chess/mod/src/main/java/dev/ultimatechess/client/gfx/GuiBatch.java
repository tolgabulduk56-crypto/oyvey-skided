package dev.ultimatechess.client.gfx;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.RenderPipelines;
import org.joml.Matrix3x2f;

/** Hands the quads of a {@link Canvas} to Minecraft's GUI renderer as one element. */
public record GuiBatch(QuadBuffer quads, Matrix3x2f pose, TextureSetup textureSetup, ScreenRectangle bounds) implements GuiElementRenderState {
    /** Submits the canvas; its coordinates are physical pixels. */
    public static void submit(GuiGraphics g, Canvas canvas, int guiScale) {
        if (canvas.quads().vertices() == 0) {
            return;
        }
        Atlas atlas = Atlas.get();
        atlas.upload();
        float s = 1f / guiScale;
        g.guiRenderState.submitGuiElement(new GuiBatch(canvas.quads(), new Matrix3x2f(g.pose()).scale(s, s),
                TextureSetup.singleTexture(atlas.texture().getTextureView(), atlas.texture().getSampler()),
                new ScreenRectangle(0, 0, g.guiWidth(), g.guiHeight())));
    }

    @Override
    public void buildVertices(VertexConsumer out) {
        for (int i = 0; i < quads.vertices(); i++) {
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
