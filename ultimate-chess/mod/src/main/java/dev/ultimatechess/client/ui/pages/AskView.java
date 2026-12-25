package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.LiveAnalysis;
import dev.ultimatechess.client.game.Sessions;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.BoardView;
import dev.ultimatechess.client.ui.Navigation;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.TextField;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.analysis.WinProbability;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.coach.CoachLevel;
import dev.ultimatechess.core.coach.Explanation;
import dev.ultimatechess.core.coach.Lines;
import dev.ultimatechess.core.coach.PositionExplainer;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.engine.SearchResult;
import java.util.List;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** Free analysis board: the coach explains whatever position is on it. */
final class AskView {
    private final BoardView board = new BoardView();
    private final TextField fen = new TextField(120);
    private final Ui.Scroll scroll = new Ui.Scroll();
    private final LiveAnalysis live = new LiveAnalysis();
    private ChessGame game = new ChessGame();
    private int ply;
    private List<Explanation.Section> sections = List.of();
    private String explainedFen;
    private CoachLevel explainedLevel;
    private double explainedAt;
    private int explainedDepth;

    void show(String position) {
        game = new ChessGame(position);
        ply = 0;
        fen.set("");
        scroll.offset = 0;
        board.flipped = game.position().sideToMove() == Position.BLACK;
    }

    void leave() {
        live.stop();
    }

    void render(Ui ui, Rect area) {
        Canvas c = ui.c;
        Position p = game.positionAt(ply);
        live.update(game, ply);
        SearchResult s = live.result();
        CoachLevel level = Chess.settings().coachLevel;
        String now = p.toFen();
        boolean changed = !now.equals(explainedFen) || level != explainedLevel;
        // The engine gets deeper all the time; the text follows at a readable pace.
        if (changed || s != null && s.depth() > explainedDepth && ui.time() - explainedAt > 1.2) {
            explainedFen = now;
            explainedLevel = level;
            explainedAt = ui.time();
            explainedDepth = s == null ? 0 : s.depth();
            sections = p.hasLegalMoves() ? PositionExplainer.explain(p, s, level) : List.of(new Explanation.Section("The game is over", p.isCheckmate() ? "Checkmate." : "Stalemate: the side to move has no legal move but is not in check. The game is a draw."));
            if (changed) {
                scroll.offset = 0;
            }
        }
        float size = BoardView.fit(ui, Math.min(area.h(), area.w() - 26 - 390));
        Score white = s == null ? null : live.white(s.score());
        BoardView.evaluationBar(ui, new Rect(area.x(), area.y(), 16, size), white == null ? null : Double.valueOf(WinProbability.of(white)), white == null ? null : white.shortFormat(), board.flipped);
        Rect b = new Rect(area.x() + 26, area.y(), size, size);
        BoardView.Options o = new BoardView.Options().last(ply == 0 ? Move.NONE : game.plies().get(ply - 1).move()).movable(true, true);
        if (s != null && s.bestMove() != Move.NONE && p.isLegal(s.bestMove())) {
            o.arrow(s.bestMove(), BoardView.IDEA_ARROW);
        }
        int move = board.render(ui, b, p, o);
        if (move != Move.NONE) {
            play(move);
        }
        Rect side = new Rect(b.right() + 20, area.y(), area.right() - b.right() - 20, size);
        ui.panel(side);
        Rect r = side.inset(16, 14);
        ui.textField(fen, r.top(34).before(84), "Paste a FEN or play moves", "clipboard-paste");
        boolean valid = Position.isValidFen(fen.text().trim());
        if (ui.button(r.top(34).right(76), "Load", null, Ui.Kind.NORMAL, valid) || valid && fen.submitted()) {
            show(fen.text().trim());
            return;
        }
        float lines = s == null ? 0 : 12 + Math.min(3, s.lines().size()) * 24;
        Rect text = new Rect(r.x(), r.y() + 46, r.w(), r.h() - 46 - lines - 84);
        float w = text.w() - 14;
        float h = 0;
        for (Explanation.Section x : sections) {
            h += 20 + c.paragraphHeight(x.text(), TextStyle.BODY, w) + 10;
        }
        ui.beginScroll(scroll, text, h);
        float y = text.y();
        for (Explanation.Section x : sections) {
            c.text(x.title(), text.x(), y, TextStyle.STRONG, Theme.ACCENT);
            y += 20;
            y += c.paragraph(x.text(), text.x(), y, w, TextStyle.BODY, Theme.TEXT) + 10;
        }
        ui.endScroll(scroll, text);
        if (s != null) {
            c.separator(r.x(), text.bottom() + 4, r.w(), Theme.BORDER);
            for (int i = 0; i < Math.min(3, s.lines().size()); i++) {
                SearchResult.Line l = s.lines().get(i);
                Rect row = new Rect(r.x(), text.bottom() + 10 + i * 24, r.w(), 23);
                if (l.moves().isEmpty() || !p.isLegal(l.firstMove())) {
                    continue;
                }
                if (ui.hover(row)) {
                    c.round(row.x() - 4, row.y(), row.w() + 8, row.h(), 5, Theme.RAISED);
                }
                c.round(row.x(), row.y() + 3, 46, row.h() - 6, 4, Theme.HOVER);
                c.label(live.white(l.score()).format(), row.x(), row.y(), 46, row.h(), TextStyle.SMALL_STRONG, Theme.TEXT, Align.CENTER);
                c.label(Lines.format(p, l.moves(), 10), row.x() + 54, row.y(), row.w() - 54, row.h(), TextStyle.SMALL, Theme.MUTED, Align.LEFT);
                if (ui.click("ask line" + i, row)) {
                    play(l.firstMove());
                }
            }
        }
        Rect nav = r.bottom(74).top(30);
        String[] icons = {"chevrons-left", "chevron-left", "chevron-right", "copy", "flip-vertical-2"};
        String[] tips = {"First position", "Back (Left)", "Forward (Right)", "Copy the position as FEN", "Turn the board (F)"};
        for (int i = 0; i < 5; i++) {
            if (ui.iconButton(nav.column(i, 5, 6), icons[i], tips[i])) {
                switch (i) {
                    case 0 -> ply = 0;
                    case 1 -> ply = Math.max(0, ply - 1);
                    case 2 -> ply = Math.min(game.size(), ply + 1);
                    case 3 -> Minecraft.getInstance().keyboardHandler.setClipboard(now);
                    default -> board.flipped = !board.flipped;
                }
            }
        }
        Rect row = r.bottom(36);
        if (ui.button(row.column(0, 2, 8), "Play from here", "crown", Ui.Kind.PRIMARY, p.hasLegalMoves())) {
            Navigation.champions(now);
        }
        if (ui.button(row.column(1, 2, 8), "New board", "rotate-ccw", Ui.Kind.NORMAL)) {
            show(Position.START_FEN);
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
}
