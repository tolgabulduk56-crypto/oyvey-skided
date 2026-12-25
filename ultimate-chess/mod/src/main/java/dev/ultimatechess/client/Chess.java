package dev.ultimatechess.client;

import dev.ultimatechess.client.chesscom.ChessComAccount;
import dev.ultimatechess.client.game.Reviews;
import dev.ultimatechess.client.game.Sessions;
import dev.ultimatechess.client.online.DirectLink;
import dev.ultimatechess.client.online.Online;
import dev.ultimatechess.client.world.Boards;
import dev.ultimatechess.core.chesscom.ChessComClient;
import dev.ultimatechess.core.coach.CoachProfile;
import dev.ultimatechess.core.engine.EngineService;
import dev.ultimatechess.core.library.GameLibrary;
import dev.ultimatechess.core.puzzles.PuzzleProfile;
import dev.ultimatechess.core.util.JsonFile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Access to the parts of the mod. Everything expensive is created on first use. */
public final class Chess {
    public static final Logger LOG = LoggerFactory.getLogger("Ultimate Chess");

    private static JsonFile<Settings> settingsFile;
    private static Settings settings;
    private static JsonFile<CoachProfile> coachFile;
    private static CoachProfile coach;
    private static JsonFile<PuzzleProfile> puzzleFile;
    private static PuzzleProfile puzzles;
    private static GameLibrary library;
    private static EngineService engine;
    private static EngineService analysis;
    private static ChessComClient chessCom;
    private static final ChessComAccount ACCOUNT = new ChessComAccount();
    private static final Sessions SESSIONS = new Sessions();
    private static final Reviews REVIEWS = new Reviews();
    private static final Boards BOARDS = new Boards();
    private static final Online ONLINE = new Online();
    private static final DirectLink DIRECT = new DirectLink();

    private Chess() {
    }

    /** Folder with games, settings and statistics: {@code .minecraft/ultimatechess}. */
    public static Path directory() {
        return FabricLoader.getInstance().getGameDir().resolve("ultimatechess");
    }

    public static synchronized Settings settings() {
        if (settings == null) {
            settingsFile = new JsonFile<>(directory().resolve("settings.json"), Settings.class, Settings::new);
            settings = settingsFile.load();
            settings.validate();
        }
        return settings;
    }

    public static void saveSettings() {
        settings().validate();
        save(settingsFile, settings);
    }

    /** Returns to the settings of a new installation. */
    public static synchronized void resetSettings() {
        settings();
        settings = new Settings();
        saveSettings();
    }

    private static <T> void save(JsonFile<T> file, T value) {
        try {
            file.save(value);
        } catch (IOException e) {
            LOG.error("Cannot write {}", file.path(), e);
        }
    }

    public static synchronized CoachProfile coach() {
        if (coach == null) {
            coachFile = new JsonFile<>(directory().resolve("coach.json"), CoachProfile.class, CoachProfile::new);
            coach = coachFile.load();
        }
        return coach;
    }

    public static void saveCoach() {
        CoachProfile c = coach();
        save(coachFile, c);
    }

    public static synchronized PuzzleProfile puzzles() {
        if (puzzles == null) {
            puzzleFile = new JsonFile<>(directory().resolve("puzzles.json"), PuzzleProfile.class, PuzzleProfile::new);
            puzzles = puzzleFile.load();
        }
        return puzzles;
    }

    public static void savePuzzles() {
        PuzzleProfile p = puzzles();
        save(puzzleFile, p);
    }

    public static synchronized GameLibrary library() {
        if (library == null) {
            try {
                library = new GameLibrary(directory().resolve("games"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return library;
    }

    private static EngineService.Settings engineSettings() {
        Settings s = settings();
        return new EngineService.Settings(s.enginePath.isBlank() ? null : Path.of(s.enginePath.trim()), directory().resolve("engine"),
                s.nativeEngine, s.engineThreads, s.engineHash);
    }

    /** Engine for opponents and hints. */
    public static synchronized EngineService engine() {
        if (engine == null) {
            engine = new EngineService("Chess engine", Chess::engineSettings);
        }
        return engine;
    }

    /** Second engine for reviews, so that they never delay an opponent. */
    public static synchronized EngineService analysis() {
        if (analysis == null) {
            analysis = new EngineService("Chess analysis", Chess::engineSettings);
        }
        return analysis;
    }

    /** Restarts the engines after their settings changed. */
    public static synchronized void resetEngines() {
        if (engine != null) {
            engine.reset();
        }
        if (analysis != null) {
            analysis.reset();
        }
    }

    public static synchronized ChessComClient chessCom() {
        if (chessCom == null) {
            chessCom = new ChessComClient();
        }
        return chessCom;
    }

    /** The Chess.com player whose games and ratings are shown. */
    public static ChessComAccount account() {
        return ACCOUNT;
    }

    public static Sessions sessions() {
        return SESSIONS;
    }

    public static Reviews reviews() {
        return REVIEWS;
    }

    public static Boards boards() {
        return BOARDS;
    }

    /** Connection to a chess server. */
    public static Online online() {
        return ONLINE;
    }

    /** Games with players of the same Minecraft server, without a chess server. */
    public static DirectLink direct() {
        return DIRECT;
    }

    public static String playerName() {
        return Minecraft.getInstance().getUser().getName();
    }

    /** Runs a task on the client thread. */
    public static void onClient(Runnable task) {
        Minecraft.getInstance().execute(task);
    }

    static synchronized void shutdown() {
        ONLINE.close();
        if (engine != null) {
            engine.close();
        }
        if (analysis != null) {
            analysis.close();
        }
        if (chessCom != null) {
            chessCom.close();
        }
    }
}
