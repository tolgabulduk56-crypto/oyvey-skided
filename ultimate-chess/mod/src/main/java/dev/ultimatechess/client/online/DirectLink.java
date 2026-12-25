package dev.ultimatechess.client.online;

import com.mojang.authlib.GameProfile;
import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Toasts;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.direct.DirectMessage;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;

/**
 * Friendly games between two players of one Minecraft server without any chess server. Moves travel
 * as private messages ({@code /msg}) that both mods hide from the chat. Nothing is ever sent before
 * the player invites somebody or accepts an invitation.
 */
public final class DirectLink {
    /** Slow enough for the spam protection of Minecraft servers. */
    private static final long SEND_INTERVAL = 1300;
    private static final long ECHO_TIMEOUT = 6000;
    private static final long INVITE_TIMEOUT = 120_000;
    private static final int MAX_ATTEMPTS = 3;
    private static final Pattern WORD = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private record Outgoing(String player, DirectMessage message, int attempt) {
    }

    private record Open(Invitation invitation, DirectMessage.Place place, String board, long expires) {
    }

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Open> open = new LinkedHashMap<>();
    private final Map<String, DirectSession> sessions = new HashMap<>();
    private final Deque<Outgoing> queue = new ArrayDeque<>();
    private final Map<String, Long> lastInvite = new HashMap<>();
    private Outgoing waiting;
    private long sentAt;
    private String problem;

    public void initialize() {
        ClientReceiveMessageEvents.ALLOW_CHAT.register((message, signed, sender, type, time) -> !handle(message, sender, type));
        ClientReceiveMessageEvents.ALLOW_GAME.register((message, overlay) -> overlay || !handle(message, null, null));
    }

    /** Whether the player is on a server where private messages can work. */
    public boolean isAvailable() {
        Minecraft mc = Minecraft.getInstance();
        return Chess.settings().directLink && mc.getConnection() != null && mc.player != null
                && (mc.getSingleplayerServer() == null || mc.getSingleplayerServer().isPublished());
    }

    public boolean isPresent(String player) {
        ClientPacketListener net = Minecraft.getInstance().getConnection();
        return net != null && net.getPlayerInfo(player) != null;
    }

