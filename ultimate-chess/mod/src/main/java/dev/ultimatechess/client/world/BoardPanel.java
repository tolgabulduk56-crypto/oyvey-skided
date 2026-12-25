package dev.ultimatechess.client.world;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.BoardSource;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.client.game.LocalSession;
import dev.ultimatechess.client.game.ReplaySource;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.Font;
import dev.ultimatechess.client.gfx.QuadBuffer;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.BoardView;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Navigation;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.TimeControlPicker;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.core.chess.ChessClock;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.TimeControl;
import net.minecraft.world.phys.Vec3;

/** Floating sign above a board with names, clocks and buttons. From far away it shows a large diagram. */
final class BoardPanel {
    /** The drawn panel of one frame. */
    record Frame(Billboard surface, QuadBuffer quads, float scale, float width, float height) {
    }

    private static final float WIDTH = 380;
    private static final TextStyle CLOCK = new TextStyle(Font.BOLD, 21);
    private static final TextStyle NAME = new TextStyle(Font.SEMIBOLD, 16);

    private final Boards boards;
    private final WorldBoard board;
    private final Ui ui = new Ui();
    private Frame frame;
    private float pointerX = -1e4f;
    private float pointerY = -1e4f;
    private int click;
    private int preset = TimeControl.PRESETS.indexOf(TimeControl.of(10, 0));
    private boolean confirm;

    BoardPanel(Boards boards, WorldBoard board) {
        this.boards = boards;
        this.board = board;
        ui.setSilent(true);
    }

    /** @return x, y in layout units and distance, or null when the ray misses the panel */
    double[] hit(Vec3 eye, Vec3 look) {
        if (frame == null) {
            return null;
        }
        double[] h = frame.surface.hit(eye, look);
        return h == null || h[0] < 0 || h[1] < 0 || h[0] > frame.width || h[1] > frame.height ? null : h;
    }

    void point(float x, float y) {
        pointerX = x;
        pointerY = y;
    }

    void click() {
        click = 1;
    }

    Frame prepare(Vec3 viewer, double distance, double projection) {
        if (boards.isSeatedAt(board)) {
            frame = null;
            return null;
        }
        boolean far = distance > 11 + 3 * board.size() || Chess.settings().enhancedVisibility && distance > 7 + 2 * board.size();
        float height = far ? 372 : height();
        float unit = (1.2f + 0.3f * board.size()) / WIDTH * (float) Math.max(1, Math.min(far ? 5 : 1.6, distance / (8 + 2.2 * board.size())));
        Vec3 bottom = board.toWorld(0, board.surface() + 0.45f + 2 * board.unit() + (board.isTable() ? 0.15f : 0), 0);
        Billboard surface = Billboard.facing(bottom, viewer, WIDTH, height, unit);
        double px = projection * unit / Math.max(0.5, distance);
        float scale = px > 1.7 ? 2.5f : px > 1.1 ? 1.7f : px > 0.65 ? 1.1f : px > 0.35 ? 0.7f : 0.45f;
        if (click == 1) {
            ui.button(false, true);
            click = 2;
        } else if (click == 2) {
            ui.button(false, false);
            click = 0;
        }
        ui.mouse(pointerX, pointerY);
        ui.begin(WIDTH * scale, height * scale, scale);
        Canvas c = ui.c;
        c.round(0, 0, WIDTH, height, 14, 0xFF171A21, 0xFF111318);
        c.border(0, 0, WIDTH, height, 14, 1.6f, board.kind() == BoardKind.ELECTRIC ? Colors.alpha(board.look().glow(), 0.8f) : 0xFF3A404D);
        Rect in = new Rect(0, 0, WIDTH, height).inset(16, 14);
        if (far) {
            diagram(in);
        } else {
            content(in);
        }
        ui.end();
        if (pointerX > -1e3f) {
            c.circle(pointerX, pointerY, 4.5f, 0xB0000000);
            c.circle(pointerX, pointerY, 3, 0xFFFFFFFF);
        }
        frame = new Frame(surface, c.quads(), scale, WIDTH, height);
        return frame;
    }

    private boolean isPlaying() {
        return board.source() instanceof GameSession;
    }

    private float height() {
        if (isPlaying()) {
            return 190;
        }
        return board.source() instanceof ReplaySource ? 190 : 176;
    }

    private void content(Rect in) {
        if (board.source() instanceof GameSession s) {
            game(in, s);
        } else if (board.source() != null) {
            replay(in, board.source());
        } else {
            idle(in);
        }
    }

    // ------------------------------------------------------------- players

