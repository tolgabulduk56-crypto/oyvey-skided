package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.GameSession;
import dev.ultimatechess.client.game.LiveCoach;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.online.DirectSession;
import dev.ultimatechess.client.online.OnlineSession;
import dev.ultimatechess.core.analysis.MoveReview;
import dev.ultimatechess.core.analysis.WinProbability;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.opening.OpeningBook;
import dev.ultimatechess.core.protocol.Reactions;
import org.lwjgl.glfw.GLFW;

/** Screen of a running or just finished game: board, clocks, moves, coach and actions. */
public final class GameView {
    private final BoardView board = new BoardView();
    private final MoveList moves = new MoveList();
    private final LiveCoach coach = new LiveCoach();
    private final Ui.Scroll coachScroll = new Ui.Scroll();
    private GameSession session;
    private int ply;
    private boolean live = true;
    private boolean confirmResign;
    private int hintStage;
    private OpeningBook.Opening opening;
    private int openingPly = -1;

    public void render(Ui ui, Rect area, GameSession s) {
        ChessGame g = s.game();
        if (s != session) {
            session = s;
            live = true;
            confirmResign = false;
            hintStage = 0;
            openingPly = -1;
            board.deselect();
            board.flipped = s.playerSide() == Position.BLACK;
        }
        if (live || ply > g.size()) {
            ply = g.size();
        }
        if (openingPly != g.size()) {
            if (openingPly < g.size()) {
                hintStage = 0;
            }
            openingPly = g.size();
            opening = OpeningBook.get().classify(g);
            confirmResign = false;
            if (Chess.settings().flipLocalBoard && s.playerSide() < 0 && s.controls(g.sideToMove())) {
                board.flipped = g.sideToMove() == Position.BLACK;
            }
        }
        coach.update(s);
        boolean help = s.allowsHelp();
        boolean bar = help && Chess.settings().showEvaluation;
        float strip = 44;
        float size = BoardView.fit(ui, Math.min(area.h() - 2 * strip, area.w() - 330 - (bar ? 28 : 0)));
        float left = area.x() + (bar ? 26 : 0);
        float top = area.y() + (area.h() - size - 2 * strip) / 2;
        int bottomSide = board.flipped ? Position.BLACK : Position.WHITE;
        PlayerStrip.render(ui, new Rect(left, top - 2, size, strip), s, bottomSide ^ 1);
        Rect b = new Rect(left, top + strip, size, size);
        if (bar) {
            Score score = coach.whiteScore();
            Double win = g.isOver() && g.result().isDecided() ? Double.valueOf(g.result().scoreFor(Position.WHITE)) : score == null ? null : Double.valueOf(WinProbability.of(score));
            BoardView.evaluationBar(ui, new Rect(area.x(), b.y(), 16, size), win, g.isOver() || score == null ? null : score.shortFormat(), board.flipped);
        }
        boolean atEnd = ply == g.size();
        BoardView.Options o = new BoardView.Options();
        o.last(ply == 0 ? Move.NONE : g.plies().get(ply - 1).move());
        o.movable(atEnd && s.controls(Position.WHITE), atEnd && s.controls(Position.BLACK));
        MoveReview review = coach.review();
        if (atEnd && help && review != null && review.ply() == g.size() - 1) {
            o.badge = review.type();
            o.badgeSquare = Move.to(review.move());
        }
        if (atEnd && hintStage > 0 && coach.hintMove() != Move.NONE) {
            o.hint = Move.from(coach.hintMove());
            if (hintStage > 1) {
                o.arrow(coach.hintMove(), BoardView.BEST_ARROW);
            }
        }
        int move = board.render(ui, b, atEnd ? g.position() : g.positionAt(ply), o);
        if (move != Move.NONE) {
            s.play(move);
            live = true;
        }
        PlayerStrip.render(ui, new Rect(left, b.bottom() + 2, size, strip), s, bottomSide);
        side(ui, new Rect(b.right() + 20, top + 2, area.right() - b.right() - 20, size + 2 * strip - 4), s);
        keys(ui, g);
    }

