package dev.ultimatechess.client.world;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.Settings;
import dev.ultimatechess.client.chesscom.ChessComAccount;
import dev.ultimatechess.client.chesscom.ChessComSource;
import dev.ultimatechess.client.game.BoardSource;
import dev.ultimatechess.client.game.DemoSource;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.client.game.ReplaySource;
import dev.ultimatechess.client.game.Sessions;
import dev.ultimatechess.client.online.DirectSession;
import dev.ultimatechess.client.online.OnlineSession;
import dev.ultimatechess.client.sound.Sounds;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Toasts;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.direct.DirectMessage;
import dev.ultimatechess.core.library.GameRecord;
import dev.ultimatechess.core.protocol.BoardInfo;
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
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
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
    /** Start of the ids of boards that only exist for one direct game. */
    private static final String DIRECT = "direct-";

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
    /** Shared boards whose owner is on this Minecraft server. */
    private final List<WorldBoard> present = new ArrayList<>();
    private final Map<WorldBoard, BoardPanel> panels = new HashMap<>();
    private final Placement placement = new Placement(this);
    private final Seat seat = new Seat();
    private ClientLevel level;
    private String world = "";
    private Pointer pointer;
    private WorldBoard target;
    private BoardRenderer renderer;
    private int ticks;

    public void initialize() {
        renderer = new BoardRenderer(this, true);
        BoardPicture.register(this);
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
        Chess.sessions().leaveWorld();
        own.clear();
        remote.clear();
        present.clear();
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
        all.addAll(present);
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
        if (target != null && shared(target.id()) == target) {
            show(target, s);
        }
        target = null;
    }

    /** Boards of other players that are visible right now. */
    public List<WorldBoard> present() {
        return List.copyOf(present);
    }

    /** A board of this world by its id, one's own or a shared one; null when there is none. */
    public WorldBoard shared(String id) {
        for (WorldBoard b : own) {
            if (b.id().equals(id)) {
                return b;
            }
        }
        return id == null ? null : remote.get(id);
    }

    /** Shows a game on a board and ends the one that was there. */
    public void show(WorldBoard b, BoardSource s) {
        BoardSource old = b.source();
        b.setSource(s);
        if (old instanceof GameSession g && g != s && g != Chess.sessions().current()) {
            Chess.sessions().remove(g);
        }
        if (s instanceof GameSession g) {
            Chess.sessions().add(g);
        }
    }

    // ------------------------------------------------------------- sharing

    private static boolean isValid(BoardInfo b) {
        return b.kind() != null && Double.isFinite(b.x()) && Double.isFinite(b.y()) && Double.isFinite(b.z()) && Float.isFinite(b.yaw()) && Float.isFinite(b.scale())
                && b.owner() != null && b.owner().length() <= 24;
    }

    /** Takes over the state of a shared board from the chess server. */
    public void update(BoardInfo b, boolean mine) {
        WorldBoard w = shared(b.id());
        if (!isValid(b) || mine != (w == null ? mine : w.owner() == null) || mine && w == null) {
            return;
        }
        if (!mine) {
            BoardKind kind = BoardKind.of(b.kind());
            Vec3 at = new Vec3(b.x(), b.y(), b.z());
            float size = Math.max(1, Math.min(8, b.scale()));
            BoardLook look = BoardLook.decode(b.look(), kind);
            if (w == null) {
                w = new WorldBoard(b.id(), kind, at, b.yaw(), size, look);
                w.setOwner(b.owner());
                w.motion.setup = PieceMotion.now();
                remote.put(b.id(), w);
                checkPresence();
            } else if (!w.pos().equals(at) || w.yaw() != b.yaw() || w.size() != size) {
                w.place(at, b.yaw(), size);
            }
            w.setLook(look);
            demo(w, b.demo());
        }
        BoardInfo before = w.shared();
        w.setShared(b);
        String me = Chess.online().name();
        int side = me.equals(b.seats()[0]) ? 0 : me.equals(b.seats()[1]) ? 1 : -1;
        TimeControl proposal = b.proposal();
        boolean offered = side >= 0 && proposal != null && b.offeredBy() == (side ^ 1) && (before == null || !b.offer().equals(before.offer()) || before.offeredBy() != b.offeredBy());
        boolean joined = side >= 0 && b.seats()[side ^ 1] != null && (before == null || !b.seats()[side ^ 1].equals(before.seats()[side ^ 1]));
        if (offered || joined) {
            Sounds.NOTIFY.play();
            String opponent = b.seats()[side ^ 1];
            WorldBoard here = w;
            Toasts.show(offered ? "timer" : "armchair", opponent, offered ? "Proposes a friendly game: " + (proposal.isUnlimited() ? "no clock" : proposal.label()) + "."
                    : "Sat down opposite you.", Theme.ACCENT, () -> here.shared() != null && opponent.equals(here.shared().seats()[side ^ 1])
                    && (!offered || proposal.equals(here.shared().proposal()) && here.shared().offeredBy() == b.offeredBy()));
            if (seat.board() == w) {
                TableScreen.offered(w);
            }
        }
    }

    private void demo(WorldBoard w, BoardInfo.Demo d) {
        if (d == null || !d.isValid()) {
            if (w.source() instanceof DemoSource) {
                w.setSource(null);
            }
        } else if (w.source() instanceof DemoSource s) {
            int before = s.game().size();
            s.show(d);
            if (s.game().size() == before + 1) {
                Sessions.moveSound(s.game().positionAt(before), s.game().lastMove(), w.toWorld(0, w.surface(), 0));
            }
        } else if (!(w.source() instanceof GameSession g) || g.isOver()) {
            show(w, new DemoSource(d));
        }
    }

    public void removeShared(String id) {
        WorldBoard w = remote.remove(id);
        if (w != null) {
            present.remove(w);
            gone(w);
        }
        for (WorldBoard b : own) {
            if (b.id().equals(id)) {
                b.setShared(null);
            }
        }
    }

    private void gone(WorldBoard w) {
        if (seat.board() == w) {
            seat.stand();
        }
        BoardSource s = w.source();
        w.setSource(null);
        if (s instanceof GameSession g && g.playerSide() < 0) {
            Chess.sessions().remove(g);
        }
        panels.remove(w);
        if (target == w) {
            target = null;
        }
    }

    /** The connection to the chess server is gone, and with it the boards of others. */
    public void clearShared() {
        for (WorldBoard w : List.copyOf(remote.values())) {
            if (w.shared() != null) {
                remote.remove(w.id());
                present.remove(w);
                gone(w);
            }
        }
        own.forEach(b -> b.setShared(null));
    }

    /** Shows the inviting player's board for a direct game; null when it stands too far away. */
    public WorldBoard addDirect(String game, String owner, DirectMessage.Place p) {
        Vec3 at = new Vec3(p.x(), p.y(), p.z());
        LocalPlayer player = Minecraft.getInstance().player;
        for (WorldBoard b : shown()) {
            if (b.pos().distanceTo(at) < 0.5) {
                return b;
            }
        }
        if (player == null || player.position().distanceTo(at) > 24) {
            return null;
        }
        BoardKind kind = BoardKind.of(p.kind());
        WorldBoard w = new WorldBoard(DIRECT + game, kind, at, p.yaw(), Math.max(1, Math.min(8, p.size())), BoardLook.current(kind));
        w.setOwner(owner);
        w.motion.setup = PieceMotion.now();
        remote.put(w.id(), w);
        checkPresence();
        return w;
    }

    /** Keeps the board of a direct game for the rematch. */
    public void renameDirect(String game, String next) {
        WorldBoard w = remote.remove(DIRECT + game);
        if (w != null) {
            remote.put(DIRECT + next, w);
        }
    }

    public void removeDirect(String game) {
        WorldBoard w = remote.remove(DIRECT + game);
        if (w != null) {
            present.remove(w);
            gone(w);
        }
    }

    /** Names of the Minecraft players who sit at a board, or null when that is unknown. */
    private static String[] seated(WorldBoard b) {
        if (b.shared() != null && (b.shared().seats()[0] != null || b.shared().seats()[1] != null)) {
            return b.shared().seats();
        }
        return b.source() instanceof DirectSession d && !d.isOver() ? new String[]{d.name(0), d.name(1)} : null;
    }

    /** Name of the Minecraft account behind a name on the chess server, where guests carry a tilde. */
    static String account(String name) {
        return name != null && name.startsWith("~") ? name.substring(1) : name;
    }

    /** Shows only boards of players who really are on this Minecraft server. */
    private void checkPresence() {
        present.clear();
        ClientPacketListener net = Minecraft.getInstance().getConnection();
        for (WorldBoard w : remote.values()) {
            if (net != null && net.getPlayerInfo(account(w.owner())) != null) {
                present.add(w);
            }
        }
    }

    /** Frees seats this player has left without standing up properly. */
    private void checkSeats(LocalPlayer p) {
        String me = Chess.online().name();
        for (WorldBoard b : shown()) {
            BoardInfo s = b.shared();
            if (s == null || !me.equals(s.seats()[0]) && !me.equals(s.seats()[1]) || b.source() instanceof GameSession g && !g.isOver()) {
                continue;
            }
            boolean away = p.position().distanceTo(b.pos()) > 10 + b.size();
            if (away || Chess.settings().sitDown && seat.board() != b) {
                Chess.online().rooms().sit(b, -1);
            }
        }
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
        Chess.online().rooms().publish(b);
    }

    /** Puts up a board without the placement mode, used by commands and tests. */
    public WorldBoard place(BoardKind kind, Vec3 pos, float yaw, float size) {
        WorldBoard b = new WorldBoard(java.util.UUID.randomUUID().toString(), kind, pos, yaw, size, BoardLook.current(kind));
        add(b);
        return b;
    }

    void changed(WorldBoard b) {
        save();
        Chess.online().rooms().publish(b);
    }

    public void remove(WorldBoard b) {
        if (seat.board() == b) {
            seat.stand();
        }
        if (own.contains(b)) {
            Chess.online().rooms().unpublish(b);
            own.remove(b);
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
            own.forEach(Chess.online().rooms()::publish);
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
        if (++ticks % 20 == 0 && mc.player != null) {
            checkPresence();
            if (Chess.online().rooms().isShared()) {
                checkSeats(mc.player);
            }
        }
        for (WorldBoard b : own) {
            if (b.kind() == BoardKind.CHESS_COM) {
                follow(b, mc.player);
            }
            if (b.source() instanceof ReplaySource || b.source() instanceof ChessComSource) {
                b.source().tick();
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

    /** Keeps a Chess.com board supplied with games while the player is near it. */
    private static void follow(WorldBoard b, LocalPlayer p) {
        ChessComAccount a = Chess.account();
        if (p != null && p.position().distanceTo(b.pos()) < 48) {
            a.watch();
        }
        boolean feed = b.source() instanceof ChessComSource;
        if (b.source() == null) {
            b.setSource(ChessComSource.of(a));
        } else if (feed && a.latest().isEmpty() && a.ongoing().isEmpty()) {
            b.setSource(null);
        }
    }

    /** The own Chess.com board that is closest to the player, or null. */
    public WorldBoard nearestChessCom() {
        LocalPlayer p = Minecraft.getInstance().player;
        return p == null ? null : own.stream().filter(b -> b.kind() == BoardKind.CHESS_COM)
                .min(java.util.Comparator.comparingDouble(b -> b.pos().distanceTo(p.position()))).orElse(null);
    }

    /** Replays a certain game on a Chess.com board. */
    public void showChessCom(WorldBoard b, GameRecord g) {
        ChessComSource s = b.source() instanceof ChessComSource x ? x : ChessComSource.of(Chess.account());
        if (s != null) {
            s.show(g);
            b.setSource(s);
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
        int pieceUse = 0;
        for (int s = 0; s < 64; s++) {
            if (pos.at(s) != 0) {
                double t = cylinder(o, d, WorldBoard.squareX(s), WorldBoard.squareZ(s), 0.31, HEIGHTS[Position.typeOf(pos.at(s))]);
                int use = t == Double.MAX_VALUE ? 0 : use(b, pos, s);
                if (use > pieceUse || use == pieceUse && t < pieceDistance) {
                    pieceDistance = t;
                    pieceSquare = s;
                    pieceUse = use;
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
        // Pieces are picked by what is seen of them, but the target of a move by its square, even behind a tall piece.
        int planeUse = planeSquare < 0 ? 0 : use(b, pos, planeSquare);
        int square = pieceSquare < 0 || planeUse == 2 || planeUse > pieceUse ? planeSquare : pieceSquare;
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

    /** What a click on a square does: 2 makes a move, 1 selects a piece, 0 nothing. */
    private static int use(WorldBoard b, Position pos, int square) {
        if (b.source() == null || !b.source().controls(pos.sideToMove())) {
            return 0;
        }
        if (b.selected >= 0 && findMove(pos, b.selected, square) != Move.NONE) {
            return 2;
        }
        return pos.at(square) != 0 && Position.colorOf(pos.at(square)) == pos.sideToMove() ? 1 : 0;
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
        return use(b, b.position(), pointer.value) > 0 ? pointer.value : -1;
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
        GameSession game = b.source() instanceof GameSession g ? g : null;
        boolean running = game != null && !game.isOver();
        if (running && game.playerSide() >= 0) {
            side = game.playerSide();
        }
        if (b.shared() != null && Chess.online().isOnline()) {
            if (running && game instanceof OnlineSession o && o.isSpectator() || b.owner() != null && b.source() instanceof DemoSource) {
                Toasts.show("eye", "This board is in use", "You can watch the game from here.", Theme.MUTED);
                return;
            }
            if (!running) {
                String me = Chess.online().name();
                String[] seats = b.shared().seats();
                if (seats[side] != null && !seats[side].equals(me)) {
                    side ^= 1;
                }
                if (seats[side] != null && !seats[side].equals(me)) {
                    Toasts.show("armchair", "Both seats are taken", "You can watch the game from here.", Theme.MUTED);
                    return;
                }
                if (!me.equals(seats[side])) {
                    Chess.online().rooms().sit(b, side);
                }
            }
        }
        if (Chess.settings().sitDown) {
            seat.sit(b, side);
        }
        if (game != null) {
            Chess.sessions().focus(game);
        }
        Minecraft mc = Minecraft.getInstance();
        if (b.source() == null && mc.screen == null && b.kind() != BoardKind.CHESS_COM) {
            mc.setScreen(new TableScreen(b));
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
        if (avatar == Minecraft.getInstance().player) {
            if (seat.board() != null) {
                sitOn(seat.board(), seat.side(), state);
            }
            return;
        }
        if (!(avatar instanceof Player p) || p.walkAnimation.speed() > 0.1f) {
            return;
        }
        String name = p.getGameProfile().name();
        for (int i = 0; i < own.size() + present.size(); i++) {
            WorldBoard b = i < own.size() ? own.get(i) : present.get(i - own.size());
            String[] s = seated(b);
            for (int side = 0; s != null && side < 2; side++) {
                if (name.equals(account(s[side])) && avatar.position().distanceTo(b.pos()) < 9 + b.size()) {
                    sitOn(b, side, state);
                    return;
                }
            }
        }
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
