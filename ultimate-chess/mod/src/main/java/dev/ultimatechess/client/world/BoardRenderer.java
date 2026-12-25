package dev.ultimatechess.client.world;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.Settings;
import dev.ultimatechess.client.UltimateChess;
import dev.ultimatechess.client.game.BoardSource;
import dev.ultimatechess.client.gfx.Atlas;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.Font;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.model.PieceMeshes;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/** Draws the boards together with Minecraft's entities, so that lighting, fog and shader packs apply. */
public final class BoardRenderer {
    private static final Identifier MATERIALS = Identifier.fromNamespaceAndPath(UltimateChess.MOD_ID, "textures/materials.png");
    private static final RenderType SOLID = RenderTypes.entitySolid(MATERIALS);
    /** Marks and light effects: transparent, always bright and without writing depth. */
    private static final RenderType OVERLAY = RenderType.create("ultimatechess_overlay",
            RenderSetup.builder(RenderPipelines.EYES).withTexture("Sampler0", MATERIALS).bufferSize(RenderType.SMALL_BUFFER_SIZE).createRenderSetup());
    private static final RenderType PANEL = RenderType.create("ultimatechess_panel",
            RenderSetup.builder(RenderPipelines.EYES).withTexture("Sampler0", Atlas.ID, () -> Atlas.get().texture().getSampler()).bufferSize(RenderType.SMALL_BUFFER_SIZE).createRenderSetup());

    private static final int SOFT_SQUARE = 9;
    private static final int SHADOW = 10;
    private static final int RING = 11;
    private static final int DISC = 12;
    private static final int FRAME = 13;
    private static final int GLOW_SPOT = 8;
    private static final float LABEL_SQUARE = 100;

    /** A board that is drawn in this frame. */
    private record Visible(WorldBoard board, double distance, float pixelsPerSquare, BoardPanel.Frame panel) {
    }

    private final Boards boards;
    private final List<Visible> visible = new ArrayList<>();
    private final Canvas whiteLabels = new Canvas();
    private final Canvas blackLabels = new Canvas();
    private int labelGeneration = -1;
    private Vec3 viewer = Vec3.ZERO;
    private double now;