    private void keys(Ui ui, ChessGame g) {
        if (ui.keyPressed(GLFW.GLFW_KEY_LEFT)) {
            go(g, ply - 1);
        }
        if (ui.keyPressed(GLFW.GLFW_KEY_RIGHT)) {
            go(g, ply + 1);
        }
        if (ui.keyPressed(GLFW.GLFW_KEY_F)) {
            board.flipped = !board.flipped;
        }
    }

    private void go(ChessGame g, int p) {
        ply = Math.max(0, Math.min(g.size(), p));
        live = ply == g.size();
    }

    private void side(Ui ui, Rect r, GameSession s) {
        Canvas c = ui.c;
        ChessGame g = s.game();
        boolean spectator = s instanceof OnlineSession o && o.isSpectator();
        ui.panel(r);
        Rect in = r.inset(16, 14);
        // Header: kind of game and status
        float x = in.x();
        x += ui.badge(x, in.y() + 9, s.isRanked() ? "RANKED" : switch (s.source()) {
            case AI -> "AI CHAMPION";
            case LOCAL -> "LOCAL GAME";
            default -> "FRIENDLY · UNRATED";
        }, s.isRanked() ? Theme.ACCENT : Theme.BLUE) + 6;
        if (spectator) {
            x += ui.badge(x, in.y() + 9, "WATCHING", Theme.CYAN) + 6;
        }
        ui.badge(x, in.y() + 9, s.control().isUnlimited() ? "NO CLOCK" : s.control().label() + " " + s.control().category().label().toUpperCase(java.util.Locale.ROOT), Theme.MUTED);
        c.label(s.status(), in.x(), in.y() + 24, in.w(), 26, TextStyle.HEADING, g.isOver() ? Theme.ACCENT : Theme.TEXT, Align.LEFT);
        c.label(opening == null ? "Starting position" : opening.name(), in.x(), in.y() + 50, in.w(), 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        c.separator(in.x(), in.y() + 76, in.w(), Theme.BORDER);
        boolean help = s.allowsHelp();
        float actions = spectator ? 74 : s.isOver() ? 128 : 84;
        float notes = help && (Chess.settings().liveCoach || hintStage > 0) ? Math.min(176, in.h() * 0.32f) : 0;
        Rect list = new Rect(in.x() - 6, in.y() + 84, in.w() + 12, in.h() - 84 - actions - notes - 38);
        int clicked = moves.render(ui, list, g, ply, null);
        if (clicked >= 0) {
            go(g, clicked);
        }
        Rect nav = new Rect(in.x(), list.bottom() + 4, in.w(), 30);
        String[] icons = {"chevrons-left", "chevron-left", "chevron-right", "chevrons-right", "flip-vertical-2"};
        String[] tips = {"First position", "Previous move (Left)", "Next move (Right)", "Current position", "Turn the board (F)"};
        for (int i = 0; i < 5; i++) {
            if (ui.iconButton(nav.column(i, 5, 6), icons[i], tips[i])) {
                switch (i) {
                    case 0 -> go(g, 0);
                    case 1 -> go(g, ply - 1);
                    case 2 -> go(g, ply + 1);
                    case 3 -> go(g, g.size());
                    default -> board.flipped = !board.flipped;
                }
            }
        }
        if (notes > 0) {
            notes(ui, new Rect(in.x(), nav.bottom() + 8, in.w(), notes - 12), s);
        }
        actions(ui, in.bottom(actions - 8), s);
    }

    private void notes(Ui ui, Rect r, GameSession s) {
        Canvas c = ui.c;
        c.round(r.x(), r.y(), r.w(), r.h(), 8, 0xFF16181E);
        Rect in = r.inset(12, 9);
        String title;
        String text;
        int color = Theme.ACCENT;
        MoveReview review = coach.review();
        if (hintStage > 0) {
            title = coach.isSearchingHint() ? "Looking for a good move…" : "Hint";
            text = coach.hintText() == null ? "" : coach.hintText();
        } else if (coach.isReviewing()) {
            title = "The coach looks at your move…";
            text = "";
        } else if (review != null && coach.explanation() != null) {
            title = coach.explanation().headline();
            color = review.type().color();
            StringBuilder b = new StringBuilder();
            coach.explanation().sections().stream().limit(review.type().isError() ? 4 : 2).forEach(x -> b.append(b.isEmpty() ? "" : "\n").append(x.text()));
            text = b.toString();
        } else {
            title = "Coach";
            text = "Play a move and I will tell you what I think of it.";
        }
        float th = c.paragraphHeight(title, TextStyle.STRONG, in.w());
        float h = th + 3 + (text.isEmpty() ? 0 : c.paragraphHeight(text, TextStyle.SMALL, in.w() - 8));
        ui.beginScroll(coachScroll, in, h);
        c.paragraph(title, in.x(), in.y(), in.w(), TextStyle.STRONG, Colors.mix(color, Theme.TEXT, 0.25f));
        if (!text.isEmpty()) {
            c.paragraph(text, in.x(), in.y() + th + 3, in.w() - 8, TextStyle.SMALL, Theme.MUTED);
        }
        ui.endScroll(coachScroll, in);
    }

    private void actions(Ui ui, Rect r, GameSession s) {
        Rect first = r.top(34);
        Rect second = r.below(42).top(34);
        if (s instanceof OnlineSession o && o.isSpectator()) {
            String text = o.notice() != null ? o.notice() : o.spectators() <= 1 ? "You are the only spectator." : o.spectators() + " people are watching.";
            ui.c.label(text, r.x(), r.y(), r.w(), 20, TextStyle.SMALL, o.notice() != null ? Theme.ACCENT : Theme.MUTED, Align.LEFT);
            if (ui.button(r.below(28).top(36), "Stop watching", "x", Ui.Kind.NORMAL)) {
                Chess.sessions().remove(s);
                ChessScreen.show(Section.ONLINE);
            }
            return;
        }
        if (s.isOver()) {
            boolean stored = s.recordId() != null && !s.recordId().isEmpty();
            double progress = stored ? Chess.reviews().progress(s.recordId()) : -1;
            Rect review = r.top(38);
            if (progress >= 0) {
                ui.c.label("Analysing your game… " + Math.round(progress * 100) + " %", review.x(), review.y(), review.w(), 20, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
                ui.progress(new Rect(review.x(), review.y() + 24, review.w(), 6), (float) progress, Theme.ACCENT);
            } else if (ui.button(review, "Game Review", "scan-search", Ui.Kind.PRIMARY, stored)) {
                Navigation.review(s.recordId());
            }
            Rect row = r.below(46).top(34);
            boolean offered = s instanceof OnlineSession o && o.hasRematchOffer() || s instanceof DirectSession d && d.hasRematchOffer();
            if (ui.button(row.column(0, 2, 8), offered ? "Accept rematch" : "Rematch", "repeat", offered ? Ui.Kind.PRIMARY : Ui.Kind.NORMAL, s.canRematch())) {
                s.rematch();
            }
            if (ui.button(row.column(1, 2, 8), "New game", "plus", Ui.Kind.NORMAL)) {
                Chess.sessions().remove(s);
            }
            if (s.notice() != null) {
                ui.c.label(s.notice(), r.x(), r.y() + 86, r.w(), 20, TextStyle.SMALL, Theme.ACCENT, Align.LEFT);
            }
            return;
        }
        if (s.hasDrawOffer()) {
            ui.c.label("Your opponent offers a draw.", first.x(), first.y(), first.w(), 34, TextStyle.STRONG, Theme.ACCENT, Align.LEFT);
            if (ui.button(second.column(0, 2, 8), "Accept", "handshake", Ui.Kind.PRIMARY)) {
                s.offerDraw();
            }
            if (ui.button(second.column(1, 2, 8), "Decline", "x", Ui.Kind.NORMAL)) {
                s.declineDraw();
            }
            return;
        }
        if (confirmResign) {
            ui.c.label(s.game().size() < 2 ? "Leave this game?" : "Do you really want to resign?", first.x(), first.y(), first.w(), 34, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
            if (ui.button(second.column(0, 2, 8), s.game().size() < 2 ? "Leave" : "Resign", "flag", Ui.Kind.DANGER)) {
                confirmResign = false;
                leave(s);
            }
            if (ui.button(second.column(1, 2, 8), "Keep playing", null, Ui.Kind.NORMAL)) {
                confirmResign = false;
            }
            return;
        }
        if (s.allowsHelp()) {
            if (ui.button(first.column(0, 2, 8), hintStage == 1 && coach.hintMove() != Move.NONE ? "Show the move" : "Hint", "lightbulb", Ui.Kind.NORMAL, s.controls(s.game().sideToMove()))) {
                if (hintStage == 0) {
                    coach.hint();
                }
                hintStage = Math.min(2, hintStage + 1);
            }
            if (ui.button(first.column(1, 2, 8), "Take back", "undo-2", Ui.Kind.NORMAL, s.canTakeBack())) {
                s.takeBack();
                live = true;
            }
        } else {
            Rect line = first;
            if (s instanceof OnlineSession o) {
                Rect button = first.right(34);
                line = first.before(42);
                if (ui.iconButton(button, "message-circle", "Send a reaction")) {
                    ui.open(new ReactionMenu(o, button));
                }
            }
            String text = s.notice() != null ? s.notice() : "Hints and engine are off in games against people.";
            ui.c.label(text, line.x(), line.y(), line.w(), line.h(), TextStyle.SMALL, s.notice() != null ? Theme.ACCENT : Theme.FAINT, Align.LEFT);
        }
        if (ui.button(second.column(0, 2, 8), s.playerSide() < 0 ? "Agree on a draw" : "Offer draw", "handshake", Ui.Kind.NORMAL, s.canOfferDraw())) {
            s.offerDraw();
        }
        if (ui.button(second.column(1, 2, 8), s.game().size() < 2 ? "Leave" : "Resign", "flag", Ui.Kind.NORMAL)) {
            if (Chess.settings().confirmResign) {
                confirmResign = true;
            } else {
                leave(s);
            }
        }
    }

    /** Choice of the fixed phrases that players can send each other. */
    private record ReactionMenu(OnlineSession session, Rect anchor) implements Ui.Overlay {
        @Override
        public Rect area(Ui ui) {
            return new Rect(anchor.right() - 264, anchor.y() - 4 * 38 - 18, 264, 4 * 38 + 12);
        }

        @Override
        public void render(Ui ui) {
            Rect r = area(ui);
            ui.c.shadow(r.x(), r.y() + 4, r.w(), r.h(), 10, 16, 0xA0000000);
            ui.c.round(r.x(), r.y(), r.w(), r.h(), 10, Theme.RAISED);
            Rect in = r.inset(8, 8);
            for (int i = 0; i < Reactions.PHRASES.size(); i++) {
                if (ui.button(in.row(i / 2, 32, 6).column(i % 2, 2, 6), Reactions.phrase(i), null, Ui.Kind.NORMAL)) {
                    session.react(i);
                    ui.close(this);
                }
            }
        }
    }

    private static void leave(GameSession s) {
        boolean remote = s instanceof OnlineSession || s instanceof DirectSession;
        if (s.game().size() < 2 && s.game().result() == GameResult.ONGOING && !remote) {
            Chess.sessions().remove(s);
        } else {
            s.resign();
        }
    }
}
