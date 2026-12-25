package dev.ultimatechess.gametest;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.DemoSource;
import dev.ultimatechess.client.game.LocalSession;
import dev.ultimatechess.client.online.DirectSession;
import dev.ultimatechess.client.online.Invitation;
import dev.ultimatechess.client.online.OnlineSession;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.world.BoardKind;
import dev.ultimatechess.client.world.TableScreen;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.client.world.WorldProbe;
import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.direct.DirectMessage;
import dev.ultimatechess.core.library.GameFilter;
import dev.ultimatechess.core.library.GameRecord;
import dev.ultimatechess.core.protocol.BoardInfo;
import dev.ultimatechess.core.protocol.ClientMessage;
import dev.ultimatechess.core.protocol.ServerMessage;
import dev.ultimatechess.core.protocol.WorldRoom;
import dev.ultimatechess.server.ChessServer;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.util.HttpUtil;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Two players in one Minecraft world: Direct Link without a chess server, then boards shared through one. */
@SuppressWarnings("UnstableApiUsage")
final class MultiplayerScene {
    private static final String ID = "b0b00000-0000-4000-8000-000000000001";

    private final ClientGameTestContext context;
    private final Consumer<String> shot;
    private TestServerContext minecraft;
    private Neighbor bob;
    private String me;
    private WorldBoard board;

    MultiplayerScene(ClientGameTestContext context, Consumer<String> shot) {
        this.context = context;
        this.shot = shot;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    void run() {
        context.getInput().resizeWindow(320, 240);
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            minecraft = world.getServer();
            minecraft.runCommand("time set 6000");
            minecraft.runCommand("gamemode creative @a");
            minecraft.runCommand("tp @a 0.5 ~ 0.5 180 30");
            world.getClientWorld().waitForChunksRender();
            context.getInput().resizeWindow(1280, 720);
            context.runOnClient(mc -> mc.options.hideGui = false);
            me = context.computeOnClient(mc -> Chess.playerName());
            context.runOnClient(mc -> check(!Chess.direct().isAvailable(), "No other players in a closed world"));
            context.runOnClient(mc -> check(mc.getSingleplayerServer().publishServer(GameType.CREATIVE, true, HttpUtil.getAvailablePort()), "The world was not opened to others"));
            join(new Vec3(3.5, floor(), -2.5), 90);
            context.runOnClient(mc -> board = Chess.boards().place(BoardKind.WOODEN, new Vec3(0.5, mc.player.getY(), -2.5), 180, 1.6f));
            context.waitTicks(20);
            directHosted();
            directVisited();
            rooms();
            host();
        }
    }

    private double floor() {
        return context.computeOnClient(mc -> mc.player.getY());
    }

    private void join(Vec3 at, float yaw) {
        bob = minecraft.computeOnServer(s -> new Neighbor(s, "Bob", at, yaw));
        context.waitFor(mc -> Chess.direct().isPresent("Bob"), 100);
    }

    // -------------------------------------------------------------- tools

    private void aim(Function<Minecraft, Vec3> target) {
        context.runOnClient(mc -> WorldProbe.aim(target.apply(mc)));
        context.waitTicks(2);
    }

    private void press(Function<Minecraft, Vec3> target) {
        aim(target);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        context.waitTicks(3);
    }

    private void clickAt(double x, double y) {
        context.getInput().setCursorPos(x, y);
        context.waitTicks(2);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        context.waitTicks(3);
    }

    /** Types a command into the chat like a player. */
    private void command(String text) {
        context.getInput().pressKey(o -> o.keyCommand);
        context.waitTicks(2);
        context.getInput().typeChars(text);
        context.waitTicks(2);
        context.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
        context.waitTicks(3);
    }

    private void whisper(DirectMessage m) {
        minecraft.runOnServer(s -> bob.whisper(me, m.encode()));
    }

    /** Waits for a message to Bob; the mod keeps a pause between two messages. */
    private <T extends DirectMessage> T bobHears(Class<T> type) {
        for (int i = 0; i < 160; i++) {
            T m = minecraft.computeOnServer(s -> bob.poll(type));
            if (m != null) {
                return m;
            }
            context.waitTick();
        }
        throw new AssertionError("Bob did not receive " + type.getSimpleName());
    }

