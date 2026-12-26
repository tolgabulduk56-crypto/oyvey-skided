package dev.ultimatechess.gametest;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.chesscom.ChessComSource;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.world.BoardKind;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.client.world.WorldProbe;
import dev.ultimatechess.core.library.GameFilter;
import dev.ultimatechess.core.library.GameRecord;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** The Chess.com page and board against a stand-in for the public API. */
@SuppressWarnings("UnstableApiUsage")
final class ChessComScene {
    private final ClientGameTestContext context;
    private final Consumer<String> shot;
    private final List<GameRecord> games;

    ChessComScene(ClientGameTestContext context, Consumer<String> shot, List<GameRecord> games) {
        this.context = context;
        this.shot = shot;
        this.games = games;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private void click(double x, double y) {
        context.getInput().setCursorPos(x, y);
        context.waitTicks(2);
        context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
        context.waitTicks(3);
    }

    private int stored() {
        return context.computeOnClient(mc -> Chess.library().find(GameFilter.ALL).size());
    }

    void run() {
        try (FakeChessCom api = new FakeChessCom(games)) {
            context.runOnClient(mc -> {
                api.install();
                ChessScreen.open(Section.CHESS_COM);
            });
            page(api);
            board(api);
            context.runOnClient(mc -> Chess.account().close());
        }
    }

    private void page(FakeChessCom api) {
        shot.accept("chesscom-connect");
        click(650, 268);
        context.getInput().typeChars("nobody_here");
        context.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
        context.waitFor(mc -> Chess.account().problem() != null, 200);
        shot.accept("chesscom-unknown");
        // Fabric's test input sends every key without modifiers, so Ctrl+A is made here.
        context.runOnClient(mc -> check(mc.screen.keyPressed(new KeyEvent(GLFW.GLFW_KEY_A, 0, GLFW.GLFW_MOD_CONTROL)), "Ctrl+A was not used"));
        context.getInput().typeChars("Minecraft_Magnate");
        context.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
        try {
            context.waitFor(mc -> Chess.account().player() != null && !Chess.account().isLoading() && !Chess.account().games().isEmpty(), 200);
        } catch (AssertionError e) {
            shot.accept("chesscom-failed");
            throw new AssertionError(context.computeOnClient(mc -> "Not loaded: user " + Chess.account().user() + ", player " + Chess.account().player() + ", problem " + Chess.account().problem()
                    + ", loading " + Chess.account().isLoading() + ", months " + Chess.account().months() + ", games " + Chess.account().games().size()), e);
        }
        context.runOnClient(mc -> {
            check(Chess.account().games().size() == games.size() - 6, "Games of the newest month: " + Chess.account().games().size());
            check(Chess.account().stats().size() == 5, "Ratings: " + Chess.account().stats());
            check(Chess.settings().chessComUser.equals(FakeChessCom.USER), "The name is not remembered: " + Chess.settings().chessComUser);
        });
        click(400, 240);
        context.waitTicks(60);
        shot.accept("chesscom-games");
        int before = stored();
        // "Add this month", then the same for all months.
        click(228 + 268 + 90, 681);
        check(stored() == before + games.size() - 6, "Stored after the first import: " + stored() + ", before " + before);
        click(228 + 268 + 290, 681);
        context.waitFor(mc -> !Chess.account().isImporting(), 200);
        check(stored() == before + games.size() - 1, "Stored after the second import: " + stored());
        shot.accept("chesscom-imported");
        // Automatic storing takes over a game that has just been finished.
        click(228 + 234, 681);
        api.publishNext();
        context.runOnClient(mc -> {
            check(Chess.settings().chessComSync, "The switch did not turn on");
            Chess.settings().autoReview = false;
            Chess.account().refresh();
        });
        context.waitFor(mc -> !Chess.account().isLoading(), 200);
        check(stored() == before + games.size(), "The new game was not stored: " + stored());
        shot.accept("chesscom-new-game");
        click(390, 185);
        click(400, 240);
        shot.accept("chesscom-daily");
        context.setScreen(TitleScreen::new);
    }

    private void board(FakeChessCom api) {
        context.getInput().resizeWindow(320, 240);
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getServer().runCommand("time set 6000");
            world.getServer().runCommand("gamemode creative @a");
            world.getServer().runCommand("tp @a 0.5 ~ 0.5 180 25");
            world.getClientWorld().waitForChunksRender();
            context.getInput().resizeWindow(1280, 720);
            WorldBoard b = context.computeOnClient(mc -> {
                mc.options.hideGui = false;
                Vec3 p = mc.player.position();
                return Chess.boards().place(BoardKind.CHESS_COM, new Vec3(p.x, p.y, p.z - 3.4), 180, 2);
            });
            context.waitFor(mc -> b.source() instanceof ChessComSource, 100);
            context.runOnClient(mc -> WorldProbe.aim(b.toWorld(0, b.surface() + 0.5, 0)));
            context.waitTicks(25);
            context.runOnClient(mc -> check(((ChessComSource) b.source()).isDaily() && b.source().position().fullmoveNumber() == 3, "The Daily game is not shown: " + b.position().toFen()));
            shot.accept("chesscom-board-daily");
            // The opponent moves on Chess.com and the piece moves here.
            api.daily("e2e4", "c7c5", "g1f3", "d7d6", "d2d4");
            context.runOnClient(mc -> Chess.account().refresh());
            context.waitFor(mc -> b.source().game().size() == 5, 100);
            context.waitTicks(4);
            context.takeScreenshot("chesscom-board-moving");
            context.waitTicks(30);
            shot.accept("chesscom-board-moved");
            // Finished games, chosen on the panel.
            context.runOnClient(mc -> WorldProbe.aim(WorldProbe.panel(b, 100, 14 + 68 + 154 + 15)));
            context.waitTicks(2);
            context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
            context.waitTicks(130);
            context.runOnClient(mc -> check(!((ChessComSource) b.source()).isDaily() && b.source().shownPly() > 1, "No replay: " + b.source().shownPly()));
            shot.accept("chesscom-board-replay");
        }
    }
}
