package dev.ultimatechess.gametest;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.ChampionSession;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.client.game.LocalSession;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.world.BoardKind;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.client.world.WorldProbe;
import dev.ultimatechess.core.chess.EndReason;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.Squares;
import dev.ultimatechess.core.chess.TimeControl;
import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Boards in the world, used only with the mouse: placing, panels, moves, sitting, an AI champion. */
@SuppressWarnings("UnstableApiUsage")
final class TableScene {
    private final ClientGameTestContext context;
    private final Consumer<String> shot;

    TableScene(ClientGameTestContext context, Consumer<String> shot) {
        this.context = context;
        this.shot = shot;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    void run() {
        TestWorldSave save;
        context.getInput().resizeWindow(320, 240);
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            save = world.getWorldSave();
            world.getServer().runCommand("time set 6000");
            world.getServer().runCommand("gamemode creative @a");
            world.getServer().runCommand("tp @a 0.5 ~ 0.5 180 30");
            world.getClientWorld().waitForChunksRender();
            context.getInput().resizeWindow(1280, 720);
            context.runOnClient(mc -> mc.options.hideGui = false);
            WorldBoard wood = place(0);
            moves(wood);
            seated(wood);
            promotion(wood);
            context.runOnClient(mc -> {
                Chess.boards().remove(wood);
                Chess.sessions().remove(Chess.sessions().current());
            });
            WorldBoard electric = place(1);
            champion(electric);
            context.runOnClient(mc -> Chess.sessions().remove(Chess.sessions().current()));
            context.waitTicks(5);
        }
        // The board is still there when the world is opened again.
        context.getInput().resizeWindow(320, 240);
        try (TestSingleplayerContext world = save.open()) {
            context.waitTicks(3);
            context.runOnClient(mc -> check(Chess.boards().own().size() == 1 && Chess.boards().own().get(0).kind() == BoardKind.ELECTRIC, "Boards after opening the world: " + Chess.boards().own().size()));
        }
        context.getInput().resizeWindow(1280, 720);
    }

    private void aim(Function<Minecraft, Vec3> target) {
        context.runOnClient(mc -> WorldProbe.aim(target.apply(mc)));
        context.waitTicks(2);
    }

    private void press(Function<Minecraft, Vec3> target) {
        aim(target);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        context.waitTicks(3);
    }

    /** Presses "Place" in the menu, looks at the ground and clicks. */
    private WorldBoard place(int kind) {
        context.runOnClient(mc -> ChessScreen.open(Section.PLAY));
        context.waitTicks(5);
        context.getInput().setCursorPos(1052, 265 + 120 * kind);
        context.waitTicks(3);
        if (kind == 0) {
            shot.accept("table-menu");
        }
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        context.waitTicks(3);
        context.runOnClient(mc -> check(mc.screen == null && Chess.boards().placement().isActive(), "Placing did not start"));
        Vec3 spot = context.computeOnClient(mc -> mc.player.position().add(0, 0, -3));
        aim(mc -> spot);
        shot.accept("placing-" + BoardKind.values()[kind].id);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        context.waitTicks(20);
        return context.computeOnClient(mc -> {
            check(Chess.boards().own().size() == 1, "Boards: " + Chess.boards().own().size());
            WorldBoard b = Chess.boards().own().get(0);
            check(b.pos().distanceTo(spot) < 0.6 && b.kind() == BoardKind.values()[kind], "The board stands at " + b.pos() + " instead of " + spot);
            return b;
        });
    }

    /** The upper part of the piece on a square, which is visible above other pieces. */
    private static Vec3 piece(WorldBoard b, String square) {
        return b.squareCenter(Squares.parse(square)).add(0, 0.78 * b.unit(), 0);
    }

    private void move(WorldBoard b, String from, String to) {
        int before = context.computeOnClient(mc -> b.source().game().size());
        press(mc -> piece(b, from));
        press(mc -> b.squareCenter(Squares.parse(to)));
        context.runOnClient(mc -> {
            check(b.source().game().size() == before + 1, "The move " + from + to + " was not made");
            check(b.source().position().at(Squares.parse(to)) != 0, "No piece on " + to);
        });
    }

    private void moves(WorldBoard b) {
        // Clock: from 10+0 to the next preset and back.
        press(mc -> WorldProbe.panel(b, 380 - 33, 14 + 38 + 17));
        press(mc -> WorldProbe.panel(b, 33, 14 + 38 + 17));
        aim(mc -> WorldProbe.panel(b, 190, 14 + 80 + 17));
        shot.accept("table-panel");
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        context.waitTicks(4);
        context.runOnClient(mc -> check(b.source() instanceof LocalSession s && s.control().equals(TimeControl.of(10, 0)), "No local game with 10 minutes on the board"));
        press(mc -> piece(b, "a2"));
        aim(mc -> b.squareCenter(Squares.parse("a4")));
        shot.accept("table-selected");
        press(mc -> b.squareCenter(Squares.parse("a4")));
        // Black's pawn is reached over White's king.
        move(b, "e7", "e5");
        // Not a legal move: nothing happens.
        press(mc -> piece(b, "a1"));
        press(mc -> b.squareCenter(Squares.parse("a6")));
        context.runOnClient(mc -> check(b.source().game().size() == 2, "An illegal move was made"));
    }

