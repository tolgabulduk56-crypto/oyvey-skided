package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.BoardSource;
import dev.ultimatechess.client.game.LiveAnalysis;
import dev.ultimatechess.client.game.ReplaySource;
import dev.ultimatechess.client.game.Sessions;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.Font;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.sound.Sounds;
import dev.ultimatechess.client.ui.BoardView;
import dev.ultimatechess.client.ui.Charts;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.GameList;
import dev.ultimatechess.client.ui.MoveList;
import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.PlayerStrip;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Toasts;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.core.analysis.GameAnalyzer;
import dev.ultimatechess.core.analysis.GamePhase;
import dev.ultimatechess.core.analysis.GameReport;
import dev.ultimatechess.core.analysis.MoveClass;
import dev.ultimatechess.core.analysis.MoveReview;
import dev.ultimatechess.core.analysis.SideSummary;
import dev.ultimatechess.core.analysis.WinProbability;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.coach.CoachLevel;
import dev.ultimatechess.core.coach.Exercise;
import dev.ultimatechess.core.coach.Explanation;
import dev.ultimatechess.core.coach.Lines;
import dev.ultimatechess.core.coach.MoveExplainer;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.engine.SearchResult;
import dev.ultimatechess.core.library.GameFilter;
import dev.ultimatechess.core.library.GameRecord;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** Move by move review of a stored game with explanations, variations and exercises. */
public final class ReviewPage extends Page {
    private static final TextStyle ACCURACY = new TextStyle(Font.BOLD, 26);

    private final BoardView board = new BoardView();
    private final MoveList moves = new MoveList();
    private final GameList latest = new GameList();
    private final LiveAnalysis live = new LiveAnalysis();
    private final Ui.Scroll summary = new Ui.Scroll();
    private final Ui.Scroll notes = new Ui.Scroll();
    private GameRecord record;
    private ChessGame game;
    private GameReport report;
    private ReplaySource replay;
    private int ply;
    private int tab;
    private boolean playing;
    private double nextStep;
    private boolean engine;
    private boolean showBest = true;

    /** Moves tried on the board: the game up to {@code base}, then other moves. Null while following the game. */
    private ChessGame line;
    private int base;
    private int cursor;
    private String lineTitle;

    private Exercise exercise;
    private Position exercisePosition;
    private int exerciseState;
    private int exerciseStep;

    private Explanation explanation;
    private int explained = -1;
    private CoachLevel explainedLevel;

    private final BoardSource shown = new BoardSource() {
        @Override
        public ChessGame game() {
            return game;
        }

        @Override
        public Position position() {
            return exercisePosition != null ? exercisePosition : line != null ? line.positionAt(cursor) : replay.position();
        }

        @Override
        public String name(int side) {
            return record.name(side);
        }

        @Override
        public String detail(int side) {
            return replay.detail(side);
        }

        @Override
        public long clock(int side) {
            return replay.clock(side);
        }

        @Override
        public String status() {
            return replay.status();
        }
    };

    /** Shows a game of the library. */
    /** Whether this game is on the screen right now. */
    public boolean isShowing(String id) {
        return ChessScreen.isShowing(Section.REVIEW) && record != null && record.id().equals(id);
    }

    public void open(String id) {
        GameRecord r = Chess.library().get(id);
        if (r == null) {
            return;
        }
        record = r;
        game = r.toGame();
        report = null;
        replay = new ReplaySource(r, false);
        ply = 0;
        tab = 0;
        playing = false;
        explained = -1;
        summary.offset = 0;
        leaveLine();
        exercise = null;
        exercisePosition = null;
        board.deselect();
        board.clearDrawings();
        board.flipped = r.playerSide() == Position.BLACK;
        replay.show(0);
    }

    /** Opens a game at a certain move. */
    public void open(String id, int at) {
        open(id);
        if (record != null) {
            go(at, false);
            tab = 1;
        }
    }

    @Override
    public void opened() {
        latest.refresh();
        if (record != null && Chess.library().get(record.id()) == null) {
            record = null;
        }
    }

    private void leaveLine() {
        line = null;
        lineTitle = null;
        live.stop();
    }

    private void go(int to, boolean sound) {
        int next = Math.max(0, Math.min(game.size(), to));
        if (sound && next == ply + 1) {
            Sessions.moveSound(game.positionAt(ply), game.plies().get(ply).move(), null);
        }
        ply = next;
        replay.show(ply);
        leaveLine();
        exercise = null;
        exercisePosition = null;
        notes.offset = 0;
        board.clearDrawings();
    }

