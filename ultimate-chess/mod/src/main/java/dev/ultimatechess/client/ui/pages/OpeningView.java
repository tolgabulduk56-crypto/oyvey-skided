package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.Sessions;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.sound.Sounds;
import dev.ultimatechess.client.ui.BoardView;
import dev.ultimatechess.client.ui.MoveList;
import dev.ultimatechess.client.ui.Navigation;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.TextField;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.San;
import dev.ultimatechess.core.coach.CoachAdvisor;
import dev.ultimatechess.core.coach.MoveDescriber;
import dev.ultimatechess.core.opening.OpeningBook;
import dev.ultimatechess.core.training.OpeningTrainer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Opening lines that are repeated until they can be played by heart. */
final class OpeningView {
    /** Good first repertoire, shown before the player searches. */
    private static final String[] CLASSICS = {"Italian Game", "Ruy Lopez", "Scotch Game", "Queen's Gambit Declined", "Queen's Gambit Accepted", "London System", "King's Indian Defense",
            "Sicilian Defense: Najdorf Variation", "French Defense", "Caro-Kann Defense", "Slav Defense", "Nimzo-Indian Defense", "English Opening", "Scandinavian Defense", "Pirc Defense", "Vienna Game"};

    private final BoardView board = new BoardView();
    private final MoveList moves = new MoveList();
    private final Ui.Scroll scroll = new Ui.Scroll();
    private final TextField search = new TextField(60);
    private final Random random = new Random();
    private String searched;
    private List<OpeningBook.Opening> found = List.of();
    private int side = Position.WHITE;
    private OpeningTrainer trainer;
    private String feedback;
    private int feedbackColor;
    private double replyAt = -1;
    private int hintStage;
    private boolean finished;

    void train(OpeningBook.Opening o, int color) {
        side = color;
        trainer = new OpeningTrainer(o, color, random);
        feedback = null;
        hintStage = 0;
        finished = false;
        replyAt = -1;
        board.deselect();
        board.flipped = color == Position.BLACK;
    }

    void render(Ui ui, Rect area) {
        if (trainer == null) {
            choose(ui, area);
            return;
        }
        Canvas c = ui.c;
        ChessGame g = trainer.game();
        if (!finished && trainer.isFinished()) {
            finished = true;
            Sounds.WIN.play(0.8f, 1);
            if (trainer.mistakes() == 0) {
                Chess.puzzles().recordOpening(trainer.opening().name());
                Chess.savePuzzles();
            }
        }
        if (!finished && !trainer.isPlayersTurn()) {
            if (replyAt < 0) {
                replyAt = ui.time() + 0.45;
            } else if (ui.time() >= replyAt) {
                replyAt = -1;
                Position before = g.position().copy();
                Sessions.moveSound(before, trainer.reply(), null);
            }
        }
        float size = BoardView.fit(ui, Math.min(area.h(), area.w() - 390));
        Rect b = new Rect(area.x(), area.y(), size, size);
        boolean turn = !finished && trainer.isPlayersTurn();
        BoardView.Options o = new BoardView.Options().last(g.lastMove()).movable(turn && side == Position.WHITE, turn && side == Position.BLACK);
        if (turn && hintStage > 0) {
            o.hint = Move.from(trainer.expected());
            if (hintStage > 1) {
                o.arrow(trainer.expected(), BoardView.BEST_ARROW);
            }
        }
        int move = board.render(ui, b, g.position(), o);
        if (move != Move.NONE) {
            answer(g.position().copy(), move);
        }
        Rect panel = new Rect(b.right() + 20, area.y(), area.right() - b.right() - 20, size);
        ui.panel(panel);
        Rect r = panel.inset(18, 16);
        if (ui.iconButton(new Rect(r.x() - 6, r.y() - 3, 28, 28), "arrow-left", "All openings")) {
            trainer = null;
            return;
        }
        float h = c.paragraph(trainer.opening().name(), r.x() + 30, r.y(), r.w() - 30, TextStyle.HEADING, Theme.TEXT);
        c.label(trainer.opening().eco() + " · you play " + San.sideName(side), r.x() + 30, r.y() + h, r.w() - 30, 20, TextStyle.BODY, Theme.MUTED, Align.LEFT);
        float y = r.y() + h + 36;
        String title = finished ? trainer.mistakes() == 0 ? "Perfect! You know this line." : "Line finished with " + trainer.mistakes() + (trainer.mistakes() == 1 ? " mistake." : " mistakes.")
                : feedback != null ? feedback : turn ? "Your move" : "Watch the reply…";
        y += c.paragraph(title, r.x(), y, r.w(), TextStyle.STRONG, finished ? Theme.GREEN : feedback != null ? feedbackColor : Theme.TEXT) + 10;
        moves.render(ui, new Rect(r.x() - 6, y, r.w() + 12, r.bottom() - 90 - y), g, g.size(), null);
        Rect row = r.bottom(78).top(34);
        if (ui.button(row.column(0, 2, 8), hintStage == 0 ? "Hint" : "Show the move", "lightbulb", Ui.Kind.NORMAL, turn && hintStage < 2)) {
            hintStage++;
        }
        if (ui.button(row.column(1, 2, 8), "Explore", "book-open", Ui.Kind.NORMAL)) {
            Navigation.explore(g);
            return;
        }
        Rect last = r.bottom(38);
        if (ui.button(last.column(0, 2, 8), "Again", "rotate-ccw", finished ? Ui.Kind.PRIMARY : Ui.Kind.NORMAL)) {
            train(trainer.opening(), side);
        }
        if (ui.button(last.column(1, 2, 8), side == Position.WHITE ? "Play Black" : "Play White", "shuffle", Ui.Kind.NORMAL)) {
            train(trainer.opening(), side ^ 1);
        }
    }

