package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.client.game.LocalSession;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.GameView;
import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.TextField;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.TimeControlPicker;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.TimeControl;

/** The running game, or the choice of a new one. */
public final class PlayPage extends Page {
    private final GameView view = new GameView();
    private final TimeControlPicker time = new TimeControlPicker(TimeControl.of(10, 0), false);
    private final TextField white = new TextField(24);
    private final TextField black = new TextField(24);
    private final TextField fen = new TextField(100);

    public PlayPage() {
        white.set(Chess.playerName());
        black.set("Guest");
    }

    @Override
    public void render(Ui ui, Rect area) {
        GameSession s = Chess.sessions().current();
        if (s != null) {
            view.render(ui, area, s);
            return;
        }
        Canvas c = ui.c;
        ui.title(area, "Play Chess", "Choose how you want to play.");
        Rect body = area.below(70);
        Rect local = body.left(Math.min(560, body.w() * 0.56f));
        ui.panel(local);
        Rect in = local.inset(20);
        c.text("Two players, one computer", in.x(), in.y(), TextStyle.HEADING, Theme.TEXT);
        c.paragraph("Take turns at the same board. The game is saved and can be reviewed afterwards.", in.x(), in.y() + 26, in.w(), TextStyle.BODY, Theme.MUTED);
        Rect names = in.below(74).top(56);
        for (int i = 0; i < 2; i++) {
            Rect f = names.column(i, 2, 14);
            c.label(i == 0 ? "White" : "Black", f.x(), f.y(), f.w(), 16, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
            ui.textField(i == 0 ? white : black, f.below(20), "Name", "user");
        }
        c.label("Time control", in.x(), in.y() + 144, in.w(), 16, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
        time.render(ui, in.below(166).top(time.height(false)), false);
        float y = 166 + time.height(false) + 14;
        c.label("Start position (optional)", in.x(), in.y() + y, in.w(), 16, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
        ui.textField(fen, in.below(y + 20).top(36), "FEN of a position, empty for the normal start", "layout-grid");
        boolean valid = fen.text().isBlank() || Position.isValidFen(fen.text().trim());
        if (!valid) {
            c.text("This is not a valid position.", in.x(), in.y() + y + 60, TextStyle.SMALL, Theme.RED);
        }
        if (ui.button(in.bottom(40), "Start game", "play", Ui.Kind.PRIMARY, valid)) {
            Chess.sessions().start(new LocalSession(name(white, "White"), name(black, "Black"), time.value(), fen.text().isBlank() ? null : fen.text().trim()));
        }
    }

    private static String name(TextField f, String fallback) {
        return f.text().isBlank() ? fallback : f.text().trim();
    }
}