    private void seated(WorldBoard b) {
        press(mc -> b.seat(Position.WHITE).add(0, 0.5, 0));
        context.waitTicks(20);
        context.runOnClient(mc -> check(Chess.boards().seat().isSeated() && Chess.boards().seat().side() == Position.WHITE, "Not seated as White"));
        shot.accept("table-seated");
        move(b, "f2", "f3");
        move(b, "a7", "a6");
        move(b, "g2", "g4");
        shot.accept("table-seated-move");
        move(b, "d8", "h4");
        context.waitTicks(20);
        context.runOnClient(mc -> {
            GameSession s = (GameSession) b.source();
            check(s.isOver() && s.game().result() == GameResult.BLACK_WINS && s.game().reason() == EndReason.CHECKMATE, "Not mate: " + s.status());
        });
        shot.accept("table-seated-mate");
        context.getInput().holdKeyFor(o -> o.keyShift, 3);
        context.waitTicks(20);
        context.runOnClient(mc -> check(!Chess.boards().seat().isSeated(), "Still seated"));
        aim(mc -> b.toWorld(0, b.surface() + 0.5, 0));
        shot.accept("table-result");
        // Rematch from the panel.
        press(mc -> WorldProbe.panel(b, 16 + 55, 190 - 14 - 17));
        context.runOnClient(mc -> check(b.source() instanceof LocalSession s && !s.isOver() && s.game().size() == 0, "No rematch"));
    }

    private void promotion(WorldBoard b) {
        context.runOnClient(mc -> {
            LocalSession s = new LocalSession("Alice", "Bob", TimeControl.UNLIMITED, "8/P5k1/8/8/8/8/6K1/8 w - - 0 1");
            Chess.boards().show(b, s);
            Chess.sessions().start(s);
        });
        context.waitTicks(20);
        press(mc -> piece(b, "a7"));
        press(mc -> b.squareCenter(Squares.parse("a8")));
        context.waitFor(mc -> mc.screen != null, 20);
        shot.accept("table-promotion");
        context.getInput().setCursorPos(692, 373);
        context.waitTicks(2);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        context.waitTicks(5);
        context.runOnClient(mc -> check(mc.screen == null && Position.typeOf(b.source().position().at(Squares.parse("a8"))) == Position.ROOK, "Not promoted to a rook"));
    }

    private void champion(WorldBoard b) {
        // The next champion, then the challenge.
        String first = context.computeOnClient(mc -> Chess.settings().champion);
        press(mc -> WorldProbe.panel(b, 380 - 33, 14 + 36 + 31));
        context.runOnClient(mc -> check(!Chess.settings().champion.equals(first), "The arrow did not choose another champion"));
        aim(mc -> WorldProbe.panel(b, 190, 14 + 146 + 18));
        shot.accept("electric-panel");
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        context.waitTicks(25);
        int side = context.computeOnClient(mc -> {
            check(b.source() instanceof ChampionSession, "No game against a champion");
            check(Chess.boards().seat().isSeated(), "Not seated");
            return ((GameSession) b.source()).playerSide();
        });
        for (int i = 0; i < 3; i++) {
            context.waitFor(mc -> b.source().position().sideToMove() == side, 400);
            context.waitTicks(8);
            int m = context.computeOnClient(mc -> best(b.source().position()));
            move(b, Squares.name(Move.from(m)), Squares.name(Move.to(m)));
        }
        context.waitFor(mc -> b.source().position().sideToMove() == side, 400);
        context.waitTicks(12);
        shot.accept("electric-seated");
        context.runOnClient(mc -> Chess.boards().stand());
        context.waitTicks(20);
        aim(mc -> b.toWorld(0, b.surface() + 0.6, 0));
        shot.accept("electric-game");
    }

    /** A move that brings a pawn or a piece forward without giving anything away on purpose. */
    private static int best(Position p) {
        int best = 0;
        double value = -1e9;
        for (int m : p.legalMoves()) {
            int from = Move.from(m);
            int to = Move.to(m);
            int up = (Squares.rank(to) - Squares.rank(from)) * (p.sideToMove() == Position.WHITE ? 1 : -1);
            double v = up - Math.abs(Squares.file(to) - 3.5) + (p.at(to) != 0 ? 5 : 0) - (Position.typeOf(p.at(from)) == Position.QUEEN ? 4 : 0) - (Move.promotion(m) != 0 ? 20 : 0);
            if (v > value) {
                value = v;
                best = m;
            }
        }
        return best;
    }
}
