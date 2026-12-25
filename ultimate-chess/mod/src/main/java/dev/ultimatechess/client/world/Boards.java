package dev.ultimatechess.client.world;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.Settings;
import dev.ultimatechess.client.game.BoardSource;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.client.game.ReplaySource;
import dev.ultimatechess.client.sound.Sounds;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.util.JsonFile;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** All boards of the current world: remembers them, finds out what is pointed at and handles clicks. */
public final class Boards {
    private static final int LIMIT = 24;

    /** A board as it is written to {@code boards.json}. */
    private record Stored(String world, String dimension, String id, String kind, double x, double y, double z, float yaw, float size, String look) {
    }

    private enum Target {
        PANEL, SQUARE, SEAT
    }

    private record Pointer(WorldBoard board, Target target, int value, float x, float y, double distance) {
    }

    private JsonFile<Stored[]> file;
    private List<Stored> stored;
    private final List<WorldBoard> own = new ArrayList<>();
    private final Map<String, WorldBoard> remote = new HashMap<>();
    private final Map<WorldBoard, BoardPanel> panels = new HashMap<>();
    private final Placement placement = new Placement(this);
    private final Seat seat = new Seat();
    private ClientLevel level;
    private String world = "";
    private Pointer pointer;
    private WorldBoard target;
    private BoardRenderer renderer;

    public void initialize() {
        renderer = new BoardRenderer(this);
    }

    // ------------------------------------------------------------ storage

    private List<Stored> stored() {
        if (stored == null) {
            file = new JsonFile<>(Chess.directory().resolve("boards.json"), Stored[].class, () -> new Stored[0]);
            stored = new ArrayList<>(List.of(file.load()));
            stored.removeIf(java.util.Objects::isNull);
        }
        return stored;
    }

    private void save() {
        List<Stored> all = stored();
        String dimension = level.dimension().identifier().toString();
        all.removeIf(s -> s.world.equals(world) && s.dimension.equals(dimension));
        for (WorldBoard b : own) {
            all.add(new Stored(world, dimension, b.id(), b.kind().id, b.pos().x, b.pos().y, b.pos().z, b.yaw(), b.size(), b.look().encode()));
        }
        try {
            file.save(all.toArray(Stored[]::new));
        } catch (IOException e) {
            Chess.LOG.error("Cannot save the boards", e);
        }
    }

    private static String worldName(Minecraft mc) {
        if (mc.getSingleplayerServer() != null) {
            return "local/" + mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
        }
        ServerData s = mc.getCurrentServer();
        return s == null ? "server/unknown" : "server/" + s.ip.toLowerCase(Locale.ROOT);
    }

    private void enter(Minecraft mc) {
        leave();
        level = mc.level;
        if (level == null) {
            return;
        }
        world = worldName(mc);
        String dimension = level.dimension().identifier().toString();
        for (Stored s : stored()) {
            if (s.world != null && s.world.equals(world) && dimension.equals(s.dimension)) {
                BoardKind kind = BoardKind.of(s.kind);
                own.add(new WorldBoard(s.id, kind, new Vec3(s.x, s.y, s.z), s.yaw, Math.max(1, Math.min(8, s.size)), BoardLook.decode(s.look, kind)));
            }
        }
    }

    private void leave() {
        seat.clear();
        placement.cancel();
        pointer = null;
        target = null;
        Chess.sessions().closeAll();
        own.clear();
        remote.clear();
        panels.clear();
        level = null;
    }

    // ------------------------------------------------------------- access

    public Placement placement() {
        return placement;
    }

    public Seat seat() {
        return seat;
    }

    public List<WorldBoard> own() {
        return own;
    }

    /** Boards to draw: one's own, shared ones and the preview while placing. */
    List<WorldBoard> shown() {
        List<WorldBoard> all = new ArrayList<>(own);
        all.addAll(remote.values());
        if (placement.ghost() != null) {
            all.add(placement.ghost());
        }
        return all;
    }

    WorldBoard ghost() {
        return placement.ghost();
    }

    BoardPanel panel(WorldBoard b) {
        return panels.computeIfAbsent(b, x -> new BoardPanel(this, x));
    }

    public boolean isMine(WorldBoard b) {
        return b.owner() == null;
    }

    /** The board on which the next game shall appear, chosen on a board's panel. */
    public WorldBoard target() {
        return target;
    }

    public void setTarget(WorldBoard b) {
        target = b;
    }