    private void step(int by) {
        if (exercise != null) {
            return;
        }
        if (line == null) {
            go(ply + by, true);
            return;
        }
        int next = cursor + by;
        if (next < base) {
            leaveLine();
        } else if (next <= line.size()) {
            if (by > 0) {
                Sessions.moveSound(line.positionAt(cursor), line.plies().get(cursor).move(), null);
            }
            cursor = next;
        }
    }

    /** Starts a side line after {@code from} half moves of the game. */
    private void explore(int from, List<Integer> played, int shownMoves, String title) {
        line = LiveAnalysis.prefix(game, from);
        base = from;
        for (int m : played) {
            if (!line.play(m, -1)) {
                break;
            }
        }
        cursor = Math.min(line.size(), from + shownMoves);
        lineTitle = title;
        playing = false;
        exercise = null;
        exercisePosition = null;
        notes.offset = 0;
        tab = 1;
    }

    @Override
    public void render(Ui ui, Rect area) {
        if (record == null) {
            choose(ui, area);
            return;
        }
        if (report == null) {
            report = Chess.reviews().report(record.id());
            explained = -1;
        }
        if (playing && ui.time() >= nextStep) {
            nextStep = ui.time() + 1.3;
            step(1);
            playing = ply < game.size();
        }
        Canvas c = ui.c;
        float strip = 40;
        float size = BoardView.fit(ui, Math.min(area.h() - 2 * strip, area.w() - 26 - 372));
        float top = area.y() + (area.h() - size - 2 * strip) / 2;
        Rect b = new Rect(area.x() + 26, top + strip, size, size);
        int bottomSide = board.flipped ? Position.BLACK : Position.WHITE;
        PlayerStrip.render(ui, new Rect(b.x(), top - 1, size, strip), shown, bottomSide ^ 1);
        PlayerStrip.render(ui, new Rect(b.x(), b.bottom() + 1, size, strip), shown, bottomSide);
        if (engine || line != null) {
            live.update(line != null ? line : game, line != null ? cursor : ply);
        } else {
            live.stop();
        }
        evaluation(ui, new Rect(area.x(), b.y(), 16, size));
        play(ui, b);
        Rect side = new Rect(b.right() + 20, top + 2, area.right() - b.right() - 20, size + 2 * strip - 4);
        ui.panel(side);
        side(ui, side.inset(16, 12));
        keys(ui);
    }

    // --------------------------------------------------------------- board

    private void evaluation(Ui ui, Rect r) {
        Double win = null;
        String text = null;
        SearchResult now = live.result();
        if (exercise != null) {
            BoardView.evaluationBar(ui, r, null, null, board.flipped);
            return;
        }
        if (line == null && report != null) {
            win = report.whiteWin(ply);
            text = report.evaluations().get(Math.min(ply, report.evaluations().size() - 1)).shortFormat();
        }
        if ((line != null || report == null) && now != null) {
            Score white = live.white(now.score());
            win = WinProbability.of(white);
            text = white.shortFormat();
        }
        BoardView.evaluationBar(ui, r, win, text, board.flipped);
    }

    private void play(Ui ui, Rect b) {
        BoardView.Options o = new BoardView.Options();
        if (exercise != null) {
            boolean open = exerciseState == 0;
            int side = exercisePosition.sideToMove();
            o.movable(open && side == Position.WHITE, open && side == Position.BLACK);
            int move = board.render(ui, b, exercisePosition, o);
            if (move != Move.NONE) {
                answer(move);
            }
            return;
        }
        o.movable(true, true);
        MoveReview m = review();
        int from = line != null ? cursor : ply;
        ChessGame g = line != null ? line : game;
        o.last(from == 0 ? Move.NONE : g.plies().get(from - 1).move());
        if (m != null) {
            o.badge = m.type();
            o.badgeSquare = Move.to(m.move());
            if (showBest && m.type().isError()) {
                o.arrow(m.bestMove(), BoardView.BEST_ARROW);
            }
        }
        SearchResult r = live.result();
        if (r != null && (line != null || engine) && r.bestMove() != Move.NONE) {
            o.arrow(r.bestMove(), BoardView.IDEA_ARROW);
        }
        int move = board.render(ui, b, shown.position(), o);
        if (move == Move.NONE) {
            return;
        }
        playing = false;
        if (line == null && ply < game.size() && game.plies().get(ply).move() == move) {
            step(1);
        } else if (line != null && cursor < line.size() && line.plies().get(cursor).move() == move) {
            step(1);
        } else {
            ChessGame before = line != null ? line : game;
            int at = line != null ? cursor : ply;
            int start = line != null ? base : ply;
            ChessGame next = LiveAnalysis.prefix(before, at);
            Sessions.moveSound(before.positionAt(at), move, null);
            next.play(move, -1);
            if (line == null) {
                lineTitle = "Your variation";
            }
            line = next;
            base = start;
            cursor = next.size();
            tab = 1;
            notes.offset = 0;
        }
    }