    /** Names of the other players on this Minecraft server. */
    public static List<String> players() {
        ClientPacketListener net = Minecraft.getInstance().getConnection();
        List<String> out = new ArrayList<>();
        if (net != null) {
            for (PlayerInfo p : net.getOnlinePlayers()) {
                String name = p.getProfile().name();
                if (WORD.matcher(name).matches() && !name.equals(Chess.playerName())) {
                    out.add(name);
                }
            }
        }
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    /** Set while the server does not seem to deliver messages. */
    public String problem() {
        return problem;
    }

    public List<Invitation> invitations() {
        return open.values().stream().map(Open::invitation).toList();
    }

    // -------------------------------------------------------- invitations

    /** @param color own side: 0 white, 1 black, 2 random */
    public void invite(String player, TimeControl control, int color, WorldBoard board) {
        int mine = color == 2 ? random.nextInt(2) : color;
        String id = DirectMessage.next(Long.toString(random.nextInt(1_679_616), 36));
        DirectMessage.Place place = board == null || !Rooms.isShareable(board.kind()) ? null
                : new DirectMessage.Place(board.kind().id, board.pos().x, board.pos().y, board.pos().z, board.yaw(), board.size());
        open.values().removeIf(o -> !o.invitation.incoming() && o.invitation.player().equals(player));
        open.put(id, new Open(new Invitation(id, player, 0, control, mine, false, true), null, board == null ? null : board.id(), System.currentTimeMillis() + INVITE_TIMEOUT));
        send(player, new DirectMessage.Invite(id, player, control.baseSeconds(), control.incrementSeconds(), mine ^ 1, place));
    }

    void answer(Invitation i, boolean accept) {
        Open o = open.remove(i.id());
        if (o == null) {
            return;
        }
        if (!accept) {
            send(i.player(), new DirectMessage.Decline(i.id()));
            return;
        }
        send(i.player(), new DirectMessage.Accept(i.id()));
        DirectSession s = start(i.id(), i.player(), i.color(), i.control());
        WorldBoard board = o.place == null ? null : Chess.boards().addDirect(i.id(), i.player(), o.place);
        show(s, board);
    }

    void cancel(Invitation i) {
        open.remove(i.id());
        if (!i.incoming()) {
            send(i.player(), new DirectMessage.Decline(i.id()));
        }
    }

    private DirectSession start(String id, String opponent, int side, TimeControl control) {
        DirectSession s = new DirectSession(this, id, Chess.playerName(), opponent, side, control);
        sessions.put(id, s);
        return s;
    }

    private static void show(DirectSession s, WorldBoard board) {
        Chess.sessions().start(s);
        if (board != null) {
            Chess.boards().show(board, s);
            Chess.boards().setTarget(null);
            Chess.boards().sit(board, s.playerSide());
            if (ChessScreen.mayInterrupt()) {
                Minecraft.getInstance().setScreen(null);
            }
        } else if (ChessScreen.mayInterrupt()) {
            ChessScreen.open(Section.PLAY);
        }
        if (!Online.isVisible(s)) {
            Toasts.show("swords", "Game against " + s.opponent(), "You play " + (s.playerSide() == 0 ? "White" : "Black") + ". Friendly · ratings stay unchanged.", Theme.GREEN);
        }
    }

    /** Both players want another game: the next one starts at once with changed colors. */
    void rematch(DirectSession old) {
        String id = DirectMessage.next(old.id());
        DirectSession next = start(id, old.opponent(), old.playerSide() ^ 1, old.control());
        Chess.boards().renameDirect(old.id(), id);
        Chess.sessions().replace(old, next);
    }

    // ------------------------------------------------------------ sending

    void send(String player, DirectMessage message) {
        queue.add(new Outgoing(player, message, 1));
    }

    public void tick() {
        long now = System.currentTimeMillis();
        sessions.values().removeIf(GameSession::isClosed);
        for (Open o : List.copyOf(open.values())) {
            if (now > o.expires) {
                open.remove(o.invitation.id());
                if (!o.invitation.incoming()) {
                    Toasts.show("message-circle", "No answer", o.invitation.player() + " did not answer your invitation. The other player needs this mod as well.", Theme.MUTED);
                }
            }
        }
        if (!isAvailable()) {
            if (sessions.isEmpty()) {
                queue.clear();
                waiting = null;
            }
            return;
        }
        if (waiting != null) {
            if (now - sentAt < ECHO_TIMEOUT) {
                return;
            }
            Outgoing lost = waiting;
            waiting = null;
            if (!isPresent(lost.player)) {
                return;
            }
            problem = "The server does not deliver private messages (/msg).";
            if (lost.attempt < MAX_ATTEMPTS) {
                queue.addFirst(new Outgoing(lost.player, lost.message, lost.attempt + 1));
            } else if (lost.message instanceof DirectMessage.Invite) {
                open.remove(lost.message.game());
                Toasts.show("triangle-alert", "The invitation was not delivered", "This Minecraft server does not allow private messages (/msg).", Theme.ORANGE);
            }
        }
        if (queue.isEmpty() || now - sentAt < SEND_INTERVAL) {
            return;
        }
        Outgoing next = queue.peek();
        if (!isPresent(next.player)) {
            // Moves wait until the opponent is back; everything else is outdated by then.
            if (!(next.message instanceof DirectMessage.Move) || sessions.get(next.message.game()) == null) {
                queue.poll();
            }
            return;
        }
        queue.poll();
        waiting = next;
        sentAt = now;
        Minecraft.getInstance().getConnection().sendCommand("msg " + next.player + " " + next.message.encode());
    }

    // ---------------------------------------------------------- receiving

    /** @return true when the line belongs to the mod and should not appear in the chat */
    private boolean handle(Component message, GameProfile sender, ChatType.Bound type) {
        if (!Chess.settings().directLink) {
            return false;
        }
        String line = message.getString();
        DirectMessage m = DirectMessage.parse(line);
        if (m == null) {
            return false;
        }
        String me = Chess.playerName();
        boolean echo = type != null && type.chatType().is(ChatType.MSG_COMMAND_OUTGOING) || sender != null && sender.name().equals(me);
        String from = sender != null ? sender.name() : peer(line.substring(0, line.indexOf(DirectMessage.MARK)), me);
        if (!echo && waiting != null && waiting.message.data().equals(m.data()) && waiting.message.game().equals(m.game()) && (sender == null || from == null)) {
            echo = !(type != null && type.chatType().is(ChatType.MSG_COMMAND_INCOMING));
        }
        if (echo) {
            if (waiting != null && waiting.message.game().equals(m.game())) {
                waiting = null;
                problem = null;
            }
            return true;
        }
        return from != null && receive(from, m);
    }

    /** The only other player whose name stands in front of the message, or null when that is not clear. */
    private String peer(String prefix, String me) {
        String found = null;
        Matcher w = WORD.matcher(prefix);
        while (w.find()) {
            String name = w.group();
            if (name.equals(me) || name.equals(found) || !isPresent(name)) {
                continue;
            }
            if (found != null) {
                return null;
            }
            found = name;
        }
        return found;
    }

    private boolean receive(String from, DirectMessage m) {
        DirectSession s = sessions.get(m.game());
        if (s != null) {
            if (s.opponent().equals(from)) {
                s.receive(m);
            }
            return true;
        }
        Open o = open.get(m.game());
        switch (m) {
            case DirectMessage.Invite i -> {
                long now = System.currentTimeMillis();
                if (!i.to().equalsIgnoreCase(Chess.playerName()) || o != null || now - lastInvite.getOrDefault(from, 0L) < 5000) {
                    return true;
                }
                lastInvite.put(from, now);
                open.values().removeIf(x -> x.invitation.incoming() && x.invitation.player().equals(from));
                Invitation inv = new Invitation(i.game(), from, 0, new TimeControl(i.base(), i.increment()), i.color(), true, true);
                open.put(i.game(), new Open(inv, i.place(), null, now + INVITE_TIMEOUT));
                InviteNotice.show(inv);
            }
            case DirectMessage.Accept a -> {
                if (o != null && !o.invitation.incoming() && o.invitation.player().equals(from)) {
                    open.remove(a.game());
                    DirectSession started = start(a.game(), from, o.invitation.color(), o.invitation.control());
                    show(started, Chess.boards().shared(o.board));
                }
            }
            case DirectMessage.Decline d -> {
                if (o != null && o.invitation.player().equals(from)) {
                    open.remove(d.game());
                    Toasts.show("message-circle", "Invitation closed", from + (o.invitation.incoming() ? " withdrew the invitation." : " declined your invitation."), Theme.MUTED);
                }
            }
            default -> {
            }
        }
        return true;
    }
}