    private void player(Rect r, BoardSource s, int side) {
        Canvas c = ui.c;
        boolean running = s.running() == side;
        boolean turn = !s.game().isOver() && s.position().sideToMove() == side;
        c.round(r.x(), r.y(), r.w(), r.h(), 8, turn ? 0xFF2B303B : 0xFF1D2027);
        if (turn) {
            c.round(r.x(), r.y() + 7, 3, r.h() - 14, 1.5f, Theme.ACCENT);
        }
        c.round(r.x() + 10, r.cy() - 12, 24, 24, 6, side == Position.WHITE ? 0xFFEDE8DC : 0xFF3F3A36);
        c.piece(Chess.settings().pieceArt, Position.piece(side, Position.KING), r.x() + 12, r.cy() - 10, 20, 1);
        String name = c.ellipsize(s.name(side), NAME, r.w() - 170);
        c.textCentered(name, r.x() + 44, r.cy(), NAME, Theme.TEXT);
        if (!s.detail(side).isEmpty()) {
            c.textCentered("(" + s.detail(side) + ")", r.x() + 50 + c.width(name, NAME), r.cy(), TextStyle.SMALL, Theme.MUTED);
        }
        long left = s.clock(side);
        if (left >= 0) {
            c.label(ChessClock.format(left), r.right() - 110, r.y(), 100, r.h(), CLOCK, running ? left < 20_000 ? Theme.RED : Theme.TEXT : Theme.MUTED, Align.RIGHT);
        }
    }

    private void players(Rect in, BoardSource s) {
        player(in.top(38), s, Position.BLACK);
        player(in.below(43).top(38), s, Position.WHITE);
    }

