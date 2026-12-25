package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.Sessions;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.sound.Sounds;
import dev.ultimatechess.client.ui.BoardView;
import dev.ultimatechess.client.ui.Charts;
import dev.ultimatechess.client.ui.Dialog;
import dev.ultimatechess.client.ui.GameList;
import dev.ultimatechess.client.ui.Navigation;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.coach.CoachAdvisor;
import dev.ultimatechess.core.coach.Lines;
import dev.ultimatechess.core.coach.MoveDescriber;
import dev.ultimatechess.core.engine.EngineService;
import dev.ultimatechess.core.puzzles.Puzzle;
import dev.ultimatechess.core.puzzles.PuzzleAttempt;
import dev.ultimatechess.core.puzzles.PuzzleCollection;
import dev.ultimatechess.core.puzzles.PuzzleGenerator;
import dev.ultimatechess.core.puzzles.PuzzleProfile;
import dev.ultimatechess.core.puzzles.PuzzleThemes;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/** Board and panel for solving puzzles: rated ones, the daily puzzle and exercises from own games. */
final class PuzzleView {
    enum Mode {
        RATED, DAILY, OWN
    }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH);
    private static final int[] SHIFT = {-300, 0, 300};

    private final Mode mode;
    private final BoardView board = new BoardView();
    private final Ui.Scroll scroll = new Ui.Scroll();
    private final Random random = new Random();
    private PuzzleAttempt attempt;
    private Position before;
    private double since;
    private Position wrong;
    private int wrongMove;
    private double wrongUntil;
    private double replyAt;
    private boolean revealing;
    private boolean recorded;
    private int change;
    private int hintStage;
    private int hintMove;
    private int lastMove;
    private boolean failedOnce;

    private int difficulty = 1;
    private Set<String> themes = Set.of();
    private String themeName = "All themes";
    private boolean fresh;
    private EngineService.Job<Puzzle> generating;
    private boolean exhausted;
    private LocalDate day = LocalDate.now();
    private LocalDate today = day;

    PuzzleView(Mode mode) {
        this.mode = mode;
    }

    void train(Set<String> wanted, String name) {
        themes = wanted;
        themeName = name;
        fresh = false;
        next();
    }

    void opened() {
        LocalDate now = LocalDate.now();
        if (!now.equals(today)) {
            today = now;
            if (mode == Mode.DAILY) {
                day = now;
                attempt = null;
            }
        }
        if (mode == Mode.OWN && attempt != null && !recorded && Chess.puzzles().due(today).stream().noneMatch(o -> o.id.equals(attempt.puzzle().id()))) {
            attempt = null;
        }
    }

    private void start(Puzzle p) {
        attempt = p == null ? null : new PuzzleAttempt(p);
        before = p == null || p.setup() == Move.NONE ? null : Position.fromFen(p.fen());
        since = -1;
        wrong = null;
        replyAt = -1;
        revealing = false;
        recorded = false;
        change = 0;
        hintStage = 0;
        hintMove = Move.NONE;
        failedOnce = false;
        lastMove = p == null ? Move.NONE : p.setup();
        scroll.offset = 0;
        board.deselect();
        board.clearDrawings();
        if (p != null) {
            board.flipped = p.side() == Position.BLACK;
        }
    }

    private void next() {
        exhausted = false;
        switch (mode) {
            case RATED -> {
                if (fresh) {
                    generate();
                    return;
                }
                int target = Chess.puzzles().rating().rounded() + SHIFT[difficulty];
                Puzzle p = PuzzleCollection.get().pick(target, themes, Chess.puzzles()::hasSeen, random);
                exhausted = p == null;
                start(p);
            }
            case DAILY -> start(PuzzleCollection.get().daily(day));
            case OWN -> {
                List<PuzzleProfile.OwnPuzzle> due = Chess.puzzles().due(today);
                start(due.isEmpty() ? null : due.get(0).toPuzzle());
            }
        }
    }

    /** Lets the engine create a puzzle nobody has seen before. */
    private void generate() {
        attempt = null;
        if (generating != null) {
            return;
        }
        EngineService.Job<?>[] own = new EngineService.Job<?>[1];
        generating = Chess.analysis().submit(e -> PuzzleGenerator.generate(e, random, 40, () -> own[0] != null && own[0].isCancelled()));
        own[0] = generating;
        generating.future().whenComplete((p, error) -> Chess.onClient(() -> {
            boolean wanted = generating != null && !generating.isCancelled();
            generating = null;
            if (wanted && p != null && fresh) {
                start(p);
            }
        }));
    }

    private void cancelGenerating() {
        if (generating != null) {
            generating.cancel();
            generating = null;
        }
    }

    // --------------------------------------------------------------- frame

    void render(Ui ui, Rect area) {
        if (attempt == null && !exhausted && generating == null && !(mode == Mode.OWN && Chess.puzzles().due(today).isEmpty())) {
            next();
        }
        float size = BoardView.fit(ui, Math.min(area.h(), area.w() - 390));
        Rect b = new Rect(area.x(), area.y(), size, size);
        advance(ui);
        BoardView.Options o = new BoardView.Options();
        Position shown = attempt == null ? new dev.ultimatechess.core.chess.ChessGame().position() : attempt.position();
        if (attempt != null) {
            boolean intro = before != null;
            boolean turn = !intro && wrong == null && !revealing && attempt.isPlayersTurn();
            int side = shown.sideToMove();
            o.movable(turn && side == Position.WHITE, turn && side == Position.BLACK);
            o.last(intro ? Move.NONE : wrong != null ? wrongMove : lastMove);
            if (hintStage > 0 && hintMove != Move.NONE && turn) {
                o.hint = Move.from(hintMove);
                if (hintStage > 1) {
                    o.arrow(hintMove, BoardView.BEST_ARROW);
                }
            }
            shown = intro ? before : wrong != null ? wrong : shown;
        }
        int move = board.render(ui, b, shown, o);
        if (move != Move.NONE && attempt != null) {
            play(ui, move);
        }
        Rect side = new Rect(b.right() + 20, area.y(), area.right() - b.right() - 20, size);
        ui.panel(side);
        panel(ui, side.inset(18, 16));
    }

    /** Timed steps: the opponent's first move, replies and the shown solution. */
    private void advance(Ui ui) {
        double now = ui.time();
        if (attempt == null) {
            return;
        }
        if (since < 0) {
            since = now;
        }
        if (before != null && now - since > 0.7) {
            Sessions.moveSound(before, attempt.puzzle().setup(), null);
            before = null;
        }
        if (wrong != null && now > wrongUntil) {
            wrong = null;
        }
        if (replyAt >= 0 && now >= replyAt) {
            replyAt = -1;
            Position p = attempt.position().copy();
            int move = revealing ? attempt.reveal() : attempt.reply();
            if (move != Move.NONE) {
                Sessions.moveSound(p, move, null);
                lastMove = move;
            }
            if (revealing && !attempt.isSolved()) {
                replyAt = now + 0.85;
            } else {
                if (attempt.isSolved()) {
                    finish();
                }
                revealing = false;
            }
        }
    }

    private void play(Ui ui, int move) {
        Position p = attempt.position().copy();
        PuzzleAttempt.Step step = attempt.play(move);
        hintStage = 0;
        hintMove = Move.NONE;
        Sessions.moveSound(p, move, null);
        if (step == PuzzleAttempt.Step.WRONG) {
            Sounds.WRONG.play();
            p.make(move);
            wrong = p;
            wrongMove = move;
            wrongUntil = ui.time() + 0.7;
            failedOnce = true;
            record(false);
            return;
        }
        lastMove = move;
        if (step == PuzzleAttempt.Step.SOLVED) {
            finish();
        } else {
            replyAt = ui.time() + 0.45;
        }
    }

    private void finish() {
        if (!attempt.isRevealed()) {
            Sounds.CORRECT.play();
        }
        record(attempt.isClean());
    }

    /** The first result counts, no matter what happens afterwards. */
    private void record(boolean clean) {
        if (recorded) {
            return;
        }
        recorded = true;
        PuzzleProfile p = Chess.puzzles();
        Puzzle z = attempt.puzzle();
        switch (mode) {
            case RATED -> change = p.record(z, clean, System.currentTimeMillis());
            case DAILY -> {
                if (clean || attempt.isSolved()) {
                    p.markDailySolved(day);
                } else {
                    // A later correct solution still counts for the daily streak.
                    recorded = false;
                    return;
                }
            }
            case OWN -> p.recordOwn(z.id(), clean, today);
        }
        Chess.savePuzzles();
    }

    // --------------------------------------------------------------- panel

    private void panel(Ui ui, Rect r) {
        switch (mode) {
            case RATED -> rated(ui, r);
            case DAILY -> daily(ui, r);
            case OWN -> own(ui, r);
        }
    }

    private void rated(Ui ui, Rect r) {
        Canvas c = ui.c;
        PuzzleProfile p = Chess.puzzles();
        c.label("Puzzle rating", r.x(), r.y(), 140, 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        String rating = String.valueOf(p.rating().rounded());
        c.text(rating, r.x(), r.y() + 18, TextStyle.DISPLAY, Theme.TEXT);
        if (change != 0) {
            c.text(String.format(Locale.ROOT, "%+d", change), r.x() + c.width(rating, TextStyle.DISPLAY) + 10, r.y() + 30, TextStyle.HEADING, change > 0 ? Theme.GREEN : Theme.RED);
        }
        String[][] facts = {{"Streak", p.streak() + " (best " + p.bestStreak() + ")"}, {"Highest", String.valueOf(p.highest())}, {"Solved", p.solvedCount() + " of " + p.history().size()}};
        for (int i = 0; i < 3; i++) {
            c.label(facts[i][0], r.right() - 170, r.y() + i * 19, 60, 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            c.label(facts[i][1], r.right() - 110, r.y() + i * 19, 110, 18, TextStyle.SMALL_STRONG, Theme.TEXT, Align.RIGHT);
        }
        c.separator(r.x(), r.y() + 68, r.w(), Theme.BORDER);
        Rect set = r.below(80);
        int d = ui.segmented(set.top(32), difficulty, "Easier", "Your level", "Harder");
        Rect row = set.below(40).top(34);
        if (ui.button(row.left(r.w() - 150), themeName, "target", Ui.Kind.NORMAL)) {
            ui.open(new ThemeDialog());
        }
        boolean f = ui.toggle(new Rect(row.right() - 138, row.y(), 138, 34), "Generated", fresh);
        ui.tooltip(new Rect(row.right() - 138, row.y(), 138, 34), "Lets the engine create brand-new puzzles on your computer, without end. Each one takes a moment.");
        if (d != difficulty || f != fresh) {
            difficulty = d;
            fresh = f;
            if (!fresh) {
                cancelGenerating();
            }
            if (attempt == null || recorded || !failedOnce) {
                attempt = null;
                exhausted = false;
            }
        }
        Rect body = r.below(168);
        if (generating != null) {
            ui.spinner(body.cx(), body.y() + 60, 16, Theme.ACCENT);
            c.label("The engine is looking for a new puzzle…", body.x(), body.y() + 90, body.w(), 22, TextStyle.BODY, Theme.MUTED, Align.CENTER);
            return;
        }
        if (exhausted) {
            c.paragraph("You have solved every puzzle of this kind. Choose another theme, turn on generated puzzles, or start the collection again.", body.x(), body.y(), body.w(), TextStyle.BODY, Theme.MUTED);
            if (ui.button(body.bottom(38), "Start again", "rotate-ccw", Ui.Kind.PRIMARY)) {
                Chess.puzzles().resetSeen();
                Chess.savePuzzles();
                exhausted = false;
            }
            return;
        }
        task(ui, body, "Next puzzle");
    }

    private void daily(Ui ui, Rect r) {
        Canvas c = ui.c;
        PuzzleProfile p = Chess.puzzles();
        c.text("Daily puzzle", r.x(), r.y(), TextStyle.HEADING, Theme.TEXT);
        c.label(DAY.format(day), r.x(), r.y() + 24, r.w() - 70, 20, TextStyle.BODY, Theme.MUTED, Align.LEFT);
        Rect nav = new Rect(r.right() - 64, r.y() + 4, 64, 30);
        if (ui.iconButton(nav.column(0, 2, 4), "chevron-left", "The day before")) {
            day = day.minusDays(1);
            attempt = null;
        }
        if (ui.iconButton(nav.column(1, 2, 4), "chevron-right", "The next day", false, day.isBefore(today))) {
            day = day.plusDays(1);
            attempt = null;
        }
        float w = (r.w() - 6 * 6) / 7;
        for (int i = 0; i < 7; i++) {
            LocalDate d = today.minusDays(6 - i);
            Rect box = new Rect(r.x() + i * (w + 6), r.y() + 58, w, 44);
            boolean done = p.isDailySolved(d);
            if (ui.card(box, d.equals(day), "day" + d)) {
                day = d;
                attempt = null;
            }
            c.label(d.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH), box.x(), box.y() + 5, box.w(), 14, TextStyle.CAPTION, Theme.FAINT, Align.CENTER);
            if (done) {
                c.icon("check", box.cx(), box.y() + 30, 16, Theme.GREEN);
            } else {
                c.label(String.valueOf(d.getDayOfMonth()), box.x(), box.y() + 20, box.w(), 20, TextStyle.STRONG, Theme.MUTED, Align.CENTER);
            }
        }
        int streak = p.dailyStreak(today);
        c.icon("flame", r.x() + 8, r.y() + 124, 16, streak > 0 ? Theme.ORANGE : Theme.FAINT);
        c.label(streak == 0 ? "Solve today's puzzle to start a streak." : streak == 1 ? "One day in a row" : streak + " days in a row", r.x() + 22, r.y() + 114, r.w() - 22, 20, TextStyle.BODY, Theme.MUTED, Align.LEFT);
        if (attempt != null) {
            task(ui, r.below(152), null);
        }
    }

    private void own(Ui ui, Rect r) {
        Canvas c = ui.c;
        PuzzleProfile p = Chess.puzzles();
        List<PuzzleProfile.OwnPuzzle> due = p.due(today);
        long mastered = p.own().stream().filter(PuzzleProfile.OwnPuzzle::isMastered).count();
        c.text("Learn from your own games", r.x(), r.y(), TextStyle.HEADING, Theme.TEXT);
        c.label(due.size() + " due today · " + p.own().size() + " collected · " + mastered + " mastered", r.x(), r.y() + 24, r.w(), 20, TextStyle.BODY, Theme.MUTED, Align.LEFT);
        c.separator(r.x(), r.y() + 54, r.w(), Theme.BORDER);
        Rect body = r.below(66);
        if (attempt == null) {
            c.paragraph(p.own().isEmpty() ? "When a finished game is analysed, your mistakes become exercises here. Solved ones come back after 1, 3, 7, 21 and 60 days until you know them by heart."
                    : "Nothing is due today. Solved exercises come back later, wrong ones the same day.", body.x(), body.y(), body.w(), TextStyle.BODY, Theme.MUTED);
            float y = body.y() + 84;
            for (PuzzleProfile.OwnPuzzle o : p.own().stream().filter(o -> !o.isMastered()).sorted((a, b) -> Long.compare(a.dueDay, b.dueDay)).limit(8).toList()) {
                c.label(o.weakness == null ? "Exercise" : o.weakness.title(), body.x(), y, body.w() * 0.6f, 22, TextStyle.BODY, Theme.TEXT, Align.LEFT);
                long days = o.dueDay - today.toEpochDay();
                c.label(days <= 0 ? "today" : days == 1 ? "tomorrow" : "in " + days + " days", body.x(), y, body.w(), 22, TextStyle.SMALL, Theme.MUTED, Align.RIGHT);
                y += 24;
            }
            return;
        }
        PuzzleProfile.OwnPuzzle o = p.own().stream().filter(x -> x.id.equals(attempt.puzzle().id())).findFirst().orElse(null);
        if (o != null) {
            c.label("From your game against " + o.opponent, body.x(), body.y(), body.w() - 90, 20, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
            if (Chess.library().get(o.gameId) != null && ui.button(new Rect(body.right() - 84, body.y() - 4, 84, 26), "Open", "scan-search", Ui.Kind.GHOST)) {
                Navigation.review(o.gameId);
                return;
            }
        }
        task(ui, body.below(28), due.size() > 1 || !recorded ? "Next exercise" : "Done");
    }

    /** What to do, feedback and buttons. */
    private void task(Ui ui, Rect r, String nextLabel) {
        Canvas c = ui.c;
        if (attempt == null) {
            return;
        }
        Puzzle p = attempt.puzzle();
        boolean done = attempt.isSolved();
        int side = p.side();
        c.round(r.x(), r.y(), 40, 40, 8, side == Position.WHITE ? 0xFFEDE8DC : 0xFF3A3632);
        c.piece(Chess.settings().pieceArt, Position.piece(side, Position.KING), r.x() + 4, r.y() + 4, 32, 1);
        String title;
        String sub;
        int color = Theme.TEXT;
        if (done && attempt.isRevealed()) {
            title = "That was the solution";
            sub = "Look at it again, then try the next one.";
        } else if (done) {
            title = attempt.isClean() ? "Solved!" : "Solved in the end";
            sub = attempt.isClean() ? "Well done." : "It counts as a miss, but you found it.";
            color = Theme.GREEN;
        } else if (wrong != null || failedOnce && attempt.mistakes() > 0 && attempt.isPlayersTurn() && lastMove == p.setup()) {
            title = "That is not it";
            sub = "Try again, or look at the solution.";
            color = Theme.ORANGE;
        } else {
            title = San.sideName(side) + " to move";
            sub = p.note() != null && !p.note().isBlank() ? p.note() : lastMove != p.setup() ? "Good. Keep going!" : "Find the best move.";
        }
        c.text(title, r.x() + 52, r.y() + 2, TextStyle.HEADING, color);
        float h = c.paragraph(sub, r.x() + 52, r.y() + 23, r.w() - 52, TextStyle.BODY, Theme.MUTED);
        Rect text = new Rect(r.x(), r.y() + Math.max(52, 30 + h), r.w(), r.h() - Math.max(52, 30 + h) - 88);
        if (done) {
            Position start = p.start();
            String first = San.format(start, p.solution().get(0));
            String idea = first + " " + MoveDescriber.describe(start, p.solution().get(0)) + ".";
            String line = "Solution: " + Lines.format(start, p.solution(), 14);
            float ih = c.paragraphHeight(idea, TextStyle.BODY, text.w() - 12);
            float lh = c.paragraphHeight(line, TextStyle.BODY, text.w() - 12);
            List<String> tags = new ArrayList<>();
            if (p.rating() > 0) {
                tags.add("Rated " + p.rating());
            }
            p.themes().forEach(t -> tags.add(PuzzleThemes.name(t)));
            ui.beginScroll(scroll, text, ih + lh + 16 + tags.size() * 13 + 40);
            c.paragraph(idea, text.x(), text.y(), text.w() - 12, TextStyle.BODY, Theme.TEXT);
            c.paragraph(line, text.x(), text.y() + ih + 6, text.w() - 12, TextStyle.BODY, Theme.MUTED);
            float x = text.x();
            float y = text.y() + ih + lh + 26;
            for (String t : tags) {
                float w = c.width(t, TextStyle.CAPTION) + 14;
                if (x + w > text.right() - 12) {
                    x = text.x();
                    y += 24;
                }
                x += ui.badge(x, y, t, Theme.MUTED) + 6;
            }
            ui.endScroll(scroll, text);
        }
        Rect row = r.bottom(78).top(34);
        Rect last = r.bottom(38);
        if (!done) {
            boolean can = attempt.isPlayersTurn() && wrong == null && !revealing && before == null;
            if (ui.button(row.column(0, 2, 8), hintStage == 0 ? "Hint" : "Show the move", "lightbulb", Ui.Kind.NORMAL, can && hintStage < 2)) {
                hintMove = hintStage == 0 ? attempt.hint() : hintMove;
                hintStage++;
            }
            if (ui.button(row.column(1, 2, 8), "Solution", "eye", Ui.Kind.NORMAL, can)) {
                revealing = true;
                replyAt = ui.time();
            }
        } else if (ui.button(row, "Analyse the position", "cpu", Ui.Kind.NORMAL)) {
            Navigation.ask(p.start().toFen());
        }
        if (nextLabel != null && ui.button(last, nextLabel, "arrow-right", Ui.Kind.PRIMARY, recorded && (done || failedOnce) && !revealing)) {
            attempt = null;
            exhausted = false;
        }
    }

    /** Choice of tactical motifs. */
    private final class ThemeDialog extends Dialog {
        private final Map<String, Integer> counts = new HashMap<>();
        private final Ui.Scroll pos = new Ui.Scroll();

        ThemeDialog() {
            super("Puzzle themes", 720, 560);
            PuzzleThemes.GROUPS.values().forEach(g -> g.forEach(t -> counts.put(t, PuzzleCollection.get().count(t))));
        }

        @Override
        protected void content(Ui ui, Rect r) {
            Rect top = r.top(36);
            if (ui.button(top.column(0, 2, 10), "All themes", "layout-grid", themes.isEmpty() ? Ui.Kind.PRIMARY : Ui.Kind.NORMAL)) {
                choose(ui, Set.of(), "All themes");
            }
            List<String> weak = CoachAdvisor.trainingThemes(Chess.coach());
            if (ui.button(top.column(1, 2, 10), "My weaknesses", "brain", Ui.Kind.NORMAL, !weak.isEmpty())) {
                choose(ui, new TreeSet<>(weak), "My weaknesses");
            }
            Rect view = r.below(48);
            float h = 0;
            for (List<String> g : PuzzleThemes.GROUPS.values()) {
                h += 30 + (g.size() + 3) / 4 * 38 + 10;
            }
            ui.beginScroll(pos, view, h);
            float y = view.y();
            for (Map.Entry<String, List<String>> g : PuzzleThemes.GROUPS.entrySet()) {
                ui.c.text(g.getKey(), view.x(), y + 4, TextStyle.STRONG, Theme.ACCENT);
                y += 30;
                int i = 0;
                for (String t : g.getValue()) {
                    Rect cell = new Rect(view.x(), y + i / 4 * 38, view.w() - 14, 32).column(i % 4, 4, 8);
                    int n = counts.get(t);
                    if (ui.button(cell, PuzzleThemes.name(t), null, themes.equals(Set.of(t)) ? Ui.Kind.PRIMARY : Ui.Kind.NORMAL, n > 0)) {
                        choose(ui, Set.of(t), PuzzleThemes.name(t));
                    }
                    ui.tooltip(cell, n + " puzzles");
                    i++;
                }
                y += (g.getValue().size() + 3) / 4 * 38 + 10;
            }
            ui.endScroll(pos, view);
        }

        private void choose(Ui ui, Set<String> set, String name) {
            ui.close(this);
            train(set, name);
        }
    }

    /** Rating history for the statistics page. */
    static void history(Ui ui, Rect r) {
        List<PuzzleProfile.Entry> h = Chess.puzzles().history();
        if (h.isEmpty()) {
            ui.empty(r, "puzzle", "No puzzles yet", "Your puzzle rating appears here after the first puzzle.");
            return;
        }
        List<PuzzleProfile.Entry> last = h.subList(Math.max(0, h.size() - 200), h.size());
        double[] v = last.stream().mapToDouble(PuzzleProfile.Entry::ratingAfter).toArray();
        Charts.line(ui, r, v, 200, 0, 4000, x -> String.valueOf(Math.round(x)), i -> last.get(i).ratingAfter() + " · " + (last.get(i).clean() ? "solved" : "missed") + " a " + last.get(i).puzzleRating()
                + "\n" + GameList.date(last.get(i).time()), GameList.date(last.get(0).time()), "now");
    }
}
