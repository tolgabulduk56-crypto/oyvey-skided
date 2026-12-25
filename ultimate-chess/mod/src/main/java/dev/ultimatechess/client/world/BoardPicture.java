package dev.ultimatechess.client.world;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Ui;
import net.fabricmc.fabric.api.client.rendering.v1.SpecialGuiElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.gui.render.state.BlitRenderState;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.gui.render.state.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.world.phys.Vec3;

/** A board inside the interface, drawn with the same geometry and materials as in the world. */
public final class BoardPicture {
    private final WorldBoard board;
    private boolean enhanced = Chess.settings().enhancedVisibility;

    public BoardPicture(BoardKind kind) {
        // This direction puts White in front.
        board = new WorldBoard("picture", kind, Vec3.ZERO, 180, 2, BoardLook.current(kind));
    }

    /**
     * Draws the board with the materials from the settings.
     *
     * @param turn     degrees around the board; 0 looks from White's side
     * @param tilt     degrees above the horizon
     * @param distance blocks between the eye and the middle of the board
     */
    public void render(Ui ui, Rect r, float turn, float tilt, float distance) {
        board.setLook(BoardLook.current(board.kind()));
        if (enhanced != Chess.settings().enhancedVisibility) {
            enhanced = !enhanced;
            board.invalidate();
        }
        double a = Math.toRadians(turn);
        double b = Math.toRadians(tilt);
        Vec3 back = new Vec3(Math.cos(b) * Math.sin(a), Math.sin(b), Math.cos(b) * Math.cos(a));
        Vec3 right = new Vec3(Math.cos(a), 0, -Math.sin(a));
        Vec3 target = new Vec3(0, board.surface() * 0.66, 0);
        View view = new View(target.add(back.scale(distance)), right, back.cross(right), back.scale(-1), distance);
        ui.c.picture(r.x(), r.y(), r.w(), r.h(), (x0, y0, x1, y1) -> new State(board, view, x0, y0, x1, y1, PictureInPictureRenderState.getBounds(x0, y0, x1, y1, null)));
    }

    private record View(Vec3 eye, Vec3 right, Vec3 up, Vec3 forward, double distance) {
    }

    private record State(WorldBoard board, View view, int x0, int y0, int x1, int y1, ScreenRectangle bounds) implements PictureInPictureRenderState {
        @Override
        public float scale() {
            return 1;
        }

        @Override
        public ScreenRectangle scissorArea() {
            return null;
        }
    }

    static void register(Boards boards) {
        BoardRenderer painter = new BoardRenderer(boards, false);
        SpecialGuiElementRegistry.register(context -> new Renderer(context.vertexConsumers(), painter));
    }

    private static final class Renderer extends PictureInPictureRenderer<State> {
        /** The picture is drawn larger and scaled down, which smooths its edges. */
        private static final int SAMPLES = 2;

        private final BoardRenderer painter;
        private int pixels = 1;

        Renderer(MultiBufferSource.BufferSource buffers, BoardRenderer painter) {
            super(buffers);
            this.painter = painter;
        }

        @Override
        public Class<State> getRenderStateClass() {
            return State.class;
        }

        @Override
        protected String getTextureLabel() {
            return "chessboard";
        }

        @Override
        public void prepare(State s, GuiRenderState gui, int guiScale) {
            pixels = guiScale * SAMPLES;
            super.prepare(s, gui, pixels);
        }

        @Override
        protected void renderToTexture(State s, PoseStack pose) {
            // The lights of the world are not set up on the title screen, so the lens does the shading.
            Minecraft.getInstance().gameRenderer.getLighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
            float w = (s.x1 - s.x0) * pixels;
            float h = (s.y1 - s.y0) * pixels;
            float focal = Math.min(h, w * 0.8f) * 1.75f;
            Lens lens = new Lens(s.view, w / 2, h / 2, focal);
            painter.picture(s.board, s.view.eye, (float) (focal * s.board.unit() / s.view.distance), bufferSource, lens::through);
        }

        @Override
        protected void blitTexture(State s, GuiRenderState gui) {
            gui.submitBlitToCurrentLayer(new BlitRenderState(RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA,
                    TextureSetup.singleTexture(textureView, RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR)),
                    s.pose(), s.x0, s.y0, s.x1, s.y1, 0, 1, 1, 0, -1, null, null));
        }
    }

    /** Projects vertices given relative to the eye onto the picture. */
    private static final class Lens implements VertexConsumer {
        private static final float DEPTH = 300;
        /** Minecraft's two lights in the world and the first one in the interface. */
        private static final Vec3 SUN = new Vec3(0.2, 1, -0.7).normalize();
        private static final Vec3 SKY = new Vec3(-0.2, 1, 0.7).normalize();
        private static final Vec3 TOWARDS_LIGHT = new Vec3(0.2, -1, 1).normalize();

        private final View view;
        private final float cx;
        private final float cy;
        private final float focal;
        private VertexConsumer out;

        Lens(View view, float cx, float cy, float focal) {
            this.view = view;
            this.cx = cx;
            this.cy = cy;
            this.focal = focal;
        }

        VertexConsumer through(VertexConsumer target) {
            out = target;
            return this;
        }

        private static float dot(Vec3 a, float x, float y, float z) {
            return (float) (a.x * x + a.y * y + a.z * z);
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            float d = Math.max(0.05f, dot(view.forward, x, y, z));
            out.addVertex(cx + focal * dot(view.right, x, y, z) / d, cy - focal * dot(view.up, x, y, z) / d, DEPTH / d);
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int argb, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            float d = Math.max(0.05f, dot(view.forward, x, y, z));
            float shade = Math.min(1, 0.4f + 0.6f * (Math.max(0, dot(SUN, nx, ny, nz)) + Math.max(0, dot(SKY, nx, ny, nz))));
            out.addVertex(cx + focal * dot(view.right, x, y, z) / d, cy - focal * dot(view.up, x, y, z) / d, DEPTH / d,
                    Colors.multiply(argb, shade), u, v, overlay, light, (float) TOWARDS_LIGHT.x, (float) TOWARDS_LIGHT.y, (float) TOWARDS_LIGHT.z);
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            out.setColor(r, g, b, a);
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            out.setColor(argb);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            out.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            out.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            out.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            out.setNormal(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            out.setLineWidth(width);
            return this;
        }
    }
}
