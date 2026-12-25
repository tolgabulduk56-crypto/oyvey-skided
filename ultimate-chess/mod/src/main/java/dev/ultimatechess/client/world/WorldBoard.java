package dev.ultimatechess.client.world;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.Settings;
import dev.ultimatechess.client.game.BoardSource;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.model.Mesh;
import dev.ultimatechess.client.model.PieceMeshes;
import dev.ultimatechess.client.model.PieceStyle;
import dev.ultimatechess.client.model.Profile;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.Squares;
import dev.ultimatechess.core.protocol.BoardInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A board standing in the world, with everything needed to draw it and to find out what is pointed at. */
public final class WorldBoard {
    private static final Position START = Position.start();
    private static Mesh glowRing;

    private final String id;
    private final BoardKind kind;
    private Vec3 pos;
    private float yaw;
    private float size;
    private float cos;
    private float sin;
    private BoardLook look;
    private BoardSource source;
    private String owner;
    private BoardInfo shared;
    private Baked base;
    private final Baked[][] pieces = new Baked[3][12];
    private final int[] light = new int[65];
    private long lightTick = Long.MIN_VALUE;
    final PieceMotion motion = new PieceMotion();
    /** Selected square while playing at this board, or -1. */
    int selected = -1;
    /** Brightness wave after a move on electric boards, in seconds of {@link PieceMotion#now()}. */
    double pulse = -10;

    public WorldBoard(String id, BoardKind kind, Vec3 pos, float yaw, float size, BoardLook look) {
        this.id = id;
        this.kind = kind;
        this.look = look;
        place(pos, yaw, size);
        java.util.Arrays.fill(light, Baked.FULL_LIGHT);
    }

    /** Moves, turns or resizes the board. */
    public void place(Vec3 newPos, float newYaw, float newSize) {
        boolean rebuild = base == null || newYaw != yaw || newSize != size;
        pos = newPos;
        yaw = newYaw;
        size = newSize;
        double a = Math.toRadians(yaw);
        cos = (float) -Math.cos(a);
        sin = (float) Math.sin(a);
        lightTick = Long.MIN_VALUE;
        if (rebuild) {
            invalidate();
        }
    }

    public void setLook(BoardLook l) {
        if (!l.equals(look)) {
            look = l;
            invalidate();
        }
    }

    /** Forgets the built geometry after materials or display options changed. */
    void invalidate() {
        base = null;
        for (Baked[] p : pieces) {
            java.util.Arrays.fill(p, null);
        }
        lightTick = Long.MIN_VALUE;
    }

    public String id() {
        return id;
    }

    public BoardKind kind() {
        return kind;
    }

    public Vec3 pos() {
        return pos;
    }

    /** Direction White looks at, in Minecraft's degrees. */
    public float yaw() {
        return yaw;
    }

    /** Edge length in blocks. */
    public float size() {
        return size;
    }

    public BoardLook look() {
        return look;
    }

    /** Name of the player whose board this is, or null for one's own. */
    public String owner() {
        return owner;
    }

    public void setOwner(String name) {
        owner = name;
    }

    /** What the chess server knows about the board, or null while it is not shared. */
    public BoardInfo shared() {
        return shared;
    }

    void setShared(BoardInfo info) {
        shared = info;
    }

    public BoardSource source() {
        return source;
    }

    public void setSource(BoardSource s) {
        source = s;
        selected = -1;
    }

    /** The position on the board. */
    public Position position() {
        return source == null ? START : source.position();
    }

    float cos() {
        return cos;
    }

    float sin() {
        return sin;
    }

    /** Edge length of a square in blocks. */
    public float unit() {
        return size / (2 * BoardModel.FRAME);
    }

    /** Whether the board rests on a table; larger ones lie on the ground. */
    public boolean isTable() {
        return size <= 3.5f;
    }

    /** Height of the squares above the ground. */
    public float surface() {
        if (kind == BoardKind.ELECTRIC) {
            return isTable() ? 0.82f + 0.05f * size : 0.35f;
        }
        return isTable() ? 0.75f + 0.05f * size : 0.07f;
    }

    public Vec3 toWorld(double x, double y, double z) {
        return new Vec3(pos.x + x * cos + z * sin, pos.y + y, pos.z - x * sin + z * cos);
    }

    /** Converts a direction or, after subtracting {@link #pos()}, a point to board coordinates. */
    public Vec3 toLocal(Vec3 v) {
        return new Vec3(v.x * cos - v.z * sin, v.y, v.x * sin + v.z * cos);
    }

    static float squareX(int square) {
        return Squares.file(square) - 3.5f;
    }

    static float squareZ(int square) {
        return 3.5f - Squares.rank(square);
    }

    public Vec3 squareCenter(int square) {
        return toWorld(squareX(square) * unit(), surface(), squareZ(square) * unit());
    }

    /** Place where a player sits. */
    public Vec3 seat(int side) {
        float d = isTable() ? BoardModel.seatDistance(size) : size / 2 + 0.8f;
        return toWorld(0, 0, side == Position.WHITE ? d : -d);
    }

