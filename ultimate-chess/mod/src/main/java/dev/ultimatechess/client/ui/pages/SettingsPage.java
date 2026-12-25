package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.Keys;
import dev.ultimatechess.client.Settings;
import dev.ultimatechess.client.Settings.BoardTheme;
import dev.ultimatechess.client.Settings.WoodType;
import dev.ultimatechess.client.UltimateChess;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.PieceArt;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.model.PieceStyle;
import dev.ultimatechess.client.sound.Sounds;
import dev.ultimatechess.client.ui.BoardView;
import dev.ultimatechess.client.ui.Dialog;
import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.TextField;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.client.world.BoardKind;
import dev.ultimatechess.client.world.BoardPicture;
import dev.ultimatechess.core.analysis.GameAnalyzer;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.coach.CoachLevel;
import dev.ultimatechess.core.engine.EngineService;
import dev.ultimatechess.core.engine.SearchRequest;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.util.Util;

/** Everything that can be configured. Changes take effect at once and are saved when they are made. */
public final class SettingsPage extends Page {
    public static final int WORLD = 0;
    public static final int SCREEN = 1;
    public static final int PLAYING = 2;
    public static final int ENGINE = 3;
    public static final int SOUND = 4;
    public static final int ONLINE = 5;
    public static final int DATA = 6;

    private static final String[] TABS = {"Boards in the world", "Boards on the screen", "Playing", "Engine and coach", "Sound", "Online", "Keys and data"};
    private static final int[] WHITES = {0xFFF0DDB6, 0xFFFFFFFF, 0xFFE8C98C, 0xFFF3C7C0, 0xFFC8DDF0, 0xFFCFE8C9};
    private static final int[] BLACKS = {0xFF4A3024, 0xFF23201F, 0xFF6B2A22, 0xFF27405E, 0xFF23513A, 0xFF55306B};
    private static final int[] GLOWS = {0xFF38D6FF, 0xFF5CFF9D, 0xFFB56BFF, 0xFFFF5FA8, 0xFFFFB13D, 0xFFF4F7FF};

    private int tab;
    private final BoardPicture[] pictures = Arrays.stream(BoardKind.values()).map(BoardPicture::new).toArray(BoardPicture[]::new);
    private int kind;
    private float turn = 24;
    private final TextField whiteColor = new TextField(7);
    private final TextField blackColor = new TextField(7);
    private final TextField glowColor = new TextField(7);
    private final TextField enginePath = new TextField(400);
    private final TextField server = new TextField(120);
    private final TextField importName = new TextField(40);
    private final Position sample;
    private final int sampleMove;
    private boolean dirty;
    private String engineState;
    private EngineService.Job<?> engineTest;

    public SettingsPage() {
        ChessGame g = new ChessGame();
        for (String m : "e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8c5 e1g1".split(" ")) {
            g.play(g.position().parseUci(m));
        }
        sample = g.position();
        sampleMove = g.lastMove();
    }

    /** @param t one of the constants of this class */
    public void show(int t) {
        tab = t;
    }

    @Override
    public void opened() {
        Settings s = Chess.settings();
        whiteColor.set(s.whiteColor);
        blackColor.set(s.blackColor);
        glowColor.set(s.glowColor);
        enginePath.set(s.enginePath);
        server.set(s.server);
        importName.set(s.importName);
    }

    @Override
    public void render(Ui ui, Rect area) {
        ui.title(area, "Settings", null);
        int now = ui.tabs(area.below(40).top(32), tab, TABS);
        if (now != tab) {
            tab = now;
            opened();
        }
        Rect body = area.below(88);
        Rect left = body.left(Math.min(590, body.w() * 0.58f));
        Rect right = body.after(left.w() + 18);
        switch (tab) {
            case WORLD -> world(ui, left, right);
            case SCREEN -> screen(ui, left, right);
            case PLAYING -> playing(ui, left);
            case ENGINE -> engine(ui, left, right);
            case SOUND -> sound(ui, left);
            case ONLINE -> online(ui, left, right);
            default -> data(ui, left, right);
        }
        // Sliders change with every frame; the file is written once the mouse button is released.
        if (dirty && !ui.isDown()) {
            dirty = false;
            Chess.saveSettings();
        }
    }

