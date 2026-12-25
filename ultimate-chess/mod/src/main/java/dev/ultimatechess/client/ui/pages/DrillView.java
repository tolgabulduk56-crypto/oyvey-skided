package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.LiveAnalysis;
import dev.ultimatechess.client.game.Sessions;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.sound.Sounds;
import dev.ultimatechess.client.ui.BoardView;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.engine.EngineService;
import dev.ultimatechess.core.engine.SearchRequest;
import dev.ultimatechess.core.engine.SearchResult;
import dev.ultimatechess.core.training.Drill;
import dev.ultimatechess.core.training.DrillSession;

/** Checkmates and endgames that are played out against the engine at full strength. */
final class DrillView {
    /** Depth that has to confirm that a position is no longer good enough. */
    private static final int PROOF_DEPTH = 30;
    private final BoardView board = new BoardView();
    private final Ui.Scroll scroll = new Ui.Scroll();
    private DrillSession session;
    private EngineService.Job<SearchResult> job;
    private boolean hint;
    private int hintMove;

    private void start(Drill d) {
        cancel();
        session = new DrillSession(d);
        hint = false;
        hintMove = Move.NONE;
        board.deselect();
        board.flipped = d.side() == Position.BLACK;
    }

    private void cancel() {
        if (job != null) {
            job.cancel();
            job = null;
        }
    }