    /** Puts a new game on the chosen board, if there is one. */
    public void attachToTarget(GameSession s) {
        if (target != null && own.contains(target)) {
            attach(target, s);
        }
        target = null;
    }

    public void attach(WorldBoard b, BoardSource s) {
        if (b.source() instanceof GameSession old && old != s && !old.isOver()) {
            old.close();
        }
        b.setSource(s);
    }

    public WorldBoard boardOf(BoardSource s) {
        for (WorldBoard b : own) {
            if (b.source() == s) {
                return b;
            }
        }
        for (WorldBoard b : remote.values()) {
            if (b.source() == s) {
                return b;
            }
        }
        return null;
    }

    public void replace(GameSession old, GameSession next) {
        WorldBoard b = boardOf(old);
        if (b != null) {
            b.setSource(next);
            if (next != null && seat.board() == b && next.playerSide() >= 0) {
                seat.sit(b, next.playerSide());
            }
        }
    }

    public Vec3 soundPosition(GameSession s) {
        WorldBoard b = boardOf(s);
        return b == null || seat.board() == b ? null : b.toWorld(0, b.surface(), 0);
    }

    // ------------------------------------------------------------- change

    public boolean canAdd() {
        return level != null && own.size() < LIMIT;
    }

    void add(WorldBoard b) {
        if (!canAdd()) {
            return;
        }
        b.motion.setup = PieceMotion.now();
        own.add(b);
        save();
    }

    /** Puts up a board without the placement mode, used by commands and tests. */
    public WorldBoard place(BoardKind kind, Vec3 pos, float yaw, float size) {
        WorldBoard b = new WorldBoard(java.util.UUID.randomUUID().toString(), kind, pos, yaw, size, BoardLook.current(kind));
        add(b);
        return b;
    }

    void changed(WorldBoard b) {
        save();
    }

    public void remove(WorldBoard b) {
        if (seat.board() == b) {
            seat.stand();
        }
        if (own.remove(b)) {
            if (b.source() instanceof GameSession s) {
                b.setSource(null);
                if (s != Chess.sessions().current()) {
                    Chess.sessions().remove(s);
                }
            }
            save();
        }
        panels.remove(b);
        if (target == b) {
            target = null;
        }
    }

    /** Applies the materials chosen in the settings to all own boards. */
    public void restyle() {
        for (WorldBoard b : own) {
            b.setLook(BoardLook.current(b.kind()));
        }
        shown().forEach(WorldBoard::invalidate);
        if (level != null) {
            save();
        }
    }

    // ---------------------------------------------------------------- tick

    public void tick(Minecraft mc) {
        if (mc.level != level) {
            enter(mc);
        }
        if (level == null || mc.isPaused()) {
            return;
        }
        seat.tick(mc);
        for (WorldBoard b : own) {
            if (b.source() instanceof ReplaySource r) {
                r.tick();
            }
        }
        if (mc.player != null && !seat.isSeated() && !mc.player.getAbilities().flying && !mc.player.isSpectator() && !mc.player.isPassenger()) {
            for (WorldBoard b : shown()) {
                if (b != ghost()) {
                    keepOut(b, mc.player);
                }
            }
        }
    }

    /** Tables are only drawn by this mod, so the player is gently kept from walking through them. */
    private void keepOut(WorldBoard b, LocalPlayer p) {
        if (!b.isTable()) {
            return;
        }
        Vec3 l = b.toLocal(p.position().subtract(b.pos()));
        if (l.y > b.surface() - 0.15 || l.y < -1.7) {
            return;
        }
        double hx = (b.kind() == BoardKind.ELECTRIC ? BoardModel.FRAME : BoardModel.TRAY) * b.unit() + 0.28;
        double hz = 4.75 * b.unit() + 0.28;
        double ox = hx - Math.abs(l.x);
        double oz = hz - Math.abs(l.z);
        if (ox <= 0 || oz <= 0 || Math.min(ox, oz) > 0.7) {
            return;
        }
        Vec3 push = ox < oz ? new Vec3(Math.copySign(ox, l.x), 0, 0) : new Vec3(0, 0, Math.copySign(oz, l.z));
        Vec3 w = b.toWorld(push.x, 0, push.z).subtract(b.pos());
        AABB next = p.getBoundingBox().move(w.x, 0, w.z);
        if (p.level().noCollision(p, next)) {
            p.setPos(p.getX() + w.x, p.getY(), p.getZ() + w.z);
        }
    }