    /** Review of the move that led to the shown position. */
    private MoveReview review() {
        return line == null && exercise == null && report != null && ply > 0 && ply <= report.moves().size() ? report.moves().get(ply - 1) : null;
    }

    private void keys(Ui ui) {
        if (ui.keyPressed(GLFW.GLFW_KEY_LEFT)) {
            playing = false;
            step(-1);
        }
        if (ui.keyPressed(GLFW.GLFW_KEY_RIGHT)) {
            playing = false;
            step(1);
        }
        if (ui.keyPressed(GLFW.GLFW_KEY_HOME)) {
            go(0, false);
        }
        if (ui.keyPressed(GLFW.GLFW_KEY_END)) {
            go(game.size(), false);
        }
        if (ui.keyPressed(GLFW.GLFW_KEY_DOWN)) {
            critical();
        }
        if (ui.keyPressed(GLFW.GLFW_KEY_F)) {
            board.flipped = !board.flipped;
        }
        if (ui.keyPressed(GLFW.GLFW_KEY_SPACE)) {
            togglePlaying(ui);
        }
    }

    private void togglePlaying(Ui ui) {
        playing = !playing;
        if (playing) {
            tab = 1;
            nextStep = ui.time() + 0.4;
            if (ply == game.size() || line != null || exercise != null) {
                go(ply == game.size() ? 0 : ply, false);
            }
        }
    }

    /** Next moment that decided the game; starts again at the first one. */
    private void critical() {
        if (report == null) {
            return;
        }
        List<MoveReview> all = report.criticalMoments();
        if (all.isEmpty()) {
            return;
        }
        MoveReview next = all.stream().filter(m -> m.ply() + 1 > ply).findFirst().orElse(all.get(0));
        go(next.ply() + 1, true);
        tab = 1;
    }

    // --------------------------------------------------------------- panel

