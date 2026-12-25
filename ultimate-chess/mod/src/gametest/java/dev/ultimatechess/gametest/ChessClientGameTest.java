package dev.ultimatechess.gametest;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.LocalSession;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.world.BoardKind;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.core.chess.TimeControl;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.phys.Vec3;

/** Starts the real game, uses the interface like a player and takes screenshots. */
@SuppressWarnings("UnstableApiUsage")
public final class ChessClientGameTest implements FabricClientGameTest {
    /** Comma separated scenes for quick checks during development; empty runs all. */
    private static final String SCENES = System.getenv().getOrDefault("UCHESS_SCENES", "");
    private static final String[] MOVES = {"e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6", "b5c6", "d7c6", "f3e5", "d8d4", "e5f3", "d4e4"};

    private ClientGameTestContext context;

    @Override
    public void runTest(ClientGameTestContext context) {
        this.context = context;
        context.getInput().resizeWindow(1280, 720);
        context.runOnClient(mc -> {
            mc.options.renderDistance().set(3);
            mc.options.simulationDistance().set(5);
            mc.options.menuBackgroundBlurriness().set(0);
        });
        scene("play", this::play);
        scene("boards", this::boards);
        context.setScreen(TitleScreen::new);
    }

    private void scene(String name, Runnable test) {
        if (SCENES.isEmpty() || List.of(SCENES.split(",")).contains(name)) {
            test.run();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private void shot(String name) {
        context.waitTicks(8);
        context.takeScreenshot(name);
    }

    private void playMoves(String... moves) {
        for (String m : moves) {
            context.runOnClient(mc -> {
                var s = Chess.sessions().current();
                check(s.play(s.position().parseUci(m)), "Move rejected: " + m);
            });
            context.waitTicks(5);
        }
    }

    private void play() {
        context.runOnClient(mc -> ChessScreen.open(Section.PLAY));
        shot("play-setup");
        context.runOnClient(mc -> Chess.sessions().start(new LocalSession("Alice", "Bob", TimeControl.of(5, 3), null)));
        playMoves(MOVES);
        context.waitTicks(30);
        shot("play-game");
        context.runOnClient(mc -> Chess.sessions().remove(Chess.sessions().current()));
    }

    /** Looks from one point to another. */
    private void view(TestSingleplayerContext world, double x, double y, double z, Vec3 at) {
        Vec3 d = at.subtract(x, y + 1.62, z);
        double yaw = Math.toDegrees(Math.atan2(-d.x, d.z));
        double pitch = Math.toDegrees(-Math.atan2(d.y, Math.hypot(d.x, d.z)));
        world.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a %.2f %.2f %.2f %.2f %.2f", x, y, z, yaw, pitch));
        context.waitTicks(6);
    }

    private void boards() {
        // Every tick renders a frame, so a small window loads the world much faster.
        context.getInput().resizeWindow(320, 240);
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getServer().runCommand("time set 6000");
            world.getServer().runCommand("gamemode creative @a");
            world.getClientWorld().waitForChunksRender();
            context.getInput().resizeWindow(1280, 720);
            double g = context.computeOnClient(mc -> mc.player.getY());
            context.runOnClient(mc -> {
                mc.options.hideGui = false;
                Chess.boards().place(BoardKind.WOODEN, new Vec3(0, g, 0), 180, 2);
                Chess.boards().place(BoardKind.ELECTRIC, new Vec3(6, g, 0), 180, 2);
                Chess.boards().place(BoardKind.CHESS_COM, new Vec3(-6, g, 0), 180, 2);
            });
            view(world, 0, g, 3.4, new Vec3(0, g + 1.2, 0));
            context.waitTicks(20);
            shot("wooden-idle");
            view(world, 6, g, 3.4, new Vec3(6, g + 1.2, 0));
            shot("electric-idle");
            view(world, -6, g, 3.4, new Vec3(-6, g + 1.2, 0));
            shot("chesscom-idle");
            context.runOnClient(mc -> {
                WorldBoard b = Chess.boards().own().get(0);
                LocalSession s = new LocalSession("Alice", "Bob", TimeControl.of(5, 3), null);
                Chess.boards().attach(b, s);
                Chess.sessions().start(s);
            });
            playMoves(MOVES);
            view(world, 1.6, g, 2.6, new Vec3(0, g + 0.9, 0));
            context.waitTicks(10);
            shot("wooden-game");
            context.runOnClient(mc -> Chess.boards().sit(Chess.boards().own().get(0), 0));
            context.waitTicks(20);
            shot("wooden-seated");
            context.runOnClient(mc -> Chess.boards().stand());
            context.waitTicks(20);
            view(world, 10, g + 4, 24, new Vec3(0, g + 1, 0));
            context.waitTicks(10);
            shot("boards-far");
        }
    }
}
