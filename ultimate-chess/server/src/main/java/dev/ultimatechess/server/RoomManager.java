package dev.ultimatechess.server;

import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.protocol.BoardInfo;
import dev.ultimatechess.core.protocol.ServerMessage;
import dev.ultimatechess.core.protocol.WorldRoom;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Boards placed in Minecraft worlds. Everyone in the same world and dimension shares a room and sees
 * the same boards, seats and games. Runs on the server's logic thread.
 */
final class RoomManager {
    private static final int MAX_BOARDS_PER_OWNER = 6;
    private static final int MAX_BOARDS = 80;

    private static final class Room {
        final Map<String, BoardInfo> boards = new LinkedHashMap<>();
        final Set<Session> members = new LinkedHashSet<>();
    }

    private final ChessServer server;
    private final Map<String, Room> rooms = new HashMap<>();

    RoomManager(ChessServer server) {
        this.server = server;
    }

    private Room roomOf(Session s) {
        return s.room == null ? null : rooms.get(s.room);
    }

    Set<Session> members(String key) {
        Room r = key == null ? null : rooms.get(key);
        return r == null ? Set.of() : r.members;
    }

    void join(Session s, String key) {
        if (!WorldRoom.isValid(key)) {
            s.problem("room", "Invalid room.");
            return;
        }
        if (key.equals(s.room)) {
            return;
        }
        leave(s);
        Room r = rooms.computeIfAbsent(key, k -> new Room());
        r.members.add(s);
        s.room = key;
        s.send(new ServerMessage.Room(key, java.util.List.copyOf(r.boards.values())));
        for (BoardInfo b : r.boards.values()) {
            LiveGame g = server.game(b.game());
            if (g != null) {
                s.send(new ServerMessage.Game(g.info(ChessServer.ticks()), g.sideOf(s)));
            }
        }
    }

    void leave(Session s) {
        Room r = roomOf(s);
        if (r == null) {
            return;
        }
        r.members.remove(s);
        s.room = null;
        for (BoardInfo b : java.util.List.copyOf(r.boards.values())) {
            boolean running = isRunning(b);
            if (b.owner().equals(s.name)) {
                r.boards.remove(b.id());
                broadcast(r, new ServerMessage.BoardRemoved(b.id()));
            } else if (!running && seatOf(b, s.name) >= 0) {
                String[] seats = b.seats().clone();
                seats[seatOf(b, s.name)] = null;
                update(r, b.withState(b.owner(), seats, b.game(), null, -1));
            }
        }
        if (r.members.isEmpty()) {
            rooms.values().remove(r);
        }
    }

    private boolean isRunning(BoardInfo b) {
        LiveGame g = server.game(b.game());
        return g != null && !g.isOver();
    }

    private static int seatOf(BoardInfo b, String name) {
        return name.equals(b.seats()[0]) ? 0 : name.equals(b.seats()[1]) ? 1 : -1;
    }

    private void broadcast(Room r, ServerMessage message) {
        for (Session s : r.members) {
            s.send(message);
        }
    }

    private void update(Room r, BoardInfo b) {
        r.boards.put(b.id(), b);
        broadcast(r, new ServerMessage.Board(b));
    }

    private static boolean isValid(BoardInfo b) {
        return b != null && b.id() != null && b.id().matches("[0-9a-f-]{8,36}") && b.kind() != null && b.kind().matches("[a-z]{1,16}")
                && Double.isFinite(b.x()) && Double.isFinite(b.y()) && Double.isFinite(b.z()) && Math.abs(b.x()) < 3.1e7 && Math.abs(b.z()) < 3.1e7
                && Math.abs(b.y()) < 5000 && Float.isFinite(b.yaw()) && b.scale() >= 0.5f && b.scale() <= 16 && (b.look() == null || b.look().length() <= 400);
    }

    void put(Session s, BoardInfo b) {
        Room r = roomOf(s);
        if (r == null || !isValid(b)) {
            s.problem("board", "The board could not be shared.");
            return;
        }
        BoardInfo known = r.boards.get(b.id());
        if (known != null) {
            if (known.owner().equals(s.name)) {
                update(r, b.withState(s.name, known.seats(), known.game(), known.offer(), known.offeredBy()).withDemo(known.demo()));
            }
            return;
        }
        long own = r.boards.values().stream().filter(o -> o.owner().equals(s.name)).count();
        if (own >= MAX_BOARDS_PER_OWNER || r.boards.size() >= MAX_BOARDS) {
            s.problem("board", "There are too many shared boards here.");
            return;
        }
        // After a lost connection the owner's board returns together with the game that is played on it.
        LiveGame g = server.runningOn(s.room, b.id());
        String[] seats = g == null ? new String[2] : new String[]{g.players[0].name, g.players[1].name};
        update(r, b.withState(s.name, seats, g == null ? null : g.id, null, -1).withDemo(null));
    }

