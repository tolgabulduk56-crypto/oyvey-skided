package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.LiveAnalysis;
import dev.ultimatechess.client.game.Sessions;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.BoardView;
import dev.ultimatechess.client.ui.Charts;
import dev.ultimatechess.client.ui.MoveList;
import dev.ultimatechess.client.ui.Navigation;
import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.TextField;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.library.GameFilter;
import dev.ultimatechess.core.library.GameRecord;
import dev.ultimatechess.core.opening.OpeningBook;
import dev.ultimatechess.core.opening.PersonalBook;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import org.lwjgl.glfw.GLFW;

/** Browses openings with their names, usual continuations and results. */
public final class ExplorerPage extends Page {
    private final BoardView board = new BoardView();
    private final MoveList moves = new MoveList();
    private final Ui.Scroll scroll = new Ui.Scroll();
    private final Ui.Scroll results = new Ui.Scroll();
    private final TextField search = new TextField(60);
    private ChessGame game = new ChessGame();
    private int ply;
    private int tab;
    private String searched = "";
    private List<OpeningBook.Opening> found = List.of();

    private String shownFen;
    private OpeningBook.Opening name;
    private List<OpeningBook.Continuation> next = List.of();
    private OpeningBook.Stats total = OpeningBook.Stats.EMPTY;

    private volatile PersonalBook personal;
    private int personalRevision = -1;

    /** Shows the position after the moves of a game. */
    public void show(ChessGame g) {
        game = LiveAnalysis.prefix(g, g.size());
        ply = game.size();
        search.set("");
        found = List.of();
    }

    @Override
    public void opened() {
        int revision = Chess.library().revision();
        if (revision != personalRevision) {
            personalRevision = revision;
            List<GameRecord> all = Chess.library().find(GameFilter.ALL);
            CompletableFuture.supplyAsync(() -> PersonalBook.of(all)).thenAccept(b -> personal = b);
        }
    }

    private void refresh(Position p) {
        String fen = p.toFen();
        if (fen.equals(shownFen)) {
            return;
        }
        shownFen = fen;
        OpeningBook book = OpeningBook.get();
        name = book.classify(game, ply);
        next = book.continuations(p);
        int w = 0;
        int d = 0;
        int b = 0;
        for (OpeningBook.Continuation c : next) {
            w += c.masters().whiteWins();
            d += c.masters().draws();
            b += c.masters().blackWins();
        }
        total = new OpeningBook.Stats(w, d, b);
        scroll.offset = 0;
    }

    private void play(int move) {
        Sessions.moveSound(game.positionAt(ply), move, null);
        if (ply < game.size() && game.plies().get(ply).move() == move) {
            ply++;
            return;
        }
        game = LiveAnalysis.prefix(game, ply);
        game.play(move, -1);
        ply = game.size();
    }