    private void game(Rect in, GameSession s) {
        Canvas c = ui.c;
        players(in, s);
        c.label(s.status(), in.x(), in.y() + 87, in.w() - 90, 22, TextStyle.STRONG, s.isOver() ? Theme.ACCENT : Theme.TEXT, Align.LEFT);
        String kind = s.isRanked() ? "RANKED" : s.control().isUnlimited() ? "CASUAL" : s.control().label();
        c.label(kind, in.right() - 90, in.y() + 87, 90, 22, TextStyle.SMALL_STRONG, s.isRanked() ? Theme.ACCENT : Theme.FAINT, Align.RIGHT);
        Rect row = in.bottom(34);
        if (!boards.isMine(board)) {
            c.label("You are watching this game.", row.x(), row.y(), row.w(), row.h(), TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            return;
        }
        if (s.isOver()) {
            confirm = false;
            if (ui.button(row.column(0, 3, 8), "Rematch", "repeat", Ui.Kind.PRIMARY, s.canRematch())) {
                s.rematch();
            }
            boolean stored = s.recordId() != null && !s.recordId().isEmpty();
            double progress = stored ? Chess.reviews().progress(s.recordId()) : -1;
            if (ui.button(row.column(1, 3, 8), progress >= 0 ? Math.round(progress * 100) + " %" : "Review", "scan-search", Ui.Kind.NORMAL, stored)) {
                Navigation.review(s.recordId());
            }
            if (ui.button(row.column(2, 3, 8), "Clear", "x", Ui.Kind.NORMAL)) {
                Chess.sessions().remove(s);
            }
            return;
        }
        if (s.hasDrawOffer() || confirm) {
            if (ui.button(row.column(0, 2, 8), confirm ? "Resign" : "Accept draw", confirm ? "flag" : "handshake", confirm ? Ui.Kind.DANGER : Ui.Kind.PRIMARY)) {
                if (confirm) {
                    s.resign();
                } else {
                    s.offerDraw();
                }
                confirm = false;
            }
            if (ui.button(row.column(1, 2, 8), confirm ? "Keep playing" : "Decline", null, Ui.Kind.NORMAL)) {
                if (!confirm) {
                    s.declineDraw();
                }
                confirm = false;
            }
            return;
        }
        if (ui.button(row.column(0, 4, 6), "Sit", "armchair", Ui.Kind.NORMAL)) {
            boards.sit(board, s.playerSide() >= 0 ? s.playerSide() : s.game().sideToMove());
        }
        if (ui.button(row.column(1, 4, 6), "Board", "layout-grid", Ui.Kind.NORMAL)) {
            Chess.sessions().focus(s);
            ChessScreen.open(Section.PLAY);
        }
        if (ui.button(row.column(2, 4, 6), "Draw", "handshake", Ui.Kind.NORMAL, s.canOfferDraw())) {
            s.offerDraw();
        }
        if (ui.button(row.column(3, 4, 6), "Resign", "flag", Ui.Kind.NORMAL)) {
            if (s.game().size() < 2) {
                Chess.sessions().remove(s);
            } else {
                confirm = true;
            }
        }
    }

    private void replay(Rect in, BoardSource s) {
        players(in, s);
        ui.c.label(s.status(), in.x(), in.y() + 87, in.w(), 22, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        if (s instanceof ReplaySource r) {
            Rect row = in.bottom(34);
            if (ui.iconButton(row.column(0, 6, 6), "chevrons-left", null)) {
                r.show(0);
            }
            if (ui.iconButton(row.column(1, 6, 6), "chevron-left", null)) {
                r.setPlaying(false);
                r.show(r.shownPly() - 1);
            }
            if (ui.iconButton(row.column(2, 6, 6), r.isPlaying() ? "pause" : "play", null, r.isPlaying(), true)) {
                r.setPlaying(!r.isPlaying());
            }
            if (ui.iconButton(row.column(3, 6, 6), "chevron-right", null)) {
                r.setPlaying(false);
                r.show(r.shownPly() + 1);
            }
            if (ui.iconButton(row.column(4, 6, 6), "chevrons-right", null)) {
                r.show(r.game().size());
            }
            if (ui.iconButton(row.column(5, 6, 6), "x", null)) {
                board.setSource(null);
            }
        }
    }

    private void idle(Rect in) {
        Canvas c = ui.c;
        c.icon(board.kind().icon, in.x() + 11, in.y() + 12, 22, Theme.ACCENT);
        c.textCentered(board.owner() == null ? board.kind().title : board.owner() + "'s board", in.x() + 32, in.y() + 12, TextStyle.HEADING, Theme.TEXT);
        if (boards.isMine(board)) {
            if (ui.iconButton(new Rect(in.right() - 26, in.y(), 26, 26), "trash-2", null)) {
                boards.remove(board);
                return;
            }
            if (ui.iconButton(new Rect(in.right() - 56, in.y(), 26, 26), "move", null)) {
                boards.placement().move(board);
                return;
            }
        }
        TimeControl tc = TimeControl.PRESETS.get(preset);
        Rect time = in.below(38).top(34);
        c.round(time.x(), time.y(), time.w(), time.h(), 8, 0xFF1D2027);
        if (ui.iconButton(time.left(34), "chevron-left", null)) {
            preset = (preset + TimeControl.PRESETS.size() - 1) % TimeControl.PRESETS.size();
        }
        if (ui.iconButton(time.right(34), "chevron-right", null)) {
            preset = (preset + 1) % TimeControl.PRESETS.size();
        }
        String text = tc.label() + "  " + tc.category().label();
        float w = c.width(text, TextStyle.STRONG);
        c.icon(TimeControlPicker.icon(tc.category()), time.cx() - w / 2 - 8, time.cy(), 15, TimeControlPicker.color(tc.category()));
        c.textCentered(text, time.cx() - w / 2 + 6, time.cy(), TextStyle.STRONG, Theme.TEXT);
        Rect a = in.below(80).top(34);
        if (ui.button(a, "Two players at this board", "users", Ui.Kind.PRIMARY)) {
            LocalSession s = new LocalSession(Chess.playerName(), "Guest", tc, null);
            boards.attach(board, s);
            Chess.sessions().start(s);
        }
        Rect b = in.below(120).top(30);
        if (ui.button(b.column(0, 2, 8), "AI champion", "bot", Ui.Kind.NORMAL)) {
            boards.setTarget(board);
            Navigation.champions();
        }
        if (ui.button(b.column(1, 2, 8), "Invite a player", "user-plus", Ui.Kind.NORMAL)) {
            boards.setTarget(board);
            Navigation.invite();
        }
    }

    /** Large diagram for spectators who are far away. */
    private void diagram(Rect in) {
        Canvas c = ui.c;
        BoardSource s = board.source();
        Position pos = board.position();
        int last = s != null && s.shownPly() > 0 ? s.game().plies().get(s.shownPly() - 1).move() : 0;
        float size = in.h() - 2 * 38;
        BoardView.thumbnail(ui, new Rect(in.x(), in.y() + 38, in.w(), size), pos, false, last);
        for (int side = 0; side < 2; side++) {
            Rect r = side == Position.BLACK ? in.top(32) : in.bottom(32);
            c.piece(Chess.settings().pieceArt, Position.piece(side, Position.KING), r.x(), r.y() + 2, 28, 1);
            String name = s == null ? side == Position.WHITE ? "White" : "Black" : s.name(side) + (s.detail(side).isEmpty() ? "" : " (" + s.detail(side) + ")");
            c.label(name, r.x() + 34, r.y(), r.w() - 130, r.h(), TextStyle.TITLE.size(18), Theme.TEXT, Align.LEFT);
            if (s != null && s.clock(side) >= 0) {
                c.label(ChessClock.format(s.clock(side)), r.right() - 100, r.y(), 100, r.h(), TextStyle.TITLE.size(20), s.running() == side ? Theme.ACCENT : Theme.MUTED, Align.RIGHT);
            }
        }
    }
}
