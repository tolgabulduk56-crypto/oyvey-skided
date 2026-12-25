package dev.ultimatechess.gametest;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.LocalSession;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Navigation;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.ui.pages.SettingsPage;
import dev.ultimatechess.client.world.BoardKind;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.core.analysis.GameAnalyzer;
import dev.ultimatechess.core.chess.Pgn;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.library.GameFilter;
import dev.ultimatechess.core.library.GameLibrary;
import dev.ultimatechess.core.library.GameRecord;
import dev.ultimatechess.core.opening.OpeningBook;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
        scene("pages", this::pages);
        scene("settings", this::settings);
        scene("online", () -> new OnlineScene(context, this::shot).run());
        scene("chesscom", () -> new ChessComScene(context, this::shot, sample()).run());
        scene("table", () -> new TableScene(context, this::shot).run());
        scene("multiplayer", () -> new MultiplayerScene(context, this::shot).run());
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

    private static String resource(String path) {
        try (InputStream in = ChessClientGameTest.class.getResourceAsStream(path)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Invented games of "Steve", newest first. */
    private static List<GameRecord> sample() {
        List<GameRecord> all = new ArrayList<>();
        for (Pgn.Parsed p : Pgn.parseAll(resource("/games/sample.pgn")).games()) {
            all.add(0, GameRecord.fromPgn(p, GameRecord.Source.LOCAL, "Steve", 0));
        }
        return all;
    }

    /** Imports games, reviews them with the real engine and visits every page. */
    private void pages() {
        context.runOnClient(mc -> {
            Chess.settings().quality = GameAnalyzer.Quality.FAST;
            try {
                GameLibrary.ImportResult r = Chess.library().importPgn(resource("/games/sample.pgn"), GameRecord.Source.LOCAL, "Steve");
                check(r.added().size() + r.duplicates() == 12, "Imported " + r);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            List<GameRecord> games = Chess.library().find(GameFilter.ALL);
            for (int i = games.size() - 1; i >= 0; i--) {
                Chess.reviews().request(games.get(i));
            }
            ChessScreen.open(Section.LIBRARY);
        });
        shot("library");
        context.waitFor(mc -> !Chess.reviews().isBusy(), 20 * 60 * 5);
        context.runOnClient(mc -> check(Chess.coach().games().size() == 12, "Coach knows " + Chess.coach().games().size() + " games"));
        shot("library-reviewed");
        String id = context.computeOnClient(mc -> Chess.library().find(GameFilter.ALL).get(0).id());
        context.runOnClient(mc -> Navigation.review(id));
        shot("review-summary");
        int ply = context.computeOnClient(mc -> Chess.reviews().report(id).criticalMoments().get(0).ply() + 1);
        context.runOnClient(mc -> Navigation.review(id, ply));
        context.waitTicks(20);
        shot("review-mistake");
        context.runOnClient(mc -> ChessScreen.show(Section.COACH));
        shot("coach");
        context.runOnClient(mc -> Navigation.ask("r1bqkb1r/pppp1ppp/2n2n2/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR b KQkq - 4 4"));
        context.waitTicks(40);
        shot("coach-ask");
        for (int i = 0; i < 5; i++) {
            int tab = i;
            context.runOnClient(mc -> Navigation.puzzles(tab));
            context.waitTicks(20);
            shot("puzzles-" + i);
        }
        context.runOnClient(mc -> Navigation.train(OpeningBook.get().search("Italian Game", 40).stream().filter(o -> o.name().equals("Italian Game")).findFirst().orElseThrow(), 1));
        context.waitTicks(30);
        shot("opening-trainer");
        context.runOnClient(mc -> ChessScreen.show(Section.EXPLORER));
        shot("explorer");
        context.runOnClient(mc -> ChessScreen.show(Section.CHAMPIONS));
        shot("champions");
    }

    private void click(double x, double y) {
        context.getInput().setCursorPos(x, y);
        context.waitTicks(2);
        context.getInput().pressMouse(0);
        context.waitTicks(3);
    }

    /** Opens every tab of the settings and changes a few of them with the mouse. */
    private void settings() {
        String[] names = {"world", "screen", "playing", "engine", "sound", "online", "data"};
        for (int i = 0; i < names.length; i++) {
            int tab = i;
            context.runOnClient(mc -> Navigation.settings(tab));
            context.waitTicks(10);
            shot("settings-" + names[i]);
        }
        context.runOnClient(mc -> Navigation.settings(SettingsPage.WORLD));
        context.waitTicks(3);
        // Marble, blocky pieces on wooden boards.
        click(228 + 18 + 2.5 * 135, 20 + 88 + 16 + 22 + 30);
        click(228 + 18 + 210, 20 + 88 + 16 + 22 + 70 + 30);
        shot("settings-changed");
        context.runOnClient(mc -> System.out.println("SETTINGS wood=" + Chess.settings().wood + " file=" + java.nio.file.Files.exists(Chess.directory().resolve("settings.json"))));
        context.runOnClient(mc -> Navigation.settings(SettingsPage.ENGINE));
        context.waitTicks(3);
        click(228 + 18 + 75, 20 + 88 + 16 + 254 + 18);
        context.waitTicks(60);
        shot("settings-engine-tested");
        context.runOnClient(mc -> {
            Chess.resetSettings();
            Chess.boards().restyle();
        });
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
                Chess.boards().show(b, s);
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