    @Override
    public void render(Ui ui, Rect area) {
        Canvas c = ui.c;
        Position p = game.positionAt(ply);
        refresh(p);
        float size = BoardView.fit(ui, Math.min(area.h(), area.w() - 420));
        Rect b = new Rect(area.x(), area.y() + (area.h() - size) / 2, size, size);
        BoardView.Options o = new BoardView.Options().last(ply == 0 ? Move.NONE : game.plies().get(ply - 1).move()).movable(true, true);
        int move = board.render(ui, b, p, o);
        if (move != Move.NONE) {
            play(move);
        }
        Rect side = new Rect(b.right() + 20, b.y(), area.right() - b.right() - 20, size);
        ui.panel(side);
        Rect r = side.inset(16, 14);
        ui.textField(search, r.top(34), "Search openings by name or ECO code", "search");
        if (!search.text().equals(searched)) {
            searched = search.text();
            found = searched.isBlank() ? List.of() : OpeningBook.get().search(searched, 60);
            results.offset = 0;
        }
        if (!searched.isBlank()) {
            results(ui, r.below(44));
            return;
        }
        c.label(name == null ? "Starting position" : name.name(), r.x(), r.y() + 44, r.w(), 22, TextStyle.HEADING, Theme.TEXT, Align.LEFT);
        c.label(name == null ? OpeningBook.get().all().size() + " named openings" : name.eco() + (name.line().size() < ply ? " · left the named line at move " + (name.line().size() / 2 + 1) : ""),
                r.x(), r.y() + 66, r.w(), 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        tab = ui.tabs(r.below(88).top(30), tab, "Master games", "Your games");
        float moveList = 96;
        Rect table = new Rect(r.x(), r.y() + 126, r.w(), r.h() - 126 - moveList - 92);
        if (tab == 0) {
            masters(ui, table, p);
        } else {
            personal(ui, table, p);
        }
        int clicked = moves.render(ui, new Rect(r.x() - 6, r.bottom() - moveList - 82, r.w() + 12, moveList), game, ply, null);
        if (clicked >= 0) {
            ply = clicked;
        }
        Rect nav = r.bottom(74).top(30);
        String[] icons = {"chevrons-left", "chevron-left", "chevron-right", "chevrons-right", "flip-vertical-2"};
        String[] tips = {"Starting position", "Back (Left)", "Forward (Right)", "Last move", "Turn the board (F)"};
        for (int i = 0; i < 5; i++) {
            if (ui.iconButton(nav.column(i, 5, 6), icons[i], tips[i])) {
                switch (i) {
                    case 0 -> ply = 0;
                    case 1 -> ply = Math.max(0, ply - 1);
                    case 2 -> ply = Math.min(game.size(), ply + 1);
                    case 3 -> ply = game.size();
                    default -> board.flipped = !board.flipped;
                }
            }
        }
        Rect row = r.bottom(36);
        if (ui.button(row.column(0, 2, 8), "Train this line", "dumbbell", Ui.Kind.PRIMARY, name != null)) {
            Navigation.train(name, board.flipped ? Position.BLACK : Position.WHITE);
        }
        if (ui.button(row.column(1, 2, 8), "Play from here", "crown", Ui.Kind.NORMAL, p.hasLegalMoves())) {
            Navigation.champions(p.toFen());
        }
        if (ui.keyPressed(GLFW.GLFW_KEY_LEFT)) {
            ply = Math.max(0, ply - 1);
        }
        if (ui.keyPressed(GLFW.GLFW_KEY_RIGHT)) {
            ply = Math.min(game.size(), ply + 1);
        }
        if (ui.keyPressed(GLFW.GLFW_KEY_F)) {
            board.flipped = !board.flipped;
        }
    }

    private void results(Ui ui, Rect r) {
        if (found.isEmpty()) {
            ui.empty(r, "search", "Nothing found", "Try another spelling, for example \"Caro-Kann\" or \"B12\".");
            return;
        }
        Canvas c = ui.c;
        ui.beginScroll(results, r, found.size() * 48);
        for (int i = 0; i < found.size(); i++) {
            OpeningBook.Opening o = found.get(i);
            Rect row = new Rect(r.x(), r.y() + i * 48, r.w() - 12, 44);
            if (!c.isVisible(row.x(), row.y(), row.w(), row.h())) {
                continue;
            }
            if (ui.card(row, false, "found" + i + o.name())) {
                ChessGame g = new ChessGame();
                for (String san : o.line()) {
                    g.play(San.parse(g.position(), san), -1);
                }
                show(g);
            }
            c.label(o.name(), row.x() + 12, row.y() + 5, row.w() - 20, 18, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
            c.label(o.eco() + "  " + OpeningView.line(o), row.x() + 12, row.y() + 23, row.w() - 20, 16, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        }
        ui.endScroll(results, r);
    }

    private void masters(Ui ui, Rect r, Position p) {
        Canvas c = ui.c;
        if (next.isEmpty()) {
            c.paragraph(p.hasLegalMoves() ? "This position is not in the book any more. Step back, or let the coach explain it." : "The game is over in this position.", r.x(), r.y() + 6, r.w(), TextStyle.BODY, Theme.MUTED);
            if (p.hasLegalMoves() && ui.button(new Rect(r.x(), r.y() + 56, 170, 34), "Ask the coach", "graduation-cap", Ui.Kind.NORMAL)) {
                Navigation.ask(p.toFen());
            }
            return;
        }
        head(c, r, "Games", "White wins · draw · Black wins");
        Rect view = r.below(22);
        ui.beginScroll(scroll, view, next.size() * 30 + 58);
        float y = view.y();
        for (OpeningBook.Continuation k : next) {
            Rect row = new Rect(view.x(), y, view.w() - 10, 29);
            if (row(ui, row, k.san(), k.masters().total(), k.masters().whiteWins(), k.masters().draws(), k.masters().blackWins(), true, "book" + k.move())) {
                play(k.move());
                break;
            }
            String leads = k.leadsTo() != null ? k.leadsTo().name() : k.namedLines() + (k.namedLines() == 1 ? " named line" : " named lines") + " start here";
            ui.tooltip(row, leads);
            y += 30;
        }
        if (total.total() > 0) {
            Charts.colors(ui, new Rect(view.x(), y + 12, view.w() - 10, 46), total.whiteWins(), total.draws(), total.blackWins());
        }
        ui.endScroll(scroll, view);
    }

    private void personal(Ui ui, Rect r, Position p) {
        Canvas c = ui.c;
        PersonalBook b = personal;
        if (b == null) {
            ui.spinner(r.cx(), r.y() + 40, 12, Theme.ACCENT);
            return;
        }
        List<PersonalBook.Entry> list = b.moves(p);
        if (list.isEmpty()) {
            c.paragraph(b.games() == 0 ? "Your own results appear here once you have finished games in the library." : "You have not reached this position in your " + b.games() + " games.", r.x(), r.y() + 6, r.w(), TextStyle.BODY, Theme.MUTED);
            return;
        }
        head(c, r, "Games", "you won · drew · lost");
        Rect view = r.below(22);
        ui.beginScroll(scroll, view, list.size() * 30);
        float y = view.y();
        for (PersonalBook.Entry e : list) {
            Rect row = new Rect(view.x(), y, view.w() - 10, 29);
            if (row(ui, row, San.format(p, e.move()), e.games(), e.wins(), e.draws(), e.losses(), false, "own" + e.move())) {
                play(e.move());
                break;
            }
            ui.tooltip(row, (e.own() ? "Played by you. " : "Played against you. ") + String.format(Locale.ROOT, "Score %.0f %%", 100 * (e.wins() + e.draws() * 0.5) / e.games()));
            y += 30;
        }
        ui.endScroll(scroll, view);
    }

    private static void head(Canvas c, Rect r, String games, String bar) {
        c.label("Move", r.x() + 4, r.y(), 60, 18, TextStyle.CAPTION, Theme.FAINT, Align.LEFT);
        c.label(games, r.x() + 60, r.y(), 60, 18, TextStyle.CAPTION, Theme.FAINT, Align.RIGHT);
        c.label(bar, r.x() + 136, r.y(), r.w() - 136, 18, TextStyle.CAPTION, Theme.FAINT, Align.LEFT);
    }

    private static boolean row(Ui ui, Rect r, String san, int games, int a, int b, int z, boolean colors, String key) {
        Canvas c = ui.c;
        if (ui.hover(r)) {
            c.round(r.x(), r.y(), r.w(), r.h(), 6, Theme.RAISED);
        }
        c.label(san, r.x() + 6, r.y(), 64, r.h(), TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        c.label(games == 0 ? "–" : String.format(Locale.ROOT, "%,d", games), r.x() + 60, r.y(), 60, r.h(), TextStyle.SMALL, Theme.MUTED, Align.RIGHT);
        if (games > 0) {
            Rect bar = new Rect(r.x() + 136, r.y() + 6, r.w() - 144, 17);
            int[] n = {a, b, z};
            int[] color = colors ? new int[]{0xFFE9E5DB, Charts.DRAW, 0xFF4A4038} : new int[]{Charts.WIN, Charts.DRAW, Charts.LOSS};
            float x = bar.x();
            for (int i = 0; i < 3; i++) {
                float w = bar.w() * n[i] / games;
                if (w > 0) {
                    c.round(x, bar.y(), Math.max(1, w - 1.5f), bar.h(), 3, color[i]);
                    String text = Math.round(100f * n[i] / games) + " %";
                    if (c.width(text, TextStyle.CAPTION) + 8 < w) {
                        c.textCentered(text, x + 5, bar.cy(), TextStyle.CAPTION, dev.ultimatechess.client.gfx.Colors.luminance(color[i]) > 0.45f ? 0xFF16181E : 0xFFFFFFFF);
                    }
                }
                x += w;
            }
        }
        return ui.click(key, r);
    }
}