    private List<String> chat() {
        return context.computeOnClient(mc -> {
            try {
                Field f = ChatComponent.class.getDeclaredField("allMessages");
                f.setAccessible(true);
                return ((List<?>) f.get(mc.gui.getChat())).stream().map(m -> ((GuiMessage) m).content().getString()).toList();
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
    }

    private DirectSession direct() {
        context.waitFor(mc -> Chess.sessions().current() instanceof DirectSession s && !s.isOver(), 100);
        return context.computeOnClient(mc -> (DirectSession) Chess.sessions().current());
    }

    /** Plays moves on both sides; Bob's come as whispers. */
    private void play(DirectSession s, String... moves) {
        int first = context.computeOnClient(mc -> s.game().size());
        int mine = context.computeOnClient(mc -> s.playerSide());
        for (int i = 0; i < moves.length; i++) {
            int ply = first + i;
            String uci = moves[i];
            if (ply % 2 == mine) {
                context.runOnClient(mc -> check(s.play(s.position().parseUci(uci)), "Move rejected: " + uci));
                DirectMessage.Move m = bobHears(DirectMessage.Move.class);
                check(m.game().equals(s.id()) && m.ply() == ply && m.uci().equals(uci), "Bob heard " + m + " instead of " + uci);
            } else {
                whisper(new DirectMessage.Move(s.id(), ply, uci, s.control().isUnlimited() ? -1 : 290_000 - ply * 1000L, null));
                context.waitFor(mc -> s.game().size() == ply + 1, 100);
            }
        }
    }

    // -------------------------------------------------------- Direct Link

    /** The player sits down, invites Bob from the board and plays without any chess server. */
    private void directHosted() {
        press(mc -> board.seat(0).add(0, 0.5, 0));
        context.waitFor(mc -> mc.screen instanceof TableScreen, 40);
        context.waitTicks(10);
        shot.accept("multiplayer-table");
        clickAt(844, 645);
        context.waitFor(mc -> ChessScreen.isShowing(Section.ONLINE), 40);
        clickAt(872, 217);
        shot.accept("multiplayer-invite");
        clickAt(1066, 221);
        clickAt(1044, 267);
        DirectMessage.Invite i = bobHears(DirectMessage.Invite.class);
        check(i.to().equals("Bob") && i.color() == 1 && i.place() != null && i.place().kind().equals(BoardKind.WOODEN.id), "Invitation: " + i);
        shot.accept("multiplayer-invited");
        whisper(new DirectMessage.Accept(i.game()));
        DirectSession s = direct();
        context.waitTicks(10);
        context.runOnClient(mc -> {
            check(s.playerSide() == 0 && s.opponent().equals("Bob") && !s.isRanked(), "White in a friendly game against Bob");
            check(board.source() == s && Chess.boards().seat().board() == board && mc.screen == null, "The game is on the board");
        });
        play(s, "e2e4", "e7e5", "g1f3", "b8c6");
        // An illegal move and one that comes twice change nothing; the client asks for a repetition.
        whisper(new DirectMessage.Move(s.id(), 5, "a7a1", 100_000, null));
        DirectMessage.Sync sync = bobHears(DirectMessage.Sync.class);
        check(sync.size() == 4, "Asked for " + sync);
        whisper(new DirectMessage.Move(s.id(), 3, "b8c6", 100_000, null));
        context.waitTicks(10);
        context.runOnClient(mc -> check(s.game().size() == 4, "Moves: " + s.game().size()));
        shot.accept("direct-seated");
        whisper(new DirectMessage.Draw(s.id()));
        context.waitFor(mc -> s.hasDrawOffer(), 100);
        context.runOnClient(mc -> s.declineDraw());
        bobHears(DirectMessage.NoDraw.class);
        whisper(new DirectMessage.Resign(s.id()));
        context.waitFor(mc -> s.isOver() && s.recordId() != null, 100);
        context.runOnClient(mc -> {
            GameRecord r = Chess.library().get(s.recordId());
            check(r.source() == GameRecord.Source.DIRECT && r.result() == GameResult.WHITE_WINS && r.reason() == EndReason.RESIGNATION, "Stored: " + r);
        });
        whisper(new DirectMessage.Rematch(s.id()));
        context.waitFor(mc -> s.hasRematchOffer(), 100);
        context.runOnClient(mc -> s.rematch());
        bobHears(DirectMessage.Rematch.class);
        DirectSession next = direct();
        context.runOnClient(mc -> {
            check(next.id().equals(DirectMessage.next(s.id())) && next.playerSide() == 1 && board.source() == next, "A new game with changed colors on the same board");
            check(Chess.boards().seat().side() == 1, "The player changes seats");
        });
        play(next, "d2d4", "d7d5");
        context.runOnClient(mc -> next.resign());
        bobHears(DirectMessage.Resign.class);
        context.waitFor(mc -> next.isOver() && next.recordId() != null, 100);
        check(chat().stream().noneMatch(l -> l.contains(DirectMessage.MARK)), "Messages of the mod are visible in the chat: " + chat());
        context.runOnClient(mc -> {
            Chess.boards().stand();
            Chess.sessions().remove(next);
        });
        context.waitTicks(20);
    }

    /** Bob invites the player to his own board; it is accepted with the command from the chat. */
    private void directVisited() {
        whisper(new DirectMessage.Invite("x7k2", me, 300, 0, 0, new DirectMessage.Place(BoardKind.ELECTRIC.id, 4.5, floor(), -2.5, 180, 1.6f)));
        context.waitFor(mc -> !Invitation.all().isEmpty(), 100);
        aim(mc -> new Vec3(2.5, mc.player.getY() + 1, -2.5));
        shot.accept("direct-invitation");
        check(chat().stream().anyMatch(l -> l.contains("Bob invites you") && l.contains("[Accept]")), "No notice in the chat: " + chat());
        command("chess accept Bob");
        bobHears(DirectMessage.Accept.class);
        DirectSession s = direct();
        WorldBoard his = context.computeOnClient(mc -> {
            check(s.playerSide() == 0 && s.control().equals(TimeControl.of(5, 0)), "White with 5 minutes");
            check(Chess.boards().present().size() == 1, "Bob's board is not visible");
            WorldBoard b = Chess.boards().present().get(0);
            check(b.source() == s && "Bob".equals(b.owner()) && b.kind() == BoardKind.ELECTRIC && Chess.boards().seat().board() == b, "The game is not on Bob's board");
            return b;
        });
        play(s, "e2e4", "c7c5", "g1f3", "d7d6");
        shot.accept("direct-visited");
        minecraft.runOnServer(x -> bob.leave(x));
        context.waitFor(mc -> s.notice() != null && s.notice().startsWith("Bob has left the server"), 100);
        shot.accept("direct-left");
        context.runOnClient(mc -> check(s.play(s.position().parseUci("d2d4")), "Playing on while Bob is away"));
        context.runOnClient(mc -> check(Files.exists(Chess.directory().resolve("coach.json")), "The coach remembers the first game"));
        join(new Vec3(4.5, floor(), -4.5), 0);
        DirectMessage.Move late = bobHears(DirectMessage.Move.class);
        check(late.uci().equals("d2d4") && late.ply() == 4, "Bob hears the move after he returned: " + late);
        play(s, "c5d4");
        whisper(new DirectMessage.Flag(s.id()));
        context.waitFor(mc -> s.isOver(), 100);
        context.runOnClient(mc -> {
            check(s.game().reason() == EndReason.TIMEOUT && s.game().result() == GameResult.WHITE_WINS, "Bob lost on time: " + s.status());
            Chess.boards().stand();
            Chess.sessions().remove(s);
        });
        context.waitTicks(20);
        context.runOnClient(mc -> check(Chess.boards().present().isEmpty() && Chess.boards().shared(his.id()) == null, "Bob's board is gone after the game"));
        // Declining works as well.
        whisper(new DirectMessage.Invite("x7k3", me, 0, 0, 1, null));
        context.waitFor(mc -> Invitation.all().size() == 1, 200);
        command("chess decline");
        bobHears(DirectMessage.Decline.class);
        context.runOnClient(mc -> check(Invitation.all().isEmpty(), "Still invited"));
    }

    // -------------------------------------------------------------- rooms

    private <T extends ServerMessage> T receives(Rival r, Class<T> type, Predicate<T> filter) {
        for (int i = 0; i < 200; i++) {
            T m = r.poll(type, filter);
            if (m != null) {
                return m;
            }
            context.waitTick();
        }
        throw new AssertionError(r.name + " did not receive " + type.getSimpleName());
    }

    /** Both are connected to a chess server: boards, seats and games are shared by everyone in the world. */
    private void rooms() {
        ChessServer server = OnlineScene.start(Path.of("chess-server-test-" + System.nanoTime()), me);
        try (server; Rival rival = new Rival(server.port(), "Bob", false)) {
            command("chess connect localhost:" + server.port());
            context.waitFor(mc -> Chess.online().isOnline() && Chess.online().rooms().isShared() && board.shared() != null, 200);
            String key = minecraft.computeOnServer(s -> WorldRoom.key(BiomeManager.obfuscateSeed(s.overworld().getSeed()), "minecraft:overworld"));
            rival.send(new ClientMessage.JoinRoom(key));
            ServerMessage.Room room = receives(rival, ServerMessage.Room.class, r -> r.key().equals(key));
            check(room.boards().size() == 1 && room.boards().get(0).id().equals(board.id()) && room.boards().get(0).owner().equals(me), "Bob sees the player's board: " + room.boards());
            table(rival);
            shared(rival);
            command("chess disconnect");
            context.waitFor(mc -> !Chess.online().isOnline(), 100);
            context.runOnClient(mc -> check(Chess.boards().present().isEmpty() && Chess.boards().own().size() == 1 && board.shared() == null, "Only the own board is left"));
        }
    }

    /** Sitting down together, agreeing on a time control and playing. */
    private void table(Rival rival) {
        minecraft.runCommand("tp Bob 0.5 ~ -4.6 0 20");
        press(mc -> board.seat(0).add(0, 0.5, 0));
        context.waitFor(mc -> mc.screen instanceof TableScreen, 40);
        receives(rival, ServerMessage.Board.class, m -> me.equals(m.board().seats()[0]));
        rival.send(new ClientMessage.Sit(board.id(), 1));
        context.waitFor(mc -> "Bob".equals(board.shared().seats()[1]), 100);
        // 5+0, then "Propose".
        clickAt(338 + 4 * 101.5 + 45, 442 + 102 + 15);
        shot.accept("rooms-table");
        clickAt(640, 645);
        BoardInfo offer = receives(rival, ServerMessage.Board.class, m -> m.board().offer() != null).board();
        check(offer.offeredBy() == 0 && offer.proposal() != null, "Offer: " + offer.offer());
        shot.accept("rooms-proposed");
        // Bob would rather play 3+2, which the player accepts.
        rival.send(new ClientMessage.Ready(board.id(), 180, 2));
        context.waitFor(mc -> board.shared().offeredBy() == 1, 100);
        shot.accept("rooms-counter");
        clickAt(480, 645);
        ServerMessage.Game g = receives(rival, ServerMessage.Game.class, m -> true);
        context.waitFor(mc -> board.source() instanceof OnlineSession && mc.screen == null, 100);
        OnlineSession s = context.computeOnClient(mc -> (OnlineSession) board.source());
        context.runOnClient(mc -> check(s.playerSide() == 0 && !s.isRanked() && s.control().equals(TimeControl.of(3, 2)), "A friendly 3+2 game as White"));
        String[] moves = {"e2e4", "e7e5", "f1c4", "b8c6", "d1h5", "g8f6"};
        for (int i = 0; i < moves.length; i++) {
            int ply = i;
            if (i % 2 == 0) {
                context.waitFor(mc -> s.game().size() == ply && s.controls(0), 100);
                context.runOnClient(mc -> check(s.play(s.position().parseUci(moves[ply])), "Move rejected: " + moves[ply]));
                receives(rival, ServerMessage.Moved.class, m -> m.ply() == ply + 1);
            } else {
                rival.send(new ClientMessage.Move(g.game().id(), i, moves[i]));
            }
        }
        context.waitFor(mc -> s.game().size() == moves.length, 100);
        context.waitTicks(15);
        shot.accept("rooms-seated");
        context.getInput().holdKeyFor(o -> o.keyShift, 3);
        minecraft.runCommand("tp " + me + " 3 ~ 0.6 135 25");
        context.waitTicks(10);
        aim(mc -> board.toWorld(0, board.surface() + 0.2, 0));
        shot.accept("rooms-game");
        context.runOnClient(mc -> check(s.play(s.position().parseUci("h5f7")), "Mate rejected"));
        context.waitFor(mc -> s.isOver() && s.recordId() != null, 100);
        context.waitTicks(10);
        shot.accept("rooms-mate");
        context.runOnClient(mc -> {
            check(s.game().reason() == EndReason.CHECKMATE && s.game().result() == GameResult.WHITE_WINS, "Mate: " + s.status());
            check(Chess.library().find(GameFilter.ALL).stream().anyMatch(r -> r.source() == GameRecord.Source.ONLINE_FRIENDLY), "The game is in the library");
            Chess.sessions().remove(s);
        });
        rival.send(new ClientMessage.Sit(board.id(), -1));
        context.waitTicks(5);
    }

    /** A board of Bob appears, with a game he shows on it, and the player's local games are visible to him. */
    private void shared(Rival rival) {
        double y = floor();
        rival.send(new ClientMessage.PutBoard(new BoardInfo(ID, null, BoardKind.ELECTRIC.id, 4.5, y, -2.5, 180, 1.6f, "", null, null, null, -1, null)));
        context.waitFor(mc -> Chess.boards().present().size() == 1, 100);
        WorldBoard his = context.computeOnClient(mc -> Chess.boards().present().get(0));
        rival.send(new ClientMessage.ShowDemo(ID, new BoardInfo.Demo("Bob", "Tal (Expert)", null, "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3", "Black to move")));
        context.waitFor(mc -> his.source() instanceof DemoSource d && d.game().size() == 9, 100);
        context.runOnClient(mc -> {
            LocalSession s = new LocalSession(me, "Guest", TimeControl.UNLIMITED, null);
            Chess.boards().show(board, s);
            Chess.sessions().start(s);
            check(s.play(s.position().parseUci("d2d4")), "Move rejected");
        });
        BoardInfo demo = receives(rival, ServerMessage.Board.class, m -> m.board().demo() != null && m.board().demo().moves().equals("d2d4")).board();
        check(demo.owner().equals(me) && Arrays.asList(demo.demo().white(), demo.demo().black()).contains("Guest"), "Demo: " + demo.demo());
        minecraft.runCommand("tp " + me + " 2.5 ~ 1.6 180 20");
        context.waitTicks(15);
        shot.accept("rooms-shared");
        // Bob leaves the Minecraft server: his board disappears although he stays on the chess server.
        minecraft.runOnServer(s -> bob.leave(s));
        context.waitFor(mc -> Chess.boards().present().isEmpty(), 100);
        join(new Vec3(4.5, y, -4.5), 0);
        context.waitFor(mc -> Chess.boards().present().size() == 1, 100);
        rival.send(new ClientMessage.RemoveBoard(ID));
        context.waitFor(mc -> Chess.boards().present().isEmpty(), 100);
    }

    /** Runs the chess server inside the game and connects to it, all from the menu. */
    private void host() {
        context.runOnClient(mc -> {
            Chess.settings().guest = true;
            Chess.settings().hostPort = HttpUtil.getAvailablePort();
            ChessScreen.open(Section.ONLINE);
        });
        context.waitTicks(5);
        clickAt(602, 503);
        context.waitFor(mc -> Chess.online().isOnline() && Chess.online().host().isRunning(), 200);
        context.waitTicks(20);
        context.runOnClient(mc -> check(Chess.online().isGuest() && Chess.online().name().equals("~" + me) && Chess.online().host().connections() == 1, "Connected as " + Chess.online().name()));
        shot.accept("host-running");
        context.runOnClient(mc -> {
            Chess.online().host().stop();
            check(!Chess.online().isOnline() && Chess.online().retryIn() < 0, "The client gives up the connection to its own server");
            Chess.settings().guest = false;
            mc.setScreen(null);
        });
        context.waitTicks(10);
    }
}