    // -------------------------------------------------------------- helpers

    private static void heading(Ui ui, Rect r, float y, String text) {
        ui.c.label(text, r.x(), r.y() + y, r.w(), 18, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
    }

    /** Switch with a short explanation below its name; needs 46 units. */
    private boolean option(Ui ui, Rect r, float y, String label, String note, boolean value) {
        boolean next = ui.toggle(r.below(y).top(22), label, value);
        ui.c.label(note, r.x(), r.y() + y + 21, r.w() - 50, 16, TextStyle.SMALL, Theme.FAINT, Align.LEFT);
        dirty |= next != value;
        return next;
    }

    /** Slider with its name on the left and its value on the right; needs 34 units. */
    private float slider(Ui ui, Rect r, float y, String label, float value, float min, float max, float step, String text) {
        Rect row = r.below(y).top(26);
        ui.c.label(label, row.x(), row.y(), 180, row.h(), TextStyle.BODY, Theme.TEXT, Align.LEFT);
        ui.c.label(text, row.right() - 74, row.y(), 74, row.h(), TextStyle.SMALL_STRONG, Theme.MUTED, Align.RIGHT);
        float next = ui.slider(new Rect(row.x() + 180, row.y(), row.w() - 264, row.h()), "slider" + label, value, min, max, step);
        dirty |= next != value;
        return next;
    }

    private <T extends Enum<T>> T choice(Ui ui, Rect r, T value, T[] all, String... names) {
        int i = ui.segmented(r, value.ordinal(), names);
        dirty |= i != value.ordinal();
        return all[i];
    }

    private static Rect card(Ui ui, Rect r) {
        ui.panel(r);
        return r.inset(18, 16);
    }

    // ----------------------------------------------------- boards in the world

    private void world(Ui ui, Rect left, Rect right) {
        Canvas c = ui.c;
        Settings s = Chess.settings();
        Object before = look(s);
        Rect in = card(ui, left);
        heading(ui, in, 0, "Wooden board");
        WoodType[] woods = WoodType.values();
        for (int i = 0; i < woods.length; i++) {
            Rect r = in.below(22).row(i / 4, 62, 8).column(i % 4, 4, 8);
            if (ui.card(r, woods[i] == s.wood, "wood" + i)) {
                s.wood = woods[i];
            }
            swatch(c, new Rect(r.x() + 9, r.cy() - 18, 36, 36), woods[i].light, woods[i].dark, woods[i].frame);
            c.paragraph(woods[i].title, r.x() + 53, r.cy() - (c.width(woods[i].title, TextStyle.SMALL_STRONG) > r.w() - 58 ? 15 : 8), r.w() - 56, TextStyle.SMALL_STRONG, Theme.TEXT);
        }
        PieceStyle[] styles = PieceStyle.values();
        String[] names = Arrays.stream(styles).map(p -> p.title).toArray(String[]::new);
        float y = 22 + 132 + 14;
        Rect pair = in.below(y);
        heading(ui, pair.column(0, 2, 16), 0, "Pieces on wooden boards");
        heading(ui, pair.column(1, 2, 16), 0, "Pieces on electric boards");
        s.pieceStyle = choice(ui, pair.below(22).top(34).column(0, 2, 16), s.pieceStyle, styles, names);
        s.electricStyle = choice(ui, pair.below(22).top(34).column(1, 2, 16), s.electricStyle, styles, names);
        y += 70;
        s.whiteColor = color(ui, in.below(y), "White pieces", WHITES, whiteColor, s.whiteColor);
        s.blackColor = color(ui, in.below(y + 38), "Black pieces", BLACKS, blackColor, s.blackColor);
        s.glowColor = color(ui, in.below(y + 76), "Electric glow", GLOWS, glowColor, s.glowColor);
        y += 122;
        s.lighting = slider(ui, in, y, "Light in the dark", s.lighting, 0, 1, 0.05f, Math.round(s.lighting * 100) + " %");
        s.boardSize = slider(ui, in, y + 34, "Size of new boards", s.boardSize, 1, 8, 0.5f, String.format(Locale.ROOT, "%.1f blocks", s.boardSize));
        s.renderDistance = Math.round(slider(ui, in, y + 68, "Visible from", s.renderDistance, 32, 256, 16, s.renderDistance + " blocks"));

        Rect view = right.top(right.h() - 268);
        ui.panel(view);
        turn += 9 * ui.delta();
        pictures[kind].render(ui, view.inset(4).top(view.h() - 52), turn, 31, 4.9f);
        kind = ui.segmented(view.inset(12).bottom(32), kind, "Wooden", "Electric", "Chess.com");
        Rect opt = card(ui, right.bottom(254));
        s.enhancedVisibility = option(ui, opt, 0, "Enhanced visibility", "Larger, brighter pieces with strong contrast", s.enhancedVisibility);
        s.panels = option(ui, opt, 45, "Information panels", "Names, clocks and buttons above the boards", s.panels);
        s.sitDown = option(ui, opt, 90, "Sit down to play", "Looks at the board from the stool", s.sitDown);
        s.particles = option(ui, opt, 135, "Particles on captures", "Splinters and sparks", s.particles);
        s.worldCoordinates = option(ui, opt, 180, "Coordinates on the frame", "Letters and numbers around the squares", s.worldCoordinates);
        if (!look(s).equals(before)) {
            dirty = true;
            Chess.boards().restyle();
        }
    }

    private static List<Object> look(Settings s) {
        return List.of(s.wood, s.pieceStyle, s.electricStyle, s.whiteColor, s.blackColor, s.glowColor, s.enhancedVisibility, s.lighting);
    }

    private static void swatch(Canvas c, Rect r, int light, int dark, int frame) {
        c.round(r.x(), r.y(), r.w(), r.h(), 4, frame);
        float q = (r.w() - 8) / 4;
        for (int i = 0; i < 16; i++) {
            c.rect(r.x() + 4 + i % 4 * q, r.y() + 4 + i / 4 * q, q, q, (i + i / 4) % 2 == 0 ? light : dark);
        }
    }

    private String color(Ui ui, Rect r, String label, int[] palette, TextField field, String value) {
        Canvas c = ui.c;
        Rect row = r.top(32);
        c.label(label, row.x(), row.y(), 120, row.h(), TextStyle.BODY, Theme.TEXT, Align.LEFT);
        int now = Colors.parse(value, palette[0]);
        for (int i = 0; i < palette.length; i++) {
            Rect dot = new Rect(row.x() + 124 + i * 36, row.cy() - 13, 26, 26);
            c.circle(dot.cx(), dot.cy(), 12, palette[i]);
            c.ring(dot.cx(), dot.cy(), 13, now == palette[i] ? 2 : 1, now == palette[i] ? Theme.ACCENT : 0xFF454C5A);
            if (ui.click("color" + label + i, dot)) {
                value = Colors.hex(palette[i]);
                field.set(value);
            }
        }
        Rect box = row.right(124);
        ui.textField(field, box, "#RRGGBB", null);
        c.round(box.right() - 28, box.cy() - 9, 18, 18, 5, now);
        int typed = Colors.parse(field.text(), 0);
        return typed != 0 && typed != Colors.parse(value, 0) ? Colors.hex(typed) : value;
    }

    // ---------------------------------------------------- boards on the screen

    private void screen(Ui ui, Rect left, Rect right) {
        Canvas c = ui.c;
        Settings s = Chess.settings();
        Rect in = card(ui, left);
        heading(ui, in, 0, "Colors");
        BoardTheme[] themes = BoardTheme.values();
        for (int i = 0; i < themes.length; i++) {
            Rect r = in.below(22).row(i / 3, 56, 8).column(i % 3, 3, 8);
            if (ui.card(r, themes[i] == s.theme, "theme" + i)) {
                s.theme = themes[i];
                dirty = true;
            }
            swatch(c, new Rect(r.x() + 9, r.cy() - 18, 36, 36), themes[i].light, themes[i].dark, themes[i].dark);
            c.label(themes[i].title, r.x() + 56, r.y(), r.w() - 60, r.h(), TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        }
        float y = 22 + 3 * 64 + 6;
        heading(ui, in, y, "Pieces");
        PieceArt[] arts = PieceArt.values();
        for (int i = 0; i < arts.length; i++) {
            Rect r = in.below(y + 22).row(i / 4, 66, 8).column(i % 4, 4, 8);
            if (ui.card(r, arts[i] == s.pieceArt, "art" + i)) {
                s.pieceArt = arts[i];
                dirty = true;
            }
            c.piece(arts[i], Position.piece(Position.WHITE, Position.KNIGHT), r.cx() - 36, r.y() + 6, 34, 1);
            c.piece(arts[i], Position.piece(Position.BLACK, Position.QUEEN), r.cx() + 2, r.y() + 6, 34, 1);
            c.label(arts[i].title, r.x(), r.y() + 44, r.w(), 16, TextStyle.SMALL, Theme.MUTED, Align.CENTER);
        }
        y += 22 + (arts.length + 3) / 4 * 74 + 8;
        s.animationMillis = slider(ui, in, y, "Animation", s.animationMillis, 0, 600, 20, s.animationMillis == 0 ? "off" : Math.round(s.animationMillis) + " ms");
        y += 42;
        Rect two = in.below(y);
        s.coordinates = toggle(ui, two.top(24).column(0, 2, 30), "Coordinates", s.coordinates);
        s.legalMoves = toggle(ui, two.top(24).column(1, 2, 30), "Show legal moves", s.legalMoves);
        s.highlightLast = toggle(ui, two.below(32).top(24).column(0, 2, 30), "Highlight the last move", s.highlightLast);

        float size = Math.min(right.w(), right.h());
        BoardView view = preview;
        view.render(ui, right.top(size), sample, new BoardView.Options().last(sampleMove));
        c.label("Animation, legal moves and highlights also apply to the boards in the world.", right.x(), right.y() + size + 8, right.w(), 18, TextStyle.CAPTION, Theme.FAINT, Align.CENTER);
    }

    private final BoardView preview = new BoardView();

    private boolean toggle(Ui ui, Rect r, String label, boolean value) {
        boolean next = ui.toggle(r, label, value);
        dirty |= next != value;
        return next;
    }

    // -------------------------------------------------------------- playing

    private void playing(Ui ui, Rect r) {
        Settings s = Chess.settings();
        Rect in = card(ui, r.top(236));
        s.autoQueen = option(ui, in, 0, "Always promote to a queen", "Otherwise you are asked for the piece every time", s.autoQueen);
        s.confirmResign = option(ui, in, 50, "Ask before resigning", "Prevents resigning by accident", s.confirmResign);
        s.flipLocalBoard = option(ui, in, 100, "Turn the board after each move", "For two players at one computer", s.flipLocalBoard);
        s.showEvaluation = option(ui, in, 150, "Evaluation bar", "Shows who is better in games against the AI champions; never in online games", s.showEvaluation);
    }

    // ----------------------------------------------------- engine and coach

    private void engine(Ui ui, Rect left, Rect right) {
        Canvas c = ui.c;
        Settings s = Chess.settings();
        Object before = engineSettings(s);
        Rect in = card(ui, left.top(330));
        c.text("Chess engine", in.x(), in.y(), TextStyle.HEADING, Theme.TEXT);
        s.nativeEngine = option(ui, in, 34, "Use Stockfish", "The bundled engine; without it the slower built-in Java engine is used", s.nativeEngine);
        heading(ui, in, 86, "Another UCI engine (optional)");
        ui.textField(enginePath, in.below(108).top(36), "Path of the program, for example a newer Stockfish", "cpu");
        String path = enginePath.text().trim();
        boolean found = path.isEmpty() || exists(path);
        c.label(found ? "Leave this empty to use the engine that comes with the mod." : "There is no file with this name.", in.x(), in.y() + 146, in.w(), 18, TextStyle.SMALL, found ? Theme.FAINT : Theme.RED, Align.LEFT);
        if (found && !path.equals(s.enginePath)) {
            s.enginePath = path;
        }
        int free = Runtime.getRuntime().availableProcessors() - 1;
        if (free > 1) {
            s.engineThreads = Math.round(slider(ui, in, 176, "Processor threads", s.engineThreads, 1, free, 1, String.valueOf(s.engineThreads)));
        } else {
            c.label("One processor thread, because this computer has no more to spare", in.x(), in.y() + 176, in.w(), 26, TextStyle.BODY, Theme.MUTED, Align.LEFT);
        }
        s.engineHash = Math.round(slider(ui, in, 210, "Memory", s.engineHash, 16, 1024, 16, s.engineHash + " MB"));
        Rect test = in.below(254).top(36);
        boolean running = engineTest != null && !engineTest.future().isDone();
        if (ui.button(test.left(150), "Test the engine", "activity", Ui.Kind.NORMAL, !running)) {
            test();
        }
        if (running) {
            ui.spinner(test.x() + 176, test.cy(), 9, Theme.ACCENT);
        } else if (engineState != null) {
            c.label(engineState, test.x() + 164, test.y(), test.w() - 164, test.h(), TextStyle.BODY, Theme.TEXT, Align.LEFT);
        }
        if (!engineSettings(s).equals(before)) {
            dirty = true;
            engineState = null;
            resetEngines = true;
        }
        if (resetEngines && !ui.isDown() && !ui.isFocused(enginePath)) {
            resetEngines = false;
            Chess.saveSettings();
            Chess.resetEngines();
        }

        Rect rv = card(ui, left.below(344).top(178));
        c.text("Game Review", rv.x(), rv.y(), TextStyle.HEADING, Theme.TEXT);
        s.autoReview = option(ui, rv, 32, "Analyse every finished game", "Runs in the background as soon as a game is over", s.autoReview);
        heading(ui, rv, 82, "Depth of the analysis");
        s.quality = choice(ui, rv.below(104).top(34), s.quality, GameAnalyzer.Quality.values(), "Fast", "Standard", "Deep");

        Rect co = card(ui, right.top(330));
        c.text("Coach", co.x(), co.y(), TextStyle.HEADING, Theme.TEXT);
        s.liveCoach = option(ui, co, 34, "Comments during a game", "Against AI champions, after your moves", s.liveCoach);
        heading(ui, co, 86, "Explanations for");
        CoachLevel[] levels = CoachLevel.values();
        for (int i = 0; i < levels.length; i++) {
            Rect l = co.below(108).row(i, 44, 6);
            if (ui.card(l, levels[i] == s.coachLevel, "coach" + i)) {
                s.coachLevel = levels[i];
                dirty = true;
            }
            c.label(levels[i].label(), l.x() + 12, l.y() + 3, l.w() - 20, 20, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
            c.label(levels[i].description(), l.x() + 12, l.y() + 22, l.w() - 20, 16, TextStyle.CAPTION, Theme.MUTED, Align.LEFT);
        }
    }

    private boolean resetEngines;

    private static List<Object> engineSettings(Settings s) {
        return List.of(s.nativeEngine, s.enginePath, s.engineThreads, s.engineHash);
    }

    private static boolean exists(String path) {
        try {
            return Files.isRegularFile(Path.of(path));
        } catch (InvalidPathException e) {
            return false;
        }
    }

    private void test() {
        engineState = null;
        long start = System.nanoTime();
        EngineService.Job<dev.ultimatechess.core.engine.SearchResult> job = Chess.engine().search(SearchRequest.of(sample.toFen(), 16, 1500, 1), null);
        engineTest = job;
        job.future().whenComplete((r, e) -> Chess.onClient(() -> {
            if (e != null || r == null) {
                engineState = "The engine did not answer.";
                return;
            }
            double seconds = (System.nanoTime() - start) / 1e9;
            engineState = String.format(Locale.ROOT, "%s works: depth %d in %.1f s", Chess.engine().engineName(), r.depth(), seconds);
        }));
    }

    // ---------------------------------------------------------------- sound

    private void sound(Ui ui, Rect r) {
        Settings s = Chess.settings();
        Rect in = card(ui, r.top(286));
        s.volume = slider(ui, in, 0, "Volume", s.volume, 0, 1, 0.05f, s.volume == 0 ? "silent" : Math.round(s.volume * 100) + " %");
        s.moveSounds = option(ui, in, 44, "Pieces", "Moves, captures, checks and castling, also from boards in the world", s.moveSounds);
        s.interfaceSounds = option(ui, in, 94, "Buttons", "A quiet click", s.interfaceSounds);
        s.clockWarning = option(ui, in, 144, "Time trouble", "A warning when your clock runs low", s.clockWarning);
        Rect play = in.below(202).top(36);
        Sounds[] sounds = {Sounds.MOVE, Sounds.CAPTURE, Sounds.CHECK, Sounds.LOW_TIME};
        String[] names = {"Move", "Capture", "Check", "Low time"};
        for (int i = 0; i < sounds.length; i++) {
            if (ui.button(play.column(i, 4, 8), names[i], "volume-2", Ui.Kind.NORMAL, s.volume > 0)) {
                sounds[i].play();
            }
        }
    }

    // --------------------------------------------------------------- online

    private void online(Ui ui, Rect left, Rect right) {
        Settings s = Chess.settings();
        Rect in = card(ui, left.top(286));
        ui.c.text("Chess server", in.x(), in.y(), TextStyle.HEADING, Theme.TEXT);
        ui.textField(server, in.below(32).top(36), "Address, for example chess.example.com", "server");
        if (!server.text().trim().equals(s.server)) {
            s.server = server.text().trim();
            dirty = true;
        }
        s.autoConnect = option(ui, in, 84, "Connect at game start", "Only when an address is set", s.autoConnect);
        s.guest = option(ui, in, 134, "Play as a guest", "Without proof of your Minecraft account; ranked games are not possible", s.guest);
        s.shareBoards = option(ui, in, 184, "Share my boards", "Players on the same Minecraft and chess server see your boards and can sit down", s.shareBoards);
        Rect d = card(ui, left.below(300).top(110));
        ui.c.text("Direct Link", d.x(), d.y(), TextStyle.HEADING, Theme.TEXT);
        s.directLink = option(ui, d, 32, "Accept games through private messages", "Friendly games with players on the same Minecraft server, without a chess server", s.directLink);
        Rect p = card(ui, right.top(250));
        ui.c.text("Your data", p.x(), p.y(), TextStyle.HEADING, Theme.TEXT);
        ui.c.paragraph("The chess server learns your player name and account id and stores your online games and ratings. It never receives your Minecraft password or session: Mojang confirms to the server that you own the account.\n\n"
                + "When boards are shared it also learns which of its players are in the same world, but not the address of the Minecraft server.", p.x(), p.y() + 32, p.w(), TextStyle.BODY, Theme.MUTED);
    }

    // -------------------------------------------------------- keys and data

    private void data(Ui ui, Rect left, Rect right) {
        Canvas c = ui.c;
        Minecraft mc = Minecraft.getInstance();
        Rect k = card(ui, left.top(248));
        c.text("Keys", k.x(), k.y(), TextStyle.HEADING, Theme.TEXT);
        KeyMapping[] keys = {Keys.MENU, Keys.PLACE, Keys.SIT, Keys.VISIBILITY};
        for (int i = 0; i < keys.length; i++) {
            Rect row = k.below(32).row(i, 32, 4);
            c.label(net.minecraft.network.chat.Component.translatable(keys[i].getName()).getString(), row.x(), row.y(), row.w() - 160, row.h(), TextStyle.BODY, Theme.TEXT, Align.LEFT);
            String name = keys[i].getTranslatedKeyMessage().getString();
            Rect box = row.right(150);
            c.round(box.x(), box.y() + 2, box.w(), box.h() - 4, 6, 0xFF16181E);
            c.label(name, box.x(), box.y(), box.w(), box.h(), TextStyle.SMALL_STRONG, keys[i].isUnbound() ? Theme.FAINT : Theme.ACCENT, Align.CENTER);
        }
        if (ui.button(k.bottom(36).left(210), "Change the keys", "keyboard", Ui.Kind.NORMAL)) {
            mc.setScreen(new KeyBindsScreen(mc.screen, mc.options));
            return;
        }
        Rect d = card(ui, left.below(262).top(216));
        c.text("Games and statistics", d.x(), d.y(), TextStyle.HEADING, Theme.TEXT);
        c.paragraph("Your games, reviews, coach profile and settings are stored in the folder “ultimatechess” of your Minecraft directory. Copy it to keep them or to move them to another computer.", d.x(), d.y() + 30, d.w(), TextStyle.BODY, Theme.MUTED);
        c.label("Your name in imported games", d.x(), d.y() + 100, 200, 34, TextStyle.BODY, Theme.TEXT, Align.LEFT);
        ui.textField(importName, new Rect(d.x() + 210, d.y() + 100, d.w() - 210, 34), Chess.playerName(), "user");
        if (!importName.text().trim().equals(Chess.settings().importName)) {
            Chess.settings().importName = importName.text().trim();
            dirty = true;
        }
        Rect b = d.bottom(36);
        if (ui.button(b.column(0, 2, 10), "Open the folder", "hard-drive", Ui.Kind.NORMAL)) {
            Util.getPlatform().openPath(Chess.directory());
        }
        if (ui.button(b.column(1, 2, 10), "Reset all settings", "rotate-ccw", Ui.Kind.NORMAL)) {
            ui.open(Dialog.confirm("Reset all settings?", "Your games, statistics and boards stay as they are.", "Reset", () -> {
                Chess.resetSettings();
                Chess.boards().restyle();
                Chess.resetEngines();
                opened();
            }));
        }
        Rect a = card(ui, right.top(478));
        String version = FabricLoader.getInstance().getModContainer(UltimateChess.MOD_ID).map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("");
        c.icon("crown", a.x() + 14, a.y() + 14, 28, Theme.ACCENT);
        c.text("Ultimate Chess " + version, a.x() + 38, a.y() + 3, TextStyle.HEADING, Theme.TEXT);
        c.paragraph("Free and open source under the MIT license.\n\n"
                + "Stockfish 11 runs as a separate program under the GNU GPL 3. Its source code is part of this project's repository.\n\n"
                + "Puzzles from the Lichess database (CC0). Opening names from the Lichess opening list (CC0). Chess pieces by Colin M. L. Burnett. Icons by Lucide. Typeface Inter by Rasmus Andersson.\n\n"
                + "Not affiliated with Mojang, Microsoft, Chess.com, Lichess or any of the players whose styles inspired the AI champions.", a.x(), a.y() + 44, a.w(), TextStyle.BODY, Theme.MUTED);
    }
}