    void render(Ui ui, Rect area) {
        if (session == null) {
            choose(ui, area);
            return;
        }
        Canvas c = ui.c;
        Drill d = session.drill();
        ChessGame g = session.game();
        float size = BoardView.fit(ui, Math.min(area.h(), area.w() - 390));
        Rect b = new Rect(area.x(), area.y(), size, size);
        boolean turn = session.status() == DrillSession.Status.RUNNING && job == null && g.sideToMove() == d.side();
        BoardView.Options o = new BoardView.Options().last(g.lastMove()).movable(turn && d.side() == Position.WHITE, turn && d.side() == Position.BLACK);
        if (hintMove != Move.NONE && turn) {
            o.arrow(hintMove, BoardView.BEST_ARROW);
        }
        int move = board.render(ui, b, g.position(), o);
        if (move != Move.NONE) {
            hintMove = Move.NONE;
            Sessions.moveSound(g.position().copy(), move, null);
            g.play(move, -1);
            answer();
        }
        Rect side = new Rect(b.right() + 20, area.y(), area.right() - b.right() - 20, size);
        ui.panel(side);
        Rect r = side.inset(18, 16);
        if (ui.iconButton(new Rect(r.x() - 6, r.y() - 3, 28, 28), "arrow-left", "All exercises")) {
            cancel();
            session = null;
            return;
        }
        c.label(d.title(), r.x() + 30, r.y() - 2, r.w() - 30, 26, TextStyle.HEADING, Theme.TEXT, Align.LEFT);
        String goal = d.goal() == Drill.Goal.DRAW ? "Hold out for " + d.maxMoves() + " moves" : d.goal().label() + " within " + d.maxMoves() + " moves";
        c.label(goal, r.x(), r.y() + 32, r.w(), 20, TextStyle.BODY, Theme.MUTED, Align.LEFT);
        ui.progress(new Rect(r.x(), r.y() + 58, r.w(), 6), (float) session.movesPlayed() / d.maxMoves(), Theme.ACCENT);
        c.label("Move " + session.movesPlayed() + " of " + d.maxMoves(), r.x(), r.y() + 68, r.w(), 18, TextStyle.SMALL, Theme.FAINT, Align.LEFT);
        float y = r.y() + 100;
        c.text("The idea", r.x(), y, TextStyle.STRONG, Theme.ACCENT);
        y += 22 + c.paragraph(d.lesson(), r.x(), y + 22, r.w(), TextStyle.BODY, Theme.TEXT) + 12;
        if (hint) {
            c.text("Hint", r.x(), y, TextStyle.STRONG, Theme.ACCENT);
            y += 22 + c.paragraph(d.hint(), r.x(), y + 22, r.w(), TextStyle.BODY, Theme.TEXT) + 12;
        }
        if (session.status() != DrillSession.Status.RUNNING) {
            boolean ok = session.status() == DrillSession.Status.SUCCESS;
            c.icon(ok ? "circle-check" : "circle-x", r.x() + 12, y + 14, 24, ok ? Theme.GREEN : Theme.RED);
            c.paragraph(session.message(), r.x() + 34, y + 4, r.w() - 34, TextStyle.STRONG, Theme.TEXT);
        } else if (job != null) {
            c.label("The engine is thinking…", r.x(), y, r.w(), 20, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        }
        Rect row = r.bottom(78).top(34);
        if (ui.button(row.column(0, 2, 8), hint ? "Show a move" : "Hint", "lightbulb", Ui.Kind.NORMAL, turn && hintMove == Move.NONE)) {
            if (hint) {
                show();
            }
            hint = true;
        }
        if (ui.button(row.column(1, 2, 8), "Start again", "rotate-ccw", Ui.Kind.NORMAL)) {
            start(d);
        }
        int at = Drill.ALL.indexOf(d);
        if (ui.button(r.bottom(38), "Next exercise", "arrow-right", session.status() == DrillSession.Status.SUCCESS ? Ui.Kind.PRIMARY : Ui.Kind.NORMAL)) {
            start(Drill.ALL.get((at + 1) % Drill.ALL.size()));
        }
    }

    /** The engine replies, and the drill checks whether the goal is still within reach. */
    private void answer() {
        DrillSession s = session;
        if (s.game().isOver()) {
            judged(s, null);
            return;
        }
        search(s, 18, 700);
    }

    private void search(DrillSession s, int depth, long millis) {
        job = Chess.engine().search(SearchRequest.of(LiveAnalysis.prefix(s.game(), s.game().size()), depth, millis, 1), null);
        job.future().whenComplete((r, error) -> Chess.onClient(() -> {
            if (s != session) {
                return;
            }
            job = null;
            if (r == null || r.bestMove() == Move.NONE) {
                return;
            }
            if (depth < PROOF_DEPTH && s.wouldFail(r.score().negate())) {
                search(s, PROOF_DEPTH, 3000);
                return;
            }
            Position before = s.game().position().copy();
            s.game().play(r.bestMove(), -1);
            Sessions.moveSound(before, r.bestMove(), null);
            judged(s, r);
        }));
    }

    private static void judged(DrillSession s, SearchResult r) {
        DrillSession.Status st = s.judge(r == null ? null : r.score().negate());
        if (st == DrillSession.Status.SUCCESS) {
            Sounds.WIN.play(0.8f, 1);
            Chess.puzzles().recordDrill(s.drill().id(), s.movesPlayed());
            Chess.savePuzzles();
        } else if (st == DrillSession.Status.FAILED) {
            Sounds.WRONG.play();
        }
    }

    private void show() {
        DrillSession s = session;
        int size = s.game().size();
        Chess.engine().search(SearchRequest.of(LiveAnalysis.prefix(s.game(), size), 20, 1000, 1), null).future().thenAccept(r -> Chess.onClient(() -> {
            if (s == session && s.game().size() == size && r != null) {
                hintMove = r.bestMove();
            }
        }));
    }

    // ------------------------------------------------------------- choice

    private void choose(Ui ui, Rect area) {
        Canvas c = ui.c;
        c.label(Chess.puzzles().drillsSolved() + " of " + Drill.ALL.size() + " exercises mastered. The engine defends as well as it can, so only correct technique works.", area.x(), area.y(), area.w(), 22, TextStyle.BODY, Theme.MUTED, Align.LEFT);
        Rect view = area.below(34);
        float card = 172;
        int columns = 3;
        float h = 0;
        for (Drill.Category k : Drill.Category.values()) {
            long n = Drill.ALL.stream().filter(d -> d.category() == k).count();
            h += 34 + (float) Math.ceil(n / (double) columns) * (card + 12);
        }
        ui.beginScroll(scroll, view, h);
        float y = view.y();
        for (Drill.Category k : Drill.Category.values()) {
            c.text(k.label(), view.x(), y + 4, TextStyle.HEADING, Theme.TEXT);
            y += 34;
            int i = 0;
            for (Drill d : Drill.ALL) {
                if (d.category() != k) {
                    continue;
                }
                Rect r = new Rect(view.x(), y + i / columns * (card + 12), view.w() - 14, card).column(i % columns, columns, 12);
                i++;
                if (!c.isVisible(r.x(), r.y(), r.w(), r.h())) {
                    continue;
                }
                if (ui.card(r, false, d)) {
                    start(d);
                }
                Rect in = r.inset(12);
                BoardView.thumbnail(ui, in.left(in.h()), Position.fromFen(d.fen()), d.side() == Position.BLACK, Move.NONE);
                Rect t = in.after(in.h() + 12);
                float th = c.paragraph(d.title(), t.x(), t.y() + 2, t.w(), TextStyle.STRONG, Theme.TEXT);
                c.paragraph(d.goal().label(), t.x(), t.y() + th + 6, t.w(), TextStyle.SMALL, Theme.MUTED);
                int best = Chess.puzzles().drillBest(d.id());
                if (best > 0) {
                    c.icon("circle-check", t.x() + 8, t.bottom() - 10, 16, Theme.GREEN);
                    c.label(d.goal() == Drill.Goal.DRAW ? "Held" : best + (best == 1 ? " move" : " moves"), t.x() + 22, t.bottom() - 20, t.w() - 22, 20, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
                }
            }
            y += (float) Math.ceil(i / (double) columns) * (card + 12);
        }
        ui.endScroll(scroll, view);
    }
}