    private void side(Ui ui, Rect in) {
        Canvas c = ui.c;
        if (ui.iconButton(new Rect(in.x() - 6, in.y(), 28, 28), "arrow-left", "All games")) {
            record = null;
            latest.refresh();
            live.stop();
            return;
        }
        c.label(record.white() + " – " + record.black(), in.x() + 28, in.y(), in.w() - 124, 20, TextStyle.HEADING, Theme.TEXT, Align.LEFT);
        String about = game.outcomeText() + (record.opening().isEmpty() ? "" : " · " + record.opening());
        c.label(about, in.x() + 28, in.y() + 19, in.w() - 124, 16, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        Rect tools = new Rect(in.right() - 92, in.y(), 92, 28);
        if (ui.iconButton(tools.column(0, 3, 4), "cpu", engine ? "Hide engine lines" : "Show engine lines", engine, true)) {
            engine = !engine;
        }
        if (ui.iconButton(tools.column(1, 3, 4), "copy", "Copy as PGN")) {
            Minecraft.getInstance().keyboardHandler.setClipboard(record.toPgn());
            Toasts.show("copy", "Copied", "The game is on your clipboard as PGN.", Theme.ACCENT);
        }
        boolean world = !Chess.boards().own().isEmpty();
        if (ui.iconButton(tools.column(2, 3, 4), "box", world ? "Replay on your board in the world" : "Place a board in the world to replay games there", false, world)) {
            replayInWorld();
        }
        Rect graph = in.below(44).top(84);
        if (report != null) {
            int at = Charts.evaluation(ui, graph, game, report, line != null ? Math.min(base, game.size()) : ply);
            if (at >= 0) {
                playing = false;
                go(at, false);
                tab = 1;
            }
        } else {
            analyse(ui, graph);
        }
        tab = ui.tabs(in.below(134).top(30), tab, "Summary", "Move by move");
        Rect content = new Rect(in.x(), in.y() + 172, in.w(), in.h() - 172 - 42);
        if (tab == 0) {
            if (report != null) {
                summary(ui, content);
            } else {
                facts(ui, content);
            }
        } else {
            moves(ui, content);
        }
        Rect nav = in.bottom(32);
        String[] icons = {"chevrons-left", "chevron-left", playing ? "pause" : "play", "chevron-right", "chevrons-right", "target", "flip-vertical-2"};
        String[] tips = {"Start (Home)", "Previous move (Left)", playing ? "Pause (Space)" : "Play the game (Space)", "Next move (Right)", "End (End)", "Next critical moment (Down)", "Turn the board (F)"};
        for (int i = 0; i < icons.length; i++) {
            if (ui.iconButton(nav.column(i, icons.length, 4), icons[i], tips[i], i == 2 && playing, i != 5 || report != null)) {
                switch (i) {
                    case 0 -> go(0, false);
                    case 1 -> {
                        playing = false;
                        step(-1);
                    }
                    case 2 -> togglePlaying(ui);
                    case 3 -> {
                        playing = false;
                        step(1);
                    }
                    case 4 -> go(game.size(), false);
                    case 5 -> critical();
                    default -> board.flipped = !board.flipped;
                }
            }
        }
    }

    private void replayInWorld() {
        Minecraft mc = Minecraft.getInstance();
        WorldBoard best = null;
        for (WorldBoard b : Chess.boards().own()) {
            if (mc.player != null && (best == null || mc.player.position().distanceTo(b.pos()) < mc.player.position().distanceTo(best.pos()))) {
                best = b;
            }
        }
        if (best != null) {
            Chess.boards().show(best, new ReplaySource(record, true));
            mc.setScreen(null);
        }
    }

    private void analyse(Ui ui, Rect r) {
        Canvas c = ui.c;
        double progress = Chess.reviews().progress(record.id());
        if (progress >= 0) {
            c.label("Analysing with " + Chess.analysis().engineName() + "… " + Math.round(progress * 100) + " %", r.x(), r.y() + 8, r.w(), 20, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
            ui.progress(new Rect(r.x(), r.y() + 36, r.w(), 7), (float) progress, Theme.ACCENT);
            c.label("You can look at the game or do something else meanwhile.", r.x(), r.y() + 52, r.w(), 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            return;
        }
        String[] names = {"Fast", "Standard", "Deep"};
        int q = Chess.settings().quality.ordinal();
        int now = ui.segmented(r.top(32), q, names);
        if (now != q) {
            Chess.settings().quality = GameAnalyzer.Quality.values()[now];
            Chess.saveSettings();
        }
        if (ui.button(new Rect(r.x(), r.y() + 42, r.w(), 40), "Analyse this game", "scan-search", Ui.Kind.PRIMARY, game.size() > 0)) {
            Chess.reviews().request(record);
        }
    }

    private void facts(Ui ui, Rect r) {
        Canvas c = ui.c;
        String[][] rows = {{"Played", GameList.date(record.time())}, {"Kind", record.source().label()}, {"Time control", record.control().isUnlimited() ? "No clock" : record.control().label() + " " + record.category().label()},
                {"Opening", record.opening().isEmpty() ? "–" : record.eco() + " " + record.opening()}, {"Moves", String.valueOf((game.size() + 1) / 2)}, {"Result", game.outcomeText()}};
        for (int i = 0; i < rows.length; i++) {
            c.label(rows[i][0], r.x(), r.y() + i * 28, 100, 28, TextStyle.BODY, Theme.MUTED, Align.LEFT);
            c.label(rows[i][1], r.x() + 104, r.y() + i * 28, r.w() - 104, 28, TextStyle.BODY, Theme.TEXT, Align.LEFT);
        }
    }

    // ------------------------------------------------------------- summary

    private void summary(Ui ui, Rect r) {
        Canvas c = ui.c;
        List<MoveReview> critical = report.criticalMoments();
        MoveClass[] classes = MoveClass.values();
        float h = 92 + 4 * 24 + 14 + classes.length * 24 + 40 + 3 * 24 + 40 + Math.max(1, critical.size()) * 30 + 40;
        ui.beginScroll(summary, r, h);
        float w = r.w() - 10;
        float y = r.y();
        for (int side = 0; side < 2; side++) {
            Rect t = new Rect(r.x(), y, w, 80).column(side, 2, 10);
            SideSummary s = report.side(side);
            boolean you = record.playerSide() == side;
            c.round(t.x(), t.y(), t.w(), t.h(), 8, side == Position.WHITE ? 0xFFECE8DF : 0xFF111318);
            int ink = side == Position.WHITE ? 0xFF24211C : Theme.TEXT;
            c.label(you ? "You" : record.name(side), t.x() + 12, t.y() + 9, t.w() - 24, 16, TextStyle.SMALL_STRONG, Colors.alpha(ink, 0.75f), Align.LEFT);
            c.text(String.format(Locale.ROOT, "%.1f", s.accuracy()), t.x() + 12, t.y() + 25, ACCURACY, ink);
            c.label("Accuracy", t.x() + 12, t.y() + 56, t.w() - 24, 16, TextStyle.SMALL, Colors.alpha(ink, 0.6f), Align.LEFT);
        }
        y += 92;
        SideSummary a = report.white();
        SideSummary b = report.black();
        y = pair(c, r.x(), y, w, "Performance rating", a.performance() > 0 ? String.valueOf(a.performance()) : "–", b.performance() > 0 ? String.valueOf(b.performance()) : "–");
        y = pair(c, r.x(), y, w, "Avg. centipawn loss", String.valueOf(a.averageCentipawnLoss()), String.valueOf(b.averageCentipawnLoss()));
        y = pair(c, r.x(), y, w, "Best moves", a.bestMoves() + " / " + a.moves(), b.bestMoves() + " / " + b.moves());
        y = pair(c, r.x(), y, w, "Missed tactics", String.valueOf(a.missedTactics()), String.valueOf(b.missedTactics()));
        y += 14;
        for (MoveClass k : classes) {
            Rect row = new Rect(r.x(), y, w, 24);
            float lw = c.width(k.label(), TextStyle.BODY) + 24;
            BoardView.badge(c, row.cx() - lw / 2 + 8, row.cy(), 8, k);
            c.textCentered(k.label(), row.cx() - lw / 2 + 24, row.cy(), TextStyle.BODY, Theme.TEXT);
            ui.tooltip(row, k.meaning());
            for (int side = 0; side < 2; side++) {
                int n = report.side(side).count(k);
                c.label(String.valueOf(n), side == 0 ? row.x() : row.right() - 60, row.y(), 60, 24, TextStyle.STRONG, n == 0 ? Theme.FAINT : Theme.TEXT, side == 0 ? Align.LEFT : Align.RIGHT);
            }
            y += 24;
        }
        y = heading(c, r.x(), y + 14, "Accuracy by phase");
        for (GamePhase p : GamePhase.values()) {
            y = pair(c, r.x(), y, w, p.label(), percent(a.phaseAccuracy().get(p)), percent(b.phaseAccuracy().get(p)));
        }
        y = heading(c, r.x(), y + 14, "Critical moments");
        if (critical.isEmpty()) {
            c.label("The game was never really in danger of changing hands.", r.x(), y, w, 24, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            y += 30;
        }
        for (MoveReview m : critical) {
            Rect row = new Rect(r.x(), y, w, 28);
            if (ui.hover(row)) {
                c.round(row.x(), row.y(), row.w(), row.h(), 6, Theme.RAISED);
            }
            BoardView.badge(c, row.x() + 12, row.cy(), 8, m.type());
            c.textCentered(number(m) + " " + m.san(), row.x() + 28, row.cy(), TextStyle.STRONG, Theme.TEXT);
            c.label(m.type().label() + (m.isBest() ? "" : " · best was " + m.bestSan()), row.x() + 118, row.y(), row.w() - 124, row.h(), TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            if (ui.click("critical" + m.ply(), row)) {
                go(m.ply() + 1, true);
                tab = 1;
            }
            y += 30;
        }
        c.label("Analysed with " + report.engine() + ", depth " + report.depth(), r.x(), y + 12, w, 18, TextStyle.CAPTION, Theme.FAINT, Align.LEFT);
        ui.endScroll(summary, r);
    }

    private static float heading(Canvas c, float x, float y, String text) {
        c.text(text, x, y, TextStyle.STRONG, Theme.TEXT);
        return y + 26;
    }

    private static float pair(Canvas c, float x, float y, float w, String label, String white, String black) {
        c.label(white, x, y, 80, 24, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        c.label(label, x, y, w, 24, TextStyle.BODY, Theme.MUTED, Align.CENTER);
        c.label(black, x + w - 80, y, 80, 24, TextStyle.STRONG, Theme.TEXT, Align.RIGHT);
        return y + 24;
    }

    private static String percent(Double v) {
        return v == null ? "–" : String.format(Locale.ROOT, "%.1f", v);
    }

    private String number(MoveReview m) {
        Position start = game.positionAt(0);
        return MoveReview.numbering(m.ply(), start.fullmoveNumber(), start.sideToMove() == Position.WHITE);
    }

    // --------------------------------------------------------------- moves

    private void moves(Ui ui, Rect r) {
        Rect card = r.top(Math.round(r.h() * 0.64f));
        ui.c.round(card.x(), card.y(), card.w(), card.h(), 8, 0xFF16181E);
        Rect in = card.inset(12, 10);
        if (exercise != null) {
            exerciseCard(ui, in);
        } else if (line != null) {
            lineCard(ui, in);
        } else {
            moveCard(ui, in);
        }
        int clicked = moves.render(ui, new Rect(r.x() - 6, card.bottom() + 8, r.w() + 12, r.bottom() - card.bottom() - 8), game, line != null ? -1 : ply, report);
        if (clicked >= 0) {
            playing = false;
            go(clicked, false);
        }
    }

    private void moveCard(Ui ui, Rect r) {
        Canvas c = ui.c;
        MoveReview m = review();
        if (m == null) {
            c.text(ply == 0 ? "Ready to review" : "Position after " + game.plies().get(ply - 1).san(), r.x(), r.y(), TextStyle.HEADING, Theme.TEXT);
            c.paragraph(report != null ? "Step through the game with the arrow keys, or jump from one critical moment to the next with the target button. Move the pieces yourself to try something else."
                    : "Analyse the game to see what was good, what went wrong and why. You can already step through it and try other moves.", r.x(), r.y() + 26, r.w(), TextStyle.BODY, Theme.MUTED);
            if (engine) {
                engineLines(ui, new Rect(r.x(), r.bottom() - 84, r.w(), 84));
            } else if (report != null && ply == 0 && !report.criticalMoments().isEmpty()
                    && ui.button(r.bottom(34), "Go to the first critical moment", "target", Ui.Kind.NORMAL)) {
                critical();
            }
            return;
        }
        CoachLevel level = Chess.settings().coachLevel;
        if (explained != ply || explainedLevel != level) {
            explained = ply;
            explainedLevel = level;
            explanation = MoveExplainer.explain(game.positionAt(ply - 1), m, level);
        }
        BoardView.badge(c, r.x() + 10, r.y() + 11, 10, m.type());
        c.label(number(m) + " " + m.san(), r.x() + 28, r.y(), 110, 22, TextStyle.HEADING, Theme.TEXT, Align.LEFT);
        String verdict = WinProbability.verdict(report.whiteWin(ply)) + (level.showsNumbers() ? " (" + report.evaluations().get(ply).format() + ")" : "");
        c.label(verdict, r.x() + 130, r.y(), r.w() - 130, 22, TextStyle.SMALL_STRONG, Theme.MUTED, Align.RIGHT);
        boolean error = m.type().isError();
        float buttons = error || !m.isBest() || m.reply().size() > 1 ? 40 : 0;
        Rect text = new Rect(r.x(), r.y() + 30, r.w(), r.h() - 30 - buttons - (engine ? 84 : 0));
        float w = text.w() - 12;
        float h = c.paragraphHeight(explanation.headline(), TextStyle.STRONG, w) + 10;
        for (Explanation.Section s : explanation.sections()) {
            h += 18 + c.paragraphHeight(s.text(), TextStyle.BODY, w) + 8;
        }
        // The coach talks to the person who made the move.
        String view = m.side() == record.playerSide() ? null : "Explained from " + record.name(m.side()) + "'s point of view";
        h += view == null ? 0 : 20;
        float alternatives = m.alternatives().size() > 1 && level != CoachLevel.BEGINNER ? 24 + m.alternatives().size() * 24 : 0;
        ui.beginScroll(notes, text, h + alternatives);
        float y = text.y();
        if (view != null) {
            c.text(view, text.x(), y, TextStyle.SMALL, Theme.FAINT);
            y += 20;
        }
        y += c.paragraph(explanation.headline(), text.x(), y, w, TextStyle.STRONG, Theme.TEXT) + 10;
        for (Explanation.Section s : explanation.sections()) {
            c.text(s.title(), text.x(), y, TextStyle.SMALL_STRONG, Theme.ACCENT);
            y += 18;
            y += c.paragraph(s.text(), text.x(), y, w, TextStyle.BODY, Theme.MUTED) + 8;
        }
        if (alternatives > 0) {
            c.text("Candidate moves", text.x(), y, TextStyle.SMALL_STRONG, Theme.ACCENT);
            y += 20;
            for (MoveReview.Alternative a : m.alternatives()) {
                Rect row = new Rect(text.x(), y, w, 23);
                if (lineRow(ui, row, game.positionAt(ply - 1), a.score().format(), a.line(), "alternative" + ply + a.line().get(0))) {
                    explore(ply - 1, a.line(), 1, "Candidate line");
                    ui.endScroll(notes, text);
                    return;
                }
                y += 24;
            }
        }
        ui.endScroll(notes, text);
        if (engine) {
            engineLines(ui, new Rect(r.x(), text.bottom() + 2, r.w(), 80));
        }
        if (buttons > 0) {
            Rect row = r.bottom(32);
            int n = explanation.exercise() != null ? 3 : 2;
            if (ui.button(row.column(0, n, 6), "Best line", "star", Ui.Kind.NORMAL, !m.isBest() && !m.bestLine().isEmpty())) {
                explore(ply - 1, m.bestLine(), 1, "Best line instead of " + m.san());
            } else if (ui.button(row.column(1, n, 6), error ? "Refutation" : "Next moves", "arrow-right", Ui.Kind.NORMAL, !m.reply().isEmpty())) {
                explore(ply, m.reply(), 1, "Best play after " + m.san());
            } else if (n == 3 && ui.button(row.column(2, 3, 6), "Practice", "dumbbell", Ui.Kind.PRIMARY)) {
                startExercise(explanation.exercise());
            }
        }
    }

    /** One engine line; returns true when it was clicked. */
    private static boolean lineRow(Ui ui, Rect r, Position start, String score, List<Integer> line, String key) {
        Canvas c = ui.c;
        if (ui.hover(r)) {
            c.round(r.x() - 4, r.y(), r.w() + 8, r.h(), 5, Theme.RAISED);
        }
        c.round(r.x(), r.y() + 3, 46, r.h() - 6, 4, Theme.HOVER);
        c.label(score, r.x(), r.y(), 46, r.h(), TextStyle.SMALL_STRONG, Theme.TEXT, Align.CENTER);
        c.label(Lines.format(start, line, 12), r.x() + 54, r.y(), r.w() - 54, r.h(), TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        return ui.click(key, r);
    }

    private void engineLines(Ui ui, Rect r) {
        Canvas c = ui.c;
        SearchResult s = live.result();
        c.separator(r.x(), r.y(), r.w(), Theme.BORDER);
        if (s == null || s.lines().isEmpty()) {
            c.label(live.isRunning() ? "The engine is thinking…" : "No legal moves.", r.x(), r.y() + 8, r.w(), 22, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            return;
        }
        Position p = shown.position();
        for (int i = 0; i < Math.min(3, s.lines().size()); i++) {
            SearchResult.Line l = s.lines().get(i);
            if (l.moves().isEmpty() || !p.isLegal(l.firstMove())) {
                continue;
            }
            if (lineRow(ui, new Rect(r.x(), r.y() + 6 + i * 24, r.w(), 23), p, live.white(l.score()).format(), l.moves(), "engine" + i)) {
                extend(l.moves());
                return;
            }
        }
    }

    /** Follows an engine line from the shown position. */
    private void extend(List<Integer> next) {
        if (line == null) {
            explore(ply, next, 1, "Engine line");
            return;
        }
        ChessGame g = LiveAnalysis.prefix(line, cursor);
        for (int m : next) {
            if (!g.play(m, -1)) {
                break;
            }
        }
        line = g;
        cursor++;
    }

    private void lineCard(Ui ui, Rect r) {
        Canvas c = ui.c;
        c.label(lineTitle, r.x(), r.y(), r.w() - 100, 22, TextStyle.HEADING, Theme.TEXT, Align.LEFT);
        SearchResult s = live.result();
        if (s != null) {
            c.label("Depth " + s.depth(), r.x(), r.y(), r.w(), 22, TextStyle.SMALL, Theme.FAINT, Align.RIGHT);
        }
        Rect text = new Rect(r.x(), r.y() + 28, r.w(), r.h() - 28 - 84 - 42);
        StringBuilder b = new StringBuilder();
        Position p = line.positionAt(base);
        for (int i = base; i < line.size(); i++) {
            if (p.sideToMove() == Position.WHITE) {
                b.append(p.fullmoveNumber()).append(". ");
            } else if (i == base) {
                b.append(p.fullmoveNumber()).append("... ");
            }
            // The shown move is marked with brackets.
            b.append(i == cursor - 1 ? "[" + line.plies().get(i).san() + "]" : line.plies().get(i).san()).append(' ');
            p.make(line.plies().get(i).move());
        }
        float h = c.paragraphHeight(b.toString(), TextStyle.BODY, text.w() - 12) + 26;
        ui.beginScroll(notes, text, h);
        float y = text.y() + c.paragraph(b.toString(), text.x(), text.y(), text.w() - 12, TextStyle.BODY, Theme.TEXT) + 6;
        if (s != null) {
            c.label(WinProbability.verdict(WinProbability.of(live.white(s.score()))) + ".", text.x(), y, text.w() - 12, 20, TextStyle.BODY, Theme.MUTED, Align.LEFT);
        } else if (line.positionAt(cursor).isCheckmate()) {
            c.label("Checkmate.", text.x(), y, text.w() - 12, 20, TextStyle.BODY, Theme.MUTED, Align.LEFT);
        }
        ui.endScroll(notes, text);
        engineLines(ui, new Rect(r.x(), text.bottom() + 4, r.w(), 80));
        if (ui.button(r.bottom(32), "Back to the game", "undo-2", Ui.Kind.PRIMARY)) {
            leaveLine();
        }
    }

    // ------------------------------------------------------------ exercise

    private void startExercise(Exercise e) {
        leaveLine();
        playing = false;
        exercise = e;
        exercisePosition = Position.fromFen(e.fen());
        exerciseState = 0;
        exerciseStep = 0;
        notes.offset = 0;
        board.flipped = exercisePosition.sideToMove() == Position.BLACK;
    }

    private void answer(int move) {
        if (exercise.accepted().contains(move) || exercise.solution().get(0) == move) {
            Sessions.moveSound(exercisePosition, move, null);
            Sounds.CORRECT.play();
            exercisePosition.make(move);
            exerciseState = 1;
            exerciseStep = move == exercise.solution().get(0) ? 1 : exercise.solution().size();
        } else {
            Sounds.WRONG.play();
            exerciseState = 2;
        }
    }

    private void exerciseCard(Ui ui, Rect r) {
        Canvas c = ui.c;
        String title = switch (exerciseState) {
            case 1 -> "Correct!";
            case 2 -> "Not quite";
            case 3 -> "The solution";
            default -> "Your turn";
        };
        c.text(title, r.x(), r.y(), TextStyle.HEADING, exerciseState == 1 ? Theme.GREEN : exerciseState == 2 ? Theme.ORANGE : Theme.TEXT);
        String text = switch (exerciseState) {
            case 1, 3 -> "Main line: " + Lines.format(Position.fromFen(exercise.fen()), exercise.solution(), 10) + ". " + exercise.weakness().advice();
            case 2 -> "There is something better. " + exercise.weakness().recognition();
            default -> exercise.prompt();
        };
        c.paragraph(text, r.x(), r.y() + 28, r.w(), TextStyle.BODY, Theme.MUTED);
        Rect row = r.bottom(32);
        if (exerciseState == 2) {
            if (ui.button(row.column(0, 2, 8), "Try again", "rotate-ccw", Ui.Kind.PRIMARY)) {
                exerciseState = 0;
            }
            if (ui.button(row.column(1, 2, 8), "Show the solution", "eye", Ui.Kind.NORMAL)) {
                reveal();
            }
            return;
        }
        if (exerciseState == 0) {
            if (ui.button(row.column(0, 2, 8), "Show the solution", "eye", Ui.Kind.NORMAL)) {
                reveal();
            }
        } else if (ui.button(row.column(0, 2, 8), "Next move", "chevron-right", Ui.Kind.NORMAL, exerciseStep < exercise.solution().size())) {
            int m = exercise.solution().get(exerciseStep++);
            Sessions.moveSound(exercisePosition, m, null);
            exercisePosition.make(m);
        }
        if (ui.button(row.column(1, 2, 8), "Back to the game", "undo-2", exerciseState == 0 ? Ui.Kind.NORMAL : Ui.Kind.PRIMARY)) {
            exercise = null;
            exercisePosition = null;
            board.flipped = record.playerSide() == Position.BLACK;
        }
    }

    private void reveal() {
        exerciseState = 3;
        exercisePosition = Position.fromFen(exercise.fen());
        exercisePosition.make(exercise.solution().get(0));
        exerciseStep = 1;
    }

    // -------------------------------------------------------------- choice

    private void choose(Ui ui, Rect area) {
        ui.title(area, "Game Review", "Every game is analysed for free, as deep and as often as you like.");
        List<GameRecord> games = latest.games(GameFilter.ALL);
        Rect body = area.below(66);
        if (games.isEmpty()) {
            ui.empty(body, "scan-search", "No games yet", "Play a game or import a PGN in the Game Library. Finished games appear here together with their analysis.");
            Rect b = new Rect(body.cx() - 170, body.cy() + 80, 340, 36);
            if (ui.button(b.column(0, 2, 10), "Play a game", "swords", Ui.Kind.PRIMARY)) {
                ChessScreen.show(Section.PLAY);
            }
            if (ui.button(b.column(1, 2, 10), "Game Library", "library", Ui.Kind.NORMAL)) {
                ChessScreen.show(Section.LIBRARY);
            }
            return;
        }
        GameRecord r = latest.render(ui, body, games);
        if (r != null) {
            open(r.id());
        }
    }
}