    /** Called by the renderer when pieces of a board started to move. */
    void onMoved(WorldBoard b) {
        Settings s = Chess.settings();
        Minecraft mc = Minecraft.getInstance();
        if (!s.particles || mc.level == null || b.motion.taken.isEmpty() || mc.player == null || mc.player.position().distanceTo(b.pos()) > 40) {
            return;
        }
        for (PieceMotion.Taken t : b.motion.taken) {
            Vec3 at = b.squareCenter(t.square).add(0, 0.6 * b.unit(), 0);
            boolean white = Position.colorOf(t.piece) == Position.WHITE;
            ParticleOptions p = b.kind() == BoardKind.ELECTRIC ? ParticleTypes.ELECTRIC_SPARK
                    : new BlockParticleOption(ParticleTypes.BLOCK, (white ? Blocks.BIRCH_PLANKS : Blocks.DARK_OAK_PLANKS).defaultBlockState());
            double k = b.unit();
            for (int i = 0; i < 9; i++) {
                double a = Math.random() * 2 * Math.PI;
                mc.level.addParticle(p, at.x + Math.cos(a) * 0.2 * k, at.y, at.z + Math.sin(a) * 0.2 * k, Math.cos(a) * 0.35 * k, 0.25 * k + Math.random() * 0.2, Math.sin(a) * 0.35 * k);
            }
        }
    }

    // ------------------------------------------------------------- pointer

    /** Finds what the crosshair points at; called once per frame. */
    void updatePointer(Camera camera, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (pointer != null && pointer.target == Target.PANEL) {
            panel(pointer.board).point(-1e4f, -1e4f);
        }
        pointer = null;
        if (mc.player == null || mc.level == null) {
            return;
        }
        seat.aim(mc.player);
        boolean first = !camera.isDetached();
        Vec3 eye = first || seat.isSeated() ? seat.isSeated() ? seat.board().eye(seat.side()) : camera.position() : mc.player.getEyePosition(partial);
        Vec3 look = first ? new Vec3(camera.forwardVector()) : mc.player.getViewVector(partial);
        placement.update(eye, look);
        if (mc.screen != null || placement.isActive() || mc.player.isSpectator() && !Chess.settings().panels) {
            return;
        }
        Pointer best = null;
        for (WorldBoard b : shown()) {
            Pointer p = point(b, eye, look);
            if (p != null && (best == null || p.distance < best.distance)) {
                best = p;
            }
        }
        if (best == null || !seat.isSeated() && isBlocked(mc, eye, look, best.distance)) {
            return;
        }
        pointer = best;
        if (best.target == Target.PANEL) {
            panel(best.board).point(best.x, best.y);
        }
    }

