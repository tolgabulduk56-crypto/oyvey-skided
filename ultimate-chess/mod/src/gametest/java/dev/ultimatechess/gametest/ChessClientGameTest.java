package dev.ultimatechess.gametest;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.LocalSession;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.core.chess.TimeControl;
import java.util.Arrays;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/** Starts the real game, uses the interface like a player and takes screenshots. */
@SuppressWarnings("UnstableApiUsage")
public final class ChessClientGameTest implements FabricClientGameTest {
    /** Comma separated scenes for quick checks during development; empty runs all. */
    private static final String SCENES = System.getenv().getOrDefault("UCHESS_SCENES", "");

    private ClientGameTestContext context;

    @Override
    public void runTest(ClientGameTestContext context) {
        this.context = context;
        context.getInput().resizeWindow(1280, 720);
        List<String> wanted = Arrays.asList(SCENES.split(","));
        scene(wanted, "play", this::play);
    }

    private void scene(List<String> wanted, String name, Runnable test) {
        if (SCENES.isEmpty() || wanted.contains(name)) {
            test.run();
        }
    }

    private void shot(String name) {
        context.waitTicks(8);
        context.takeScreenshot(name);
    }

    private void play() {
        context.runOnClient(mc -> ChessScreen.open(Section.PLAY));
        shot("play-setup");
        context.runOnClient(mc -> Chess.sessions().start(new LocalSession("Alice", "Bob", TimeControl.of(5, 3), null)));
        String[] moves = {"e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6", "b5c6", "d7c6", "f3e5", "d8d4", "e5f3", "d4e4"};
        for (String m : moves) {
            context.runOnClient(mc -> {
                var s = Chess.sessions().current();
                if (!s.play(s.position().parseUci(m))) {
                    throw new AssertionError("Move rejected: " + m);
                }
            });
            context.waitTicks(6);
        }
        context.waitTicks(40);
        shot("play-game");
    }
}
