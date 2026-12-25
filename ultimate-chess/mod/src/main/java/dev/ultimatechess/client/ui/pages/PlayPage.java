package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.client.game.LocalSession;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.Dialog;
import dev.ultimatechess.client.ui.GameView;
import dev.ultimatechess.client.ui.Navigation;
import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.TextField;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.TimeControlPicker;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.client.world.BoardKind;
import dev.ultimatechess.client.world.BoardPicture;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.TimeControl;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** The running game, or the choice of a new one. */
public final class PlayPage extends Page {
    private final GameView view = new GameView();
    private final TimeControlPicker time = new TimeControlPicker(TimeControl.of(10, 0), false);
    private final TextField white = new TextField(24);
    private final TextField black = new TextField(24);
    private final TextField fen = new TextField(100);
    private final Ui.Scroll scroll = new Ui.Scroll();
    private final BoardPicture[] pictures = Arrays.stream(BoardKind.values()).map(BoardPicture::new).toArray(BoardPicture[]::new);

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
        world(ui, body.after(local.w() + 18));
    }

    /** Placing boards in the world, and the boards that already stand there. */
    private void world(Ui ui, Rect r) {
        Canvas c = ui.c;
        Minecraft mc = Minecraft.getInstance();
        ui.panel(r);
        Rect in = r.inset(18, 20);
        c.text("Boards in your world", in.x(), in.y(), TextStyle.HEADING, Theme.TEXT);
        if (ui.iconButton(new Rect(in.right() - 28, in.y() - 5, 32, 32), "palette", "Woods, pieces, colors and light")) {
            Navigation.settings(SettingsPage.WORLD);
        }
        boolean ready = mc.level != null && mc.player != null;
        c.paragraph(ready ? "Choose a board, look at the ground and click. Only players with this mod can see it." : "Join a world first. Then you can put a real board on the ground and sit down at it.",
                in.x(), in.y() + 26, in.w(), TextStyle.SMALL, Theme.MUTED);
        BoardKind[] kinds = BoardKind.values();
        for (int i = 0; i < kinds.length; i++) {
            Rect card = in.below(68).row(i, 112, 8);
            float hot = ui.animate(kinds[i], ui.hover(card), 14);
            c.round(card.x(), card.y(), card.w(), card.h(), 9, Colors.mix(0xFF16181E, Theme.RAISED, hot));
            pictures[i].render(ui, card.inset(2).left(172), 24 + 10 * hot, 27, 4.5f - 0.4f * hot);
            Rect text = card.after(182).inset(0, 12);
            c.label(kinds[i].title, text.x(), text.y(), text.w() - 10, 20, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
            c.paragraph(kinds[i].text, text.x(), text.y() + 21, text.w() - 14, TextStyle.SMALL, Theme.MUTED);
            if (ui.button(new Rect(text.x(), card.bottom() - 40, 92, 30), "Place", null, Ui.Kind.NORMAL, ready)) {
                Chess.boards().placement().start(kinds[i]);
                return;
            }
        }
        List<WorldBoard> boards = new ArrayList<>(Chess.boards().own());
        boards.addAll(Chess.boards().present());
        Rect rest = in.below(68 + 3 * 120 + 6);
        c.separator(rest.x(), rest.y(), rest.w(), Theme.BORDER);
        c.label("In this world", rest.x(), rest.y() + 10, rest.w(), 18, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
        Rect list = rest.below(34);
        if (!ready || boards.isEmpty()) {
            c.label(ready ? "No boards yet." : "–", list.x(), list.y(), list.w(), 20, TextStyle.SMALL, Theme.FAINT, Align.LEFT);
            return;
        }
        Vec3 me = mc.player.position();
        boards.sort(Comparator.comparingDouble(b -> b.pos().distanceToSqr(me)));
        ui.beginScroll(scroll, list, boards.size() * 48);
        for (int i = 0; i < boards.size(); i++) {
            Rect row = new Rect(list.x(), list.y() + i * 48, list.w() - (boards.size() * 48 > list.h() ? 12 : 0), 42);
            if (c.isVisible(row.x(), row.y(), row.w(), row.h()) && board(ui, row, boards.get(i), me)) {
                break;
            }
        }
        ui.endScroll(scroll, list);
    }

    private static boolean board(Ui ui, Rect r, WorldBoard b, Vec3 me) {
        Canvas c = ui.c;
        boolean mine = b.owner() == null;
        c.round(r.x(), r.y(), r.w(), r.h(), 8, 0xFF16181E);
        c.icon(b.kind().icon, r.x() + 18, r.cy(), 15, Theme.MUTED);
        float w = r.w() - (mine ? 122 : 50) - 34;
        c.label(mine ? b.kind().title : b.owner() + "'s board", r.x() + 34, r.y() + 4, w, 18, TextStyle.SMALL_STRONG, Theme.TEXT, Align.LEFT);
        String state = b.source() == null ? "free" : b.source().name(0) + " – " + b.source().name(1);
        c.label(Math.round(b.pos().distanceTo(me)) + " m · " + state, r.x() + 34, r.y() + 21, w, 16, TextStyle.CAPTION, Theme.MUTED, Align.LEFT);
        boolean near = b.pos().distanceTo(me) < 12 + b.size();
        if (ui.iconButton(new Rect(r.right() - 38, r.cy() - 16, 32, 32), "armchair", near ? "Sit down" : "Go closer to sit down", false, near)) {
            Minecraft.getInstance().setScreen(null);
            Chess.boards().sit(b, b.sideOf(me));
            return true;
        }
        if (mine && ui.iconButton(new Rect(r.right() - 74, r.cy() - 16, 32, 32), "move", "Put it somewhere else")) {
            Chess.boards().placement().move(b);
            return true;
        }
        if (mine && ui.iconButton(new Rect(r.right() - 110, r.cy() - 16, 32, 32), "trash-2", "Remove this board")) {
            ui.open(Dialog.confirm("Remove this board?", "The board disappears from this world. A running game on it ends without a result.", "Remove", () -> Chess.boards().remove(b)));
            return true;
        }
        return false;
    }

    private static String name(TextField f, String fallback) {
        return f.text().isBlank() ? fallback : f.text().trim();
    }
}
