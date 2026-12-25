package dev.ultimatechess.client.online;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.BoardSource;
import dev.ultimatechess.client.mixin.BiomeManagerAccessor;
import dev.ultimatechess.client.world.BoardKind;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.protocol.BoardInfo;
import dev.ultimatechess.core.protocol.ClientMessage;
import dev.ultimatechess.core.protocol.ServerMessage;
import dev.ultimatechess.core.protocol.WorldRoom;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.Minecraft;

/**
 * Shares boards with other users of the mod who are in the same Minecraft world. The chess server
 * only learns a hash that identifies the world, not which Minecraft server it belongs to.
 */
public final class Rooms {
    private static final int MAX_SHARED = 6;

    private final Online online;
    private String key;
    private Object level;
    private String levelKey;
    private boolean entered;
    private final Map<String, String> shown = new HashMap<>();
    private long demoAt;

    Rooms(Online online) {
        this.online = online;
    }

    /** Whether boards of this world are shared right now. */
    public boolean isShared() {
        return entered;
    }

    void left() {
        key = null;
        entered = false;
        shown.clear();
        Chess.boards().clearShared();
    }

    private String wanted(Minecraft mc) {
        if (!Chess.settings().shareBoards || mc.level == null || mc.getSingleplayerServer() != null && !mc.getSingleplayerServer().isPublished()) {
            return null;
        }
        if (level != mc.level) {
            level = mc.level;
            levelKey = WorldRoom.key(((BiomeManagerAccessor) mc.level.getBiomeManager()).ultimatechess$seed(), mc.level.dimension().identifier().toString());
        }
        return levelKey;
    }

    void tick() {
        if (!online.isOnline()) {
            return;
        }
        String now = wanted(Minecraft.getInstance());
        if (!Objects.equals(now, key)) {
            if (key != null) {
                online.send(new ClientMessage.LeaveRoom());
                left();
            }
            key = now;
            if (now != null) {
                online.send(new ClientMessage.JoinRoom(now));
            }
        }
        if (entered && System.currentTimeMillis() - demoAt > 400) {
            demoAt = System.currentTimeMillis();
            Chess.boards().own().stream().limit(MAX_SHARED).forEach(this::demo);
        }
    }

    void joined(ServerMessage.Room m) {
        if (!m.key().equals(key)) {
            return;
        }
        entered = true;
        shown.clear();
        m.boards().forEach(this::board);
        Chess.boards().own().stream().limit(MAX_SHARED).forEach(this::publish);
    }

    void board(BoardInfo b) {
        if (entered && b != null && b.id() != null && b.seats() != null && b.seats().length == 2) {
            Chess.boards().update(b, online.name().equals(b.owner()));
        }
    }

    void removed(String id) {
        if (entered) {
            Chess.boards().removeShared(id);
        }
    }

    /** Tells others about a new, moved or restyled board. */
    public void publish(WorldBoard b) {
        if (entered && b.owner() == null && Chess.boards().own().indexOf(b) < MAX_SHARED) {
            online.send(new ClientMessage.PutBoard(new BoardInfo(b.id(), null, b.kind().id, b.pos().x, b.pos().y, b.pos().z, b.yaw(), b.size(), b.look().encode(),
                    null, null, null, -1, null)));
        }
    }

    public void unpublish(WorldBoard b) {
        if (entered && b.shared() != null && b.owner() == null) {
            online.send(new ClientMessage.RemoveBoard(b.id()));
        }
        shown.remove(b.id());
    }

    /** Shows others the games that do not run on the server: against the computer, local ones and replays. */
    private void demo(WorldBoard b) {
        if (b.shared() == null) {
            return;
        }
        BoardSource s = b.source();
        BoardInfo.Demo demo = null;
        if (s != null && !(s instanceof OnlineSession)) {
            ChessGame g = s.game();
            StringBuilder moves = new StringBuilder();
            for (int i = 0; i < Math.min(s.shownPly(), 900); i++) {
                moves.append(i == 0 ? "" : " ").append(Move.uci(g.plies().get(i).move()));
            }
            demo = new BoardInfo.Demo(cut(name(s, 0), 40), cut(name(s, 1), 40), g.isStandardStart() ? null : g.startFen(), moves.toString(), cut(s.status(), 80));
        }
        String text = String.valueOf(demo);
        if (!text.equals(shown.getOrDefault(b.id(), "null"))) {
            shown.put(b.id(), text);
            online.send(new ClientMessage.ShowDemo(b.id(), demo));
        }
    }

    private static String name(BoardSource s, int side) {
        return s.detail(side).isEmpty() ? s.name(side) : s.name(side) + " (" + s.detail(side) + ")";
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }

    public void sit(WorldBoard b, int side) {
        online.send(new ClientMessage.Sit(b.id(), side));
    }

    public void ready(WorldBoard b, int base, int increment) {
        online.send(new ClientMessage.Ready(b.id(), base, increment));
    }

    /** Whether others can see and use this kind of board. */
    public static boolean isShareable(BoardKind kind) {
        return kind != BoardKind.CHESS_COM;
    }
}