    void demo(Session s, String id, BoardInfo.Demo demo) {
        Room r = roomOf(s);
        BoardInfo b = r == null || id == null ? null : r.boards.get(id);
        if (b != null && b.owner().equals(s.name) && !isRunning(b) && (demo == null || demo.isValid())) {
            update(r, b.withDemo(demo));
        }
    }

    void remove(Session s, String id) {
        Room r = roomOf(s);
        BoardInfo b = r == null || id == null ? null : r.boards.get(id);
        if (b != null && b.owner().equals(s.name)) {
            r.boards.remove(id);
            broadcast(r, new ServerMessage.BoardRemoved(id));
        }
    }

    void sit(Session s, String id, int side) {
        Room r = roomOf(s);
        BoardInfo b = r == null || id == null ? null : r.boards.get(id);
        if (b == null || side < -1 || side > 1) {
            s.problem("board", "This board is not shared.");
            return;
        }
        if (isRunning(b)) {
            if (seatOf(b, s.name) < 0 && side >= 0) {
                s.problem("board", "A game is being played here. You can watch it.");
            }
            return;
        }
        if (side >= 0 && b.seats()[side] != null && !b.seats()[side].equals(s.name)) {
            s.problem("board", "This seat is taken.");
            return;
        }
        for (BoardInfo other : java.util.List.copyOf(r.boards.values())) {
            int seat = seatOf(other, s.name);
            if (seat >= 0 && !isRunning(other) && (other != b || seat != side)) {
                String[] seats = other.seats().clone();
                seats[seat] = null;
                update(r, other.withState(other.owner(), seats, other.game(), null, -1));
            }
        }
        if (side >= 0) {
            BoardInfo current = r.boards.get(id);
            String[] seats = current.seats().clone();
            seats[side] = s.name;
            update(r, current.withState(current.owner(), seats, current.game(), null, -1));
        }
    }

    void ready(Session s, String id, TimeControl control) {
        Room r = roomOf(s);
        BoardInfo b = r == null || id == null ? null : r.boards.get(id);
        int side = b == null ? -1 : seatOf(b, s.name);
        if (side < 0 || control == null || isRunning(b)) {
            s.problem("board", "Take a seat first.");
            return;
        }
        String offer = control.baseSeconds() + "+" + control.incrementSeconds();
        Session opponent = null;
        for (Session o : r.members) {
            if (o.name.equals(b.seats()[side ^ 1])) {
                opponent = o;
            }
        }
        if (opponent != null && b.offeredBy() == (side ^ 1) && offer.equals(b.offer())) {
            if (server.runningGame(s) != null || server.runningGame(opponent) != null) {
                s.problem("busy", "One of you is still playing another game.");
                return;
            }
            LiveGame g = server.startGame(side == 0 ? s : opponent, side == 0 ? opponent : s, control, false, s.room, id);
            gameStarted(g);
        } else {
            update(r, b.withState(b.owner(), b.seats(), b.game(), offer, side));
        }
    }

    /** Links a new game to its board. After a rematch the players have swapped seats. */
    void gameStarted(LiveGame g) {
        Room r = g.room == null ? null : rooms.get(g.room);
        BoardInfo b = r == null ? null : r.boards.get(g.board);
        if (b != null) {
            update(r, b.withState(b.owner(), new String[]{g.players[0].name, g.players[1].name}, g.id, null, -1).withDemo(null));
        }
    }

    /** Frees the seats of players who left the world during the game. */
    void gameEnded(LiveGame g) {
        Room r = g.room == null ? null : rooms.get(g.room);
        BoardInfo b = r == null ? null : r.boards.get(g.board);
        if (b == null || !g.id.equals(b.game())) {
            return;
        }
        String[] seats = b.seats().clone();
        for (int side = 0; side < 2; side++) {
            String name = seats[side];
            if (name != null && r.members.stream().noneMatch(m -> m.name.equals(name))) {
                seats[side] = null;
            }
        }
        update(r, b.withState(b.owner(), seats, b.game(), null, -1));
    }
}