    /** Eye of a seated player. */
    public Vec3 eye(int side) {
        float d = size / 2 + 0.2f + 0.05f * size;
        return toWorld(0, surface() + 0.45f + 0.33f * size, side == Position.WHITE ? d : -d);
    }

    /** Direction a player of this side looks at. */
    public float seatYaw(int side) {
        return side == Position.WHITE ? yaw : yaw + 180;
    }

    /** Side whose seat is nearer to a point. */
    public int sideOf(Vec3 point) {
        return toLocal(point.subtract(pos)).z >= 0 ? Position.WHITE : Position.BLACK;
    }

    public AABB bounds() {
        double r = size * 0.95 + 1;
        return new AABB(pos.x - r, pos.y - 0.2, pos.z - r, pos.x + r, pos.y + surface() + 2.6 + size * 0.75, pos.z + r);
    }

    // ------------------------------------------------------------ drawing

    int[] light() {
        return light;
    }

    void updateLight(LightSampler sampler, long tick) {
        if (tick - lightTick < 10 && tick >= lightTick) {
            return;
        }
        lightTick = tick;
        Settings s = Chess.settings();
        int least = Math.round((kind == BoardKind.ELECTRIC ? Math.max(0.55f, s.lighting) : s.lighting) * 15);
        if (s.enhancedVisibility) {
            least = 15;
        }
        float y = surface() + 0.3f;
        if (size <= 1.5f) {
            java.util.Arrays.fill(light, sampler.at(toWorld(0, y, 0), least));
            return;
        }
        for (int i = 0; i < 64; i++) {
            light[i] = sampler.at(toWorld(squareX(i) * unit(), y, squareZ(i) * unit()), least);
        }
        light[Baked.BODY] = sampler.at(toWorld(0, y, 0), least);
    }

    /** Reads the light of the world. */
    interface LightSampler {
        /** @return packed light with at least the given block light */
        int at(Vec3 where, int least);
    }

    Baked base() {
        if (base == null) {
            base = BoardModel.build(this);
        }
        return base;
    }

    /** Geometry of a piece with its foot at the origin. */
    Baked piece(int piece, int lod) {
        int type = Position.typeOf(piece);
        int color = Position.colorOf(piece);
        int i = color * 6 + type - 1;
        Baked b = pieces[lod][i];
        if (b == null) {
            b = buildPiece(type, color, lod);
            pieces[lod][i] = b;
        }
        return b;
    }

    private Baked buildPiece(int type, int color, int lod) {
        PieceStyle style = look.pieces();
        boolean electric = kind == BoardKind.ELECTRIC;
        boolean white = color == Position.WHITE;
        int body = white ? look.white() : look.black();
        int tile = style == PieceStyle.STAUNTON ? look.wood().lightTile == 4 ? 4 : 1 : 0;
        int accent = 0;
        if (electric) {
            body = white ? 0xFFDCEBF5 : 0xFF2C3644;
            accent = white ? look.glow() : counterGlow(look.glow());
            tile = 5;
        } else if (kind == BoardKind.CHESS_COM) {
            body = white ? 0xFFF5F2EA : 0xFF4B4844;
            tile = 0;
        }
        if (Chess.settings().enhancedVisibility) {
            body = white ? 0xFFFFFCF2 : electric ? 0xFF1B2430 : 0xFF262120;
        }
        // Knights look to the opponent's side but show their profile to the players.
        double turn = type == Position.KNIGHT ? Math.toRadians(white ? 38 : 218) : 0;
        float c = (float) Math.cos(turn);
        float s = (float) Math.sin(turn);
        float u = unit();
        Baked b = new Baked();
        b.mesh(PieceMeshes.get(style, type, lod), 0, 0, 0, cos * c - sin * s, sin * c + cos * s, u, u, new int[]{body, Baked.shade(body, white ? 0.38f : 0.42f), accent}, tile, electric);
        if (electric) {
            if (glowRing == null) {
                Mesh.Builder g = new Mesh.Builder().tone(Mesh.ACCENT);
                g.lathe(new Profile(1, 0.3f, 0).line(0.365f, 0).line(0.365f, 0.045f).line(0.3f, 0.045f), 20, null);
                glowRing = g.build();
            }
            b.mesh(glowRing, 0, 0, 0, cos, sin, u, u, new int[]{accent, accent, accent}, 0, true);
        }
        return b;
    }

    /** Glow of the black pieces: the opposite side of the color wheel. */
    static int counterGlow(int glow) {
        float[] hsb = java.awt.Color.RGBtoHSB(glow >> 16 & 255, glow >> 8 & 255, glow & 255, null);
        return Colors.mix(java.awt.Color.HSBtoRGB((hsb[0] + 0.52f) % 1, Math.max(0.75f, hsb[1]), 1), 0xFFFF7A3C, 0.35f) | 0xFF000000;
    }
}