    private void answer(Position before, int move) {
        String san = San.format(before, move);
        OpeningTrainer.Verdict v = trainer.play(move);
        switch (v) {
            case CORRECT -> {
                Sessions.moveSound(before, move, null);
                feedback = san + " " + MoveDescriber.describe(before, move) + ".";
                feedbackColor = Theme.TEXT;
                hintStage = 0;
            }
            case PLAYABLE -> {
                Sounds.WRONG.play(0.6f, 1);
                feedback = san + " is a good move too, but this line continues differently.";
                feedbackColor = Theme.ACCENT;
            }
            case WRONG -> {
                Sounds.WRONG.play();
                feedback = san + " is not the move here. Try again.";
                feedbackColor = Theme.ORANGE;
            }
        }
    }

    // ------------------------------------------------------------- choice

    private void choose(Ui ui, Rect area) {
        Canvas c = ui.c;
        Rect top = area.top(34);
        ui.textField(search, top.left(340), "Search " + OpeningBook.get().all().size() + " openings by name or code", "search");
        side = ui.segmented(new Rect(top.x() + 356, top.y(), 220, 34), side, "As White", "As Black");
        if (!search.text().equals(searched)) {
            searched = search.text();
            scroll.offset = 0;
            found = searched.isBlank() ? suggestions() : OpeningBook.get().search(searched, 120);
        }
        Rect view = area.below(48);
        if (found.isEmpty()) {
            ui.empty(view, "book-open", "Nothing found", "Try the English name of the opening, for example \"Sicilian\" or \"C50\".");
            return;
        }
        ui.beginScroll(scroll, view, (found.size() + 1) / 2 * 66);
        for (int i = 0; i < found.size(); i++) {
            OpeningBook.Opening o = found.get(i);
            Rect r = new Rect(view.x(), view.y() + i / 2 * 66, view.w() - 14, 58).column(i % 2, 2, 12);
            if (!c.isVisible(r.x(), r.y(), r.w(), r.h())) {
                continue;
            }
            if (ui.card(r, false, "opening" + o.name() + o.line().size())) {
                train(o, side);
            }
            c.label(o.name(), r.x() + 14, r.y() + 9, r.w() - 90, 20, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
            c.label(o.eco() + "  " + line(o), r.x() + 14, r.y() + 30, r.w() - 90, 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            int runs = Chess.puzzles().openingRuns(o.name());
            if (runs > 0) {
                c.icon("circle-check", r.right() - 46, r.cy(), 16, Theme.GREEN);
                c.label(runs + "×", r.right() - 36, r.y(), 28, r.h(), TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
            }
        }
        ui.endScroll(scroll, view);
    }

    static String line(OpeningBook.Opening o) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < o.line().size(); i++) {
            b.append(i % 2 == 0 ? i / 2 + 1 + ". " : "").append(o.line().get(i)).append(' ');
        }
        return b.toString().trim();
    }

    /** What the player already plays, followed by classics. */
    private static List<OpeningBook.Opening> suggestions() {
        List<OpeningBook.Opening> out = new ArrayList<>();
        for (CoachAdvisor.Group g : CoachAdvisor.openings(Chess.coach(), -1).stream().limit(6).toList()) {
            OpeningBook.get().search(g.name(), 1).stream().filter(o -> o.name().equals(g.name()) && o.line().size() > 2).forEach(out::add);
        }
        for (String name : CLASSICS) {
            OpeningBook.get().search(name, 40).stream().filter(o -> o.name().equals(name)).findFirst().filter(o -> !out.contains(o)).ifPresent(out::add);
        }
        return out;
    }
}