    /** @param world whether this renderer draws the boards of the world; the other one draws pictures */
    BoardRenderer(Boards boards, boolean world) {
        this.boards = boards;
        if (world) {
            WorldRenderEvents.END_EXTRACTION.register(this::extract);
            WorldRenderEvents.BEFORE_ENTITIES.register(this::submit);
            // The block behind a board is not what the player points at.
            WorldRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, outline) -> !boards.blocksMining());
        }
    }

    /** Draws a board at once for a picture in the interface. */
    void picture(WorldBoard b, Vec3 eye, float pixelsPerSquare, MultiBufferSource.BufferSource buffers, UnaryOperator<VertexConsumer> lens) {
        viewer = eye;
        now = PieceMotion.now();
        prepareLabels();
        Atlas.get().upload();
        Visible v = new Visible(b, eye.distanceTo(b.toWorld(0, b.surface(), 0)), pixelsPerSquare, null);
        solid(v, lens.apply(buffers.getBuffer(SOLID)));
        buffers.endBatch();
        marks(v, lens.apply(buffers.getBuffer(OVERLAY)));
        buffers.endBatch();
        if (Chess.settings().worldCoordinates && pixelsPerSquare > 22) {
            coordinates(b, lens.apply(buffers.getBuffer(RenderTypes.text(Atlas.ID))));
            buffers.endBatch();
        }
    }

    // ------------------------------------------------------------- prepare

    private void extract(WorldExtractionContext context) {
        visible.clear();
        now = PieceMotion.now();
        viewer = context.camera().position();
        Minecraft mc = Minecraft.getInstance();
        boards.updatePointer(context.camera(), context.tickCounter().getGameTimeDeltaPartialTick(false));
        Settings s = Chess.settings();
        double projection = mc.getWindow().getHeight() / 2.0 / Math.tan(Math.toRadians(mc.options.fov().get()) / 2);
        for (WorldBoard b : boards.shown()) {
            double distance = Math.max(0.3, viewer.distanceTo(b.toWorld(0, b.surface(), 0)) - b.size() * 0.35);
            if (distance > s.renderDistance || context.frustum() != null && !context.frustum().isVisible(b.bounds())) {
                continue;
            }
            b.updateLight((where, least) -> light(context, where, least), context.world().getGameTime());
            float duration = s.animationMillis / 1000 * 2.1f;
            if (b.motion.update(b.position(), duration)) {
                b.pulse = now;
                boards.onMoved(b);
            }
            BoardPanel.Frame panel = s.panels && b != boards.ghost() ? boards.panel(b).prepare(viewer, distance, projection) : null;
            visible.add(new Visible(b, distance, (float) (projection * b.unit() / distance), panel));
        }
        if (!visible.isEmpty()) {
            prepareLabels();
            Atlas.get().upload();
        }
    }

    private static int light(WorldExtractionContext context, Vec3 where, int least) {
        int packed = LevelRenderer.getLightColor(context.world(), BlockPos.containing(where));
        return LightTexture.pack(Math.max(LightTexture.block(packed), least), LightTexture.sky(packed));
    }

    private void prepareLabels() {
        int generation = Atlas.get().generation();
        if (generation == labelGeneration && whiteLabels.quads().vertices() > 0) {
            return;
        }
        labelGeneration = generation;
        labels(whiteLabels, false);
        labels(blackLabels, true);
    }

    /** Coordinates as one side sees them, on a sheet of 9 x 9 squares. */
    private static void labels(Canvas c, boolean black) {
        c.begin(1, 9 * LABEL_SQUARE, 9 * LABEL_SQUARE);
        TextStyle st = new TextStyle(Font.SEMIBOLD, 25);
        for (int i = 0; i < 8; i++) {
            String file = String.valueOf((char) ('a' + (black ? 7 - i : i)));
            String rank = String.valueOf((char) ('1' + (black ? i : 7 - i)));
            c.textCentered(file, (i + 1) * LABEL_SQUARE - c.width(file, st) / 2, 8.725f * LABEL_SQUARE, st, -1);
            c.textCentered(rank, 0.275f * LABEL_SQUARE - c.width(rank, st) / 2, (i + 1) * LABEL_SQUARE, st, -1);
        }
    }

    // -------------------------------------------------------------- submit

    private void submit(WorldRenderContext context) {
        if (visible.isEmpty()) {
            return;
        }
        PoseStack pose = context.matrices();
        SubmitNodeCollector queue = context.commandQueue();
        for (Visible v : visible) {
            WorldBoard b = v.board;
            queue.submitCustomGeometry(pose, SOLID, (p, out) -> solid(v, out));
            if (v.pixelsPerSquare > 5) {
                queue.order(1).submitCustomGeometry(pose, OVERLAY, (p, out) -> marks(v, out));
            }
            if (Chess.settings().worldCoordinates && v.pixelsPerSquare > 22) {
                queue.order(1).submitCustomGeometry(pose, RenderTypes.text(Atlas.ID), (p, out) -> coordinates(b, out));
            }
            if (v.panel != null) {
                queue.submitCustomGeometry(pose, SOLID, (p, out) -> plate(v.panel, out));
                queue.order(2).submitCustomGeometry(pose, PANEL, (p, out) ->
                        v.panel.surface().emit(v.panel.quads(), out, viewer, v.panel.scale(), -1, -1));
            }
        }
    }

    private float dx(Vec3 world) {
        return (float) (world.x - viewer.x);
    }

    private float dy(Vec3 world) {
        return (float) (world.y - viewer.y);
    }

    private float dz(Vec3 world) {
        return (float) (world.z - viewer.z);
    }

    private float pulse(WorldBoard b) {
        if (b.kind() != BoardKind.ELECTRIC) {
            return 1;
        }
        float wave = (float) Math.max(0, 1 - (now - b.pulse) / 0.9);
        return 0.86f + 0.08f * (float) Math.sin(now * 1.7) + 0.35f * wave * wave;
    }

    /** Slow up and down of floating boards. */
    private float hover(WorldBoard b) {
        return b.kind() == BoardKind.ELECTRIC && b.isTable() ? 0.008f * (float) Math.sin(now * 1.1) : 0;
    }

    private void solid(Visible v, VertexConsumer out) {
        WorldBoard b = v.board;
        int[] light = b.light();
        float pulse = pulse(b);
        b.base().emit(out, dx(b.pos()), dy(b.pos()), dz(b.pos()), light, pulse);
        int lod = v.pixelsPerSquare > 105 ? PieceMeshes.NEAR : v.pixelsPerSquare > 34 ? PieceMeshes.MEDIUM : PieceMeshes.FAR;
        boolean enhanced = Chess.settings().enhancedVisibility;
        float scale = enhanced ? 1.16f : 1;
        boolean ghost = b == boards.ghost();
        Position pos = b.position();
        for (int s = 0; s < 64; s++) {
            int piece = pos.at(s);
            if (piece == 0) {
                continue;
            }
            PieceMotion.Slide slide = b.motion.slideTo(s);
            float x = WorldBoard.squareX(s);
            float z = WorldBoard.squareZ(s);
            float y = 0;
            if (slide != null) {
                float t = slide.progress(now);
                x = WorldBoard.squareX(slide.from) + (x - WorldBoard.squareX(slide.from)) * t;
                z = WorldBoard.squareZ(slide.from) + (z - WorldBoard.squareZ(slide.from)) * t;
                y = slide.lift * (float) Math.sin(Math.PI * t);
            } else if (s == b.selected) {
                y = 0.13f + 0.03f * (float) Math.sin(now * 4);
            }
            y += b.motion.drop(s, now) * 5;
            int tint = ghost ? 0x6038D6FF : s == b.selected ? 0x30FFE9A8 : 0;
            piece(b, piece, x, y, z, lod, light[s], pulse, scale, tint, out);
        }
        for (PieceMotion.Taken t : b.motion.taken) {
            float k = (float) Math.max(0, Math.min(1, (now - t.start) / PieceMotion.VANISH));
            if (k < 1) {
                piece(b, t.piece, WorldBoard.squareX(t.square), k * 0.25f, WorldBoard.squareZ(t.square), lod, light[t.square], pulse, scale * (1 - k * k), 0, out);
            }
        }
        captured(b, pos, Math.max(lod, PieceMeshes.MEDIUM), light[Baked.BODY], pulse, out);
    }

    private void piece(WorldBoard b, int piece, float x, float y, float z, int lod, int light, float pulse, float scale, int tint, VertexConsumer out) {
        float u = b.unit();
        Vec3 at = b.toWorld(x * u, b.surface() + y * u + (b.kind() == BoardKind.ELECTRIC ? 0.02f * u + hover(b) : 0), z * u);
        b.piece(piece, lod).emitPiece(out, dx(at), dy(at), dz(at), light, pulse, scale, tint);
    }

    private static final int[] FULL_SET = {0, 8, 2, 2, 2, 1, 0};

    /** Captured pieces stand in rows next to the player who took them. */
    private void captured(WorldBoard b, Position pos, int lod, int light, float pulse, VertexConsumer out) {
        float u = b.unit();
        float ground = b.isTable() && b.kind() != BoardKind.ELECTRIC ? b.surface() - 0.048f : b.isTable() ? b.surface() : 0.002f;
        for (int side = 0; side < 2; side++) {
            int slot = 0;
            float sign = side == Position.WHITE ? 1 : -1;
            for (int type = Position.QUEEN; type >= Position.PAWN; type--) {
                int missing = Math.max(0, FULL_SET[type] - pos.count(side ^ 1, type));
                for (int i = 0; i < missing; i++, slot++) {
                    float x = sign * (4.82f + 0.5f * (slot / 8));
                    float z = sign * (4.1f - 0.52f * (slot % 8));
                    float y = b.kind() == BoardKind.ELECTRIC ? 0.02f * (float) Math.sin(now * 1.5 + slot) : 0;
                    Vec3 at = b.toWorld(x * u, ground + y, z * u);
                    b.piece(Position.piece(side ^ 1, type), lod).emitPiece(out, dx(at), dy(at), dz(at), light, pulse, 0.56f, 0);
                }
            }
        }
    }

    // --------------------------------------------------------------- marks

    private void mark(VertexConsumer out, WorldBoard b, float x, float z, float half, float y, int tile, int color) {
        float u = b.unit();
        float[][] corners = {{x - half, z - half, 0, 0}, {x - half, z + half, 0, 1}, {x + half, z + half, 1, 1}, {x + half, z - half, 1, 0}};
        for (float[] c : corners) {
            Vec3 w = b.toWorld(c[0] * u, y, c[1] * u);
            out.addVertex(dx(w), dy(w), dz(w), color, Baked.u(tile, c[2]), Baked.v(tile, c[3]), OverlayTexture.NO_OVERLAY, Baked.FULL_LIGHT, 0, 1, 0);
        }
    }

    private void square(VertexConsumer out, WorldBoard b, int square, float half, float y, int tile, int color) {
        mark(out, b, WorldBoard.squareX(square), WorldBoard.squareZ(square), half, y, tile, color);
    }

    private void marks(Visible v, VertexConsumer out) {
        WorldBoard b = v.board;
        Settings set = Chess.settings();
        boolean electric = b.kind() == BoardKind.ELECTRIC;
        float y = b.surface() + 0.0012f + (float) v.distance * 0.0007f;
        float step = 0.0006f + (float) v.distance * 0.0003f;
        Position pos = b.position();
        if (electric && b.isTable()) {
            beam(out, b);
        }
        // Soft contact shadows
        if (v.pixelsPerSquare > 14) {
            for (int s = 0; s < 64; s++) {
                if (pos.at(s) != 0) {
                    PieceMotion.Slide slide = b.motion.slideTo(s);
                    float x = WorldBoard.squareX(s);
                    float z = WorldBoard.squareZ(s);
                    float a = s == b.selected ? 0.3f : 0.5f;
                    if (slide != null) {
                        float t = slide.progress(now);
                        x = WorldBoard.squareX(slide.from) + (x - WorldBoard.squareX(slide.from)) * t;
                        z = WorldBoard.squareZ(slide.from) + (z - WorldBoard.squareZ(slide.from)) * t;
                        a = 0.3f;
                    }
                    mark(out, b, x, z, 0.47f, y, electric ? GLOW_SPOT : SHADOW, electric
                            ? Colors.alpha(Position.colorOf(pos.at(s)) == Position.WHITE ? b.look().glow() : WorldBoard.counterGlow(b.look().glow()), 0.4f) : Colors.alpha(0xFF000000, a));
                }
            }
        }
        BoardSource source = b.source();
        int last = pos.lastMove();
        if (source != null && source.shownPly() > 0) {
            last = source.game().plies().get(source.shownPly() - 1).move();
        }
        boolean enhanced = set.enhancedVisibility;
        if (set.highlightLast && last != Move.NONE) {
            int color = electric ? Colors.alpha(Colors.mix(b.look().glow(), 0xFFFFFFFF, 0.3f), 0.55f) : Colors.alpha(0xFFF6D743, enhanced ? 0.8f : 0.5f);
            square(out, b, Move.from(last), 0.5f, y + step, electric ? FRAME : SOFT_SQUARE, color);
            square(out, b, Move.to(last), 0.5f, y + step, electric ? FRAME : SOFT_SQUARE, color);
        }
        if (pos.inCheck()) {
            float p = 0.7f + 0.3f * (float) Math.sin(now * 5);
            square(out, b, pos.kingSquare(pos.sideToMove()), 0.78f, y + 2 * step, GLOW_SPOT, Colors.alpha(0xFFFF2E22, p));
            square(out, b, pos.kingSquare(pos.sideToMove()), 0.5f, y + 2 * step, FRAME, Colors.alpha(0xFFFF4A3A, p));
        }
        if (b.selected >= 0) {
            square(out, b, b.selected, 0.5f, y + 3 * step, FRAME, 0xE07EDB5A);
            if (set.legalMoves) {
                for (int m : pos.legalMovesFrom(b.selected)) {
                    boolean capture = pos.isCapture(m);
                    square(out, b, Move.to(m), capture ? 0.47f : 0.17f, y + 3 * step, capture ? RING : DISC, capture ? 0xD0F06A4A : electric ? 0xD09CF58A : 0xB03C7A2E);
                }
            }
        }
        int hover = boards.hoveredSquare(b);
        if (hover >= 0 && hover != b.selected) {
            square(out, b, hover, 0.5f, y + 4 * step, FRAME, 0x90FFFFFF);
        }
        if (electric) {
            // A ring of light spreads from the target of the last move.
            float w = (float) ((now - b.pulse) / 0.9);
            if (w > 0 && w < 1 && last != Move.NONE) {
                square(out, b, Move.to(last), 0.5f + 3 * w, y + 5 * step, RING, Colors.alpha(b.look().glow(), 0.6f * (1 - w)));
            }
        }
    }

    /** Light between the projector and the floating board. */
    private void beam(VertexConsumer out, WorldBoard b) {
        float r0 = 0.1f * (0.5f + 0.25f * b.size());
        float r1 = 3.3f * b.unit();
        float y0 = 0.2f;
        float y1 = b.surface() - 0.17f;
        int low = Colors.alpha(b.look().glow(), 0.34f);
        int high = Colors.alpha(b.look().glow(), 0.02f);
        int n = 20;
        for (int i = 0; i < n; i++) {
            double t0 = 2 * Math.PI * i / n;
            double t1 = 2 * Math.PI * (i + 1) / n;
            Vec3[] p = {b.toWorld(r0 * Math.cos(t0), y0, r0 * Math.sin(t0)), b.toWorld(r0 * Math.cos(t1), y0, r0 * Math.sin(t1)),
                    b.toWorld(r1 * Math.cos(t1), y1, r1 * Math.sin(t1)), b.toWorld(r1 * Math.cos(t0), y1, r1 * Math.sin(t0))};
            for (int side = 0; side < 2; side++) {
                for (int k = 0; k < 4; k++) {
                    int j = side == 0 ? k : 3 - k;
                    out.addVertex(dx(p[j]), dy(p[j]), dz(p[j]), j < 2 ? low : high, Baked.u(0, 0.5f), Baked.v(0, 0.5f), OverlayTexture.NO_OVERLAY, Baked.FULL_LIGHT, 0, 1, 0);
                }
            }
        }
    }

    private void coordinates(WorldBoard b, VertexConsumer out) {
        float k = b.unit() / LABEL_SQUARE;
        double y = b.surface() + 0.022 * b.unit() + 0.002;
        int light = b.kind() == BoardKind.ELECTRIC ? Baked.FULL_LIGHT : b.light()[Baked.BODY];
        int tint = switch (b.kind()) {
            case WOODEN -> Colors.luminance(b.look().wood().frame) > 0.45f ? 0xFF3A2A1C : 0xFFE8D2A4;
            case ELECTRIC -> b.look().glow();
            case CHESS_COM -> 0xFF4C6A36;
        };
        for (int side = 0; side < 2; side++) {
            int sign = side == 0 ? 1 : -1;
            float half = 4.5f * b.unit() * sign;
            Vec3 origin = b.toWorld(-half, y, -half);
            Vec3 zero = b.toWorld(0, 0, 0);
            Vec3 right = b.toWorld(k * sign, 0, 0).subtract(zero);
            Vec3 down = b.toWorld(0, 0, k * sign).subtract(zero);
            new Billboard(origin, right, down).emit((side == 0 ? whiteLabels : blackLabels).quads(), out, viewer, 1, tint, light);
        }
    }

    /** Dark back of a panel. It writes depth, so that clouds and water behind it stay behind. */
    private void plate(BoardPanel.Frame f, VertexConsumer out) {
        Billboard s = f.surface();
        Vec3 back = s.right().cross(s.down()).normalize().scale(0.006);
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < 4; i++) {
                int c = side == 0 ? 3 - i : i;
                float x = c == 0 || c == 3 ? 5 : f.width() - 5;
                float y = c < 2 ? 5 : f.height() - 5;
                Vec3 w = s.origin().add(s.right().scale(x)).add(s.down().scale(y)).add(back);
                out.addVertex(dx(w), dy(w), dz(w), 0xFF14161B, Baked.u(0, 0.5f), Baked.v(0, 0.5f), OverlayTexture.NO_OVERLAY, Baked.FULL_LIGHT, 0, 1, 0);
            }
        }
    }
}
