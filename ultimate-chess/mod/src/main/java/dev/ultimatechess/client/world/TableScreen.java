package dev.ultimatechess.client.world;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.client.game.LocalSession;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.Navigation;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.client.ui.UiScreen;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.protocol.BoardInfo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** Small overlay for a player who sat down at a free board: opponent, time control and start. */
public final class TableScreen extends UiScreen {
    private static final List<TimeControl> TIMES = times();
    private static TimeControl time = TimeControl.of(10, 0);

    private final WorldBoard board;

    TableScreen(WorldBoard board) {
        super("Chessboard");
        this.board = board;
    }

    private static List<TimeControl> times() {
        List<TimeControl> all = new ArrayList<>(TimeControl.PRESETS);
        all.add(TimeControl.UNLIMITED);
        return all;
    }

    private static String label(TimeControl t) {
        return t.isUnlimited() ? "No clock" : t.label();
    }

    private static TimeControl offer(BoardInfo info) {
        if (info == null || info.offer() == null || !info.offer().matches("\\d{1,5}\\+\\d{1,3}")) {
            return null;
        }
        String[] p = info.offer().split("\\+");
        try {
            return new TimeControl(Integer.parseInt(p[0]), Integer.parseInt(p[1]));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    protected void draw(Ui ui) {
        Boards boards = Chess.boards();
        if (board.source() instanceof GameSession s && !s.isOver() || boards.shared(board.id()) != board) {
            onClose();
            return;
        }
        Canvas c = ui.c;
        BoardInfo info = Chess.online().isOnline() ? board.shared() : null;
        String me = info != null ? Chess.online().name() : Chess.playerName();
        String[] seats = new String[2];
        int side = boards.seat().board() == board ? boards.seat().side() : -1;
        if (info != null) {
            seats = info.seats().clone();
            side = me.equals(seats[0]) ? 0 : me.equals(seats[1]) ? 1 : side;
        } else if (side >= 0) {
            seats[side] = me;
        }
        String opponent = side < 0 ? null : seats[side ^ 1];
        Rect r = new Rect(ui.width() / 2 - 320, ui.height() - 292, 640, 272);
        c.shadow(r.x(), r.y() + 4, r.w(), r.h(), 14, 20, 0xA0000000);
        c.round(r.x(), r.y(), r.w(), r.h(), 14, 0xF2191C23);
        Rect in = r.inset(18, 14);
        c.icon(board.kind().icon, in.x() + 10, in.y() + 12, 20, Theme.ACCENT);
        c.textCentered(board.owner() == null ? board.kind().title : board.owner() + "'s board", in.x() + 30, in.y() + 12, TextStyle.HEADING, Theme.TEXT);
        if (ui.iconButton(new Rect(in.right() - 28, in.y() - 2, 28, 28), "x", "Close (Esc)")) {
            onClose();
            return;
        }
        Rect row = in.below(38).top(50);
        for (int i = 0; i < 2; i++) {
            seat(ui, row.column(i, 2, 52), i, seats[i], side == i);
        }
        if (ui.iconButton(new Rect(row.cx() - 17, row.cy() - 17, 34, 34), "repeat", "Change sides", false, side >= 0 && opponent == null)) {
            boards.sit(board, side ^ 1);
        }
        TimeControl offered = offer(info);
        boolean theirs = offered != null && side >= 0 && info.offeredBy() == (side ^ 1);
        boolean mine = offered != null && side >= 0 && info.offeredBy() == side;
        Rect grid = in.below(102).top(70);
        for (int i = 0; i < TIMES.size(); i++) {
            TimeControl t = TIMES.get(i);
            if (ui.button(grid.row(i / 6, 31, 8).column(i % 6, 6, 8), label(t), null, t.equals(time) ? Ui.Kind.PRIMARY : Ui.Kind.NORMAL)) {
                time = t;
            }
        }
        Rect act = in.below(184).top(38);
        if (opponent != null) {
            if (theirs) {
                boolean other = !offered.equals(time);
                if (ui.button(other ? act.column(0, 2, 10) : act, "Accept " + label(offered), "check", Ui.Kind.PRIMARY)) {
                    Chess.online().rooms().ready(board, offered.baseSeconds(), offered.incrementSeconds());
                }
                if (other && ui.button(act.column(1, 2, 10), "Propose " + label(time) + " instead", "timer", Ui.Kind.NORMAL)) {
                    Chess.online().rooms().ready(board, time.baseSeconds(), time.incrementSeconds());
                }
            } else {
                boolean waiting = mine && offered.equals(time);
                if (ui.button(act, waiting ? "Waiting for " + opponent + " to accept " + label(time) + "…" : "Propose " + label(time) + " to " + opponent, "timer", Ui.Kind.PRIMARY, !waiting)) {
                    Chess.online().rooms().ready(board, time.baseSeconds(), time.incrementSeconds());
                }
            }
        } else {
            boolean own = board.owner() == null;
            if (ui.button(act.column(0, 3, 10), "Play both sides", "users", Ui.Kind.NORMAL, own)) {
                LocalSession s = new LocalSession(Chess.playerName(), "Guest", time, null);
                boards.show(board, s);
                Chess.sessions().start(s);
                onClose();
                return;
            }
            if (ui.button(act.column(1, 3, 10), "AI champion", "bot", Ui.Kind.NORMAL, own)) {
                boards.setTarget(board);
                Navigation.champions();
                return;
            }
            if (ui.button(act.column(2, 3, 10), "Invite a player", "user-plus", Ui.Kind.PRIMARY)) {
                boards.setTarget(board);
                Navigation.invite();
                return;
            }
        }
        String note = opponent != null ? "Friendly game. Ratings stay unchanged." : info != null ? "Other players with the mod can take the free seat by clicking it."
                : "Connect to a chess server to share this board with other players, or invite somebody directly.";
        c.label(note, in.x(), in.bottom() - 18, in.w(), 18, TextStyle.SMALL, Theme.FAINT, Align.CENTER);
    }

    private static void seat(Ui ui, Rect r, int side, String name, boolean you) {
        Canvas c = ui.c;
        c.round(r.x(), r.y(), r.w(), r.h(), 8, you ? 0xFF2B303B : 0xFF14161B);
        c.round(r.x() + 9, r.cy() - 16, 32, 32, 7, side == Position.WHITE ? 0xFFEDE8DC : 0xFF3F3A36);
        c.piece(Chess.settings().pieceArt, Position.piece(side, Position.KING), r.x() + 12, r.cy() - 13, 26, 1);
        c.label(name == null ? "Free seat" : name, r.x() + 52, r.y() + 6, r.w() - 60, 20, TextStyle.STRONG, name == null ? Theme.FAINT : Theme.TEXT, Align.LEFT);
        c.label((side == Position.WHITE ? "White" : "Black") + (you ? " · you" : ""), r.x() + 52, r.y() + 25, r.w() - 60, 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
    }

    /** Opens the overlay again when the opponent proposes a game while nothing else is open. */
    static void offered(WorldBoard b) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null) {
            mc.setScreen(new TableScreen(b));
        }
    }
}