    private static boolean isBlocked(Minecraft mc, Vec3 eye, Vec3 look, double distance) {
        if (mc.hitResult instanceof EntityHitResult e && e.getLocation().distanceTo(eye) < distance) {
            return true;
        }
        HitResult h = mc.level.clip(new ClipContext(eye, eye.add(look.scale(distance - 0.05)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        return h.getType() != HitResult.Type.MISS;
    }

    private Pointer point(WorldBoard b, Vec3 eye, Vec3 look) {
        if (eye.distanceTo(b.pos()) > 14 + 2 * b.size()) {
            return null;
        }
        Pointer best = null;
        if (Chess.settings().panels) {
            double[] h = panel(b).hit(eye, look);
            if (h != null) {
                best = new Pointer(b, Target.PANEL, 0, (float) h[0], (float) h[1], h[2]);
            }
        }
        Vec3 o = b.toLocal(eye.subtract(b.pos())).subtract(0, b.surface(), 0).scale(1 / b.unit());
        Vec3 d = b.toLocal(look);
        double reach = (7 + b.size()) / b.unit();
        // Pieces are upright cylinders
        Position pos = b.position();
        double pieceDistance = Double.MAX_VALUE;
        int pieceSquare = -1;
        for (int s = 0; s < 64; s++) {
            if (pos.at(s) != 0) {
                double t = cylinder(o, d, WorldBoard.squareX(s), WorldBoard.squareZ(s), 0.31, HEIGHTS[Position.typeOf(pos.at(s))]);
                if (t < pieceDistance) {
                    pieceDistance = t;
                    pieceSquare = s;
                }
            }
        }
        int planeSquare = -1;
        double planeDistance = Double.MAX_VALUE;
        if (d.y < -1e-6 && o.y > 0) {
            double t = -o.y / d.y;
            double x = o.x + d.x * t;
            double z = o.z + d.z * t;
            if (Math.abs(x) < 4 && Math.abs(z) < 4) {
                planeSquare = (int) Math.floor(4 - z) * 8 + (int) Math.floor(x + 4);
                planeDistance = t;
            } else if (Math.abs(x) < 4.6 && Math.abs(z) < 4.6) {
                planeDistance = t;
            }
        }
        int square = choose(b, pos, pieceSquare, planeSquare);
        double t = square == pieceSquare && pieceSquare >= 0 ? pieceDistance : planeDistance;
        if (square >= 0 && t < reach && (best == null || t * b.unit() < best.distance)) {
            best = new Pointer(b, Target.SQUARE, square, 0, 0, t * b.unit());
        }
        if (b.isTable() && !seat.isSeated()) {
            double k = BoardModel.seatDistance(b.size()) / b.unit();
            for (int side = 0; side < 2; side++) {
                Vec3 low = o.add(0, b.surface() / b.unit(), 0);
                double s = cylinder(low, d, 0, side == Position.WHITE ? k : -k, 0.26 / b.unit(), 0.58 / b.unit());
                if (s < reach && (best == null || s * b.unit() < best.distance)) {
                    best = new Pointer(b, Target.SEAT, side, 0, 0, s * b.unit());
                }
            }
        }
        return best;
    }

    private static final double[] HEIGHTS = {0, 0.85, 1.05, 1.2, 0.95, 1.45, 1.6};

    /** Prefers squares the selected piece can go to, so that tall pieces in front do not get in the way. */
    private static int choose(WorldBoard b, Position pos, int pieceSquare, int planeSquare) {
        if (b.selected >= 0) {
            for (int s : new int[]{planeSquare, pieceSquare}) {
                if (s >= 0 && findMove(pos, b.selected, s) != Move.NONE) {
                    return s;
                }
            }
        }
        return pieceSquare >= 0 ? pieceSquare : planeSquare;
    }

    /** @return distance to an upright cylinder standing on y = 0, or a huge number */
    private static double cylinder(Vec3 o, Vec3 d, double cx, double cz, double r, double h) {
        double ox = o.x - cx;
        double oz = o.z - cz;
        double a = d.x * d.x + d.z * d.z;
        double best = Double.MAX_VALUE;
        if (a > 1e-9) {
            double p = ox * d.x + oz * d.z;
            double q = ox * ox + oz * oz - r * r;
            double disc = p * p - a * q;
            if (disc < 0) {
                return best;
            }
            double t = (-p - Math.sqrt(disc)) / a;
            double y = o.y + d.y * t;
            if (t > 0 && y >= 0 && y <= h) {
                best = t;
            }
        }
        if (d.y < -1e-6 && o.y > h) {
            double t = (h - o.y) / d.y;
            double x = ox + d.x * t;
            double z = oz + d.z * t;
            if (x * x + z * z <= r * r) {
                best = Math.min(best, t);
            }
        }
        return best;
    }

    private static int findMove(Position pos, int from, int to) {
        for (int m : pos.legalMovesFrom(from)) {
            if (Move.to(m) == to) {
                return m;
            }
        }
        return Move.NONE;
    }

    /** Square of this board under the crosshair if clicking it would do something, or -1. */
    int hoveredSquare(WorldBoard b) {
        if (pointer == null || pointer.board != b || pointer.target != Target.SQUARE || b.source() == null) {
            return -1;
        }
        Position pos = b.position();
        if (!b.source().controls(pos.sideToMove())) {
            return -1;
        }
        int s = pointer.value;
        boolean own = pos.at(s) != 0 && Position.colorOf(pos.at(s)) == pos.sideToMove();
        return own || b.selected >= 0 && findMove(pos, b.selected, s) != Move.NONE ? s : -1;
    }

    /** Text for the hint below the crosshair, or null. */
    public String hint() {
        if (pointer == null) {
            return null;
        }
        return switch (pointer.target) {
            case SEAT -> "Sit down as " + (pointer.value == Position.WHITE ? "White" : "Black");
            case SQUARE -> pointer.board.source() == null && !seat.isSeated() ? "Sit down" : null;
            case PANEL -> null;
        };
    }

    // --------------------------------------------------------------- input

    /** Handles a click of the attack or use key. @return whether Minecraft must ignore it */
    public boolean click(boolean attack) {
        if (placement.isActive()) {
            placement.click(attack);
            return true;
        }
        if (pointer == null) {
            return seat.isSeated();
        }
        WorldBoard b = pointer.board;
        switch (pointer.target) {
            case PANEL -> {
                panel(b).click();
                Sounds.click();
            }
            case SEAT -> sit(b, pointer.value);
            case SQUARE -> clickSquare(b, pointer.value);
        }
        Minecraft mc = Minecraft.getInstance();
        if (!seat.isSeated() && mc.player != null) {
            mc.player.swing(InteractionHand.MAIN_HAND, false);
        }
        return true;
    }

    /** Whether holding the attack key must not break blocks behind a board. */
    public boolean blocksMining() {
        return pointer != null || seat.isSeated() || placement.isActive();
    }

    public boolean scroll(double amount) {
        return placement.scroll(amount);
    }

    private void clickSquare(WorldBoard b, int square) {
        BoardSource s = b.source();
        if (s == null) {
            if (!seat.isSeated()) {
                sit(b, b.sideOf(Minecraft.getInstance().gameRenderer.getMainCamera().position()));
            }
            return;
        }
        Position pos = s.position();
        if (!s.controls(pos.sideToMove()) || s.shownPly() != s.game().size()) {
            b.selected = -1;
            return;
        }
        if (b.selected >= 0 && b.selected != square) {
            int move = findMove(pos, b.selected, square);
            if (move != Move.NONE) {
                if (Move.promotion(move) != 0) {
                    int from = b.selected;
                    if (Chess.settings().autoQueen) {
                        play(b, Move.of(from, square, Position.QUEEN));
                    } else {
                        Minecraft.getInstance().setScreen(new PromotionScreen(pos.sideToMove(), type -> play(b, Move.of(from, square, type))));
                    }
                } else {
                    play(b, move);
                }
                return;
            }
        }
        boolean own = pos.at(square) != 0 && Position.colorOf(pos.at(square)) == pos.sideToMove();
        if (own) {
            b.selected = b.selected == square ? -1 : square;
            Sounds.click();
        } else {
            if (b.selected >= 0) {
                Sounds.ILLEGAL.play(0.5f, 1);
            }
            b.selected = -1;
        }
    }

    private void play(WorldBoard b, int move) {
        b.selected = -1;
        BoardSource s = b.source();
        if (s != null && s.play(move) && seat.board() == b && Chess.settings().flipLocalBoard && s instanceof GameSession g && g.playerSide() < 0 && !g.isOver()) {
            seat.sit(b, g.game().sideToMove());
        }
    }

    // --------------------------------------------------------------- seats

    public void sit(WorldBoard b, int side) {
        if (Chess.settings().sitDown) {
            seat.sit(b, side);
        }
        if (b.source() instanceof GameSession s) {
            Chess.sessions().focus(s);
        }
    }

    public void stand() {
        seat.stand();
    }

    boolean isSeatedAt(WorldBoard b) {
        return seat.board() == b;
    }

    /** Puts the avatar of a seated player on the stool. */
    public void pose(Avatar avatar, AvatarRenderState state) {
        WorldBoard b = seat.board();
        if (b == null || avatar != Minecraft.getInstance().player) {
            return;
        }
        sitOn(b, seat.side(), state);
    }

    private static void sitOn(WorldBoard b, int side, AvatarRenderState state) {
        Vec3 at = b.seat(side);
        state.x = at.x;
        // The hip of the model is 0.7 blocks above its origin.
        state.y = at.y + (b.isTable() ? 0.56 - 0.62 : -0.62);
        state.z = at.z;
        state.isPassenger = true;
        state.isCrouching = false;
        state.bodyRot = b.seatYaw(side);
        state.walkAnimationSpeed = 0;
    }

    /** Key binding: sits down at the nearest board or stands up. */
    public void toggleSeat() {
        if (seat.isSeated()) {
            seat.stand();
            return;
        }
        LocalPlayer p = Minecraft.getInstance().player;
        WorldBoard best = null;
        for (WorldBoard b : shown()) {
            if (p != null && b != ghost() && p.position().distanceTo(b.pos()) < 8 + b.size() && (best == null || p.position().distanceTo(b.pos()) < p.position().distanceTo(best.pos()))) {
                best = b;
            }
        }
        if (best != null) {
            sit(best, best.sideOf(p.position()));
        }
    }
}
