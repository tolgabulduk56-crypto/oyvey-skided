package dev.ultimatechess.client.ui.pages;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.game.ChampionSession;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.Colors;
import dev.ultimatechess.client.gfx.Font;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Page;
import dev.ultimatechess.client.ui.Rect;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Ui;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.core.bots.Champion;
import dev.ultimatechess.core.bots.Difficulty;
import dev.ultimatechess.core.bots.StyleProfile;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.chess.TimeControl;
import dev.ultimatechess.core.library.GameFilter;
import dev.ultimatechess.core.library.GameRecord;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/** Choice of an AI opponent and its strength. */
public final class ChampionsPage extends Page {
    private Champion champion = Chess.settings().champion();
    private Difficulty difficulty = Chess.settings().difficulty;
    private int color = 1;
    private int time;
    private final Ui.Scroll scroll = new Ui.Scroll();
    private int[] record = new int[3];
    private String fen;

    /** Position for the next game, or null for the normal start. */
    public void from(String position) {
        fen = position == null || position.equals(Position.START_FEN) ? null : position;
        if (fen != null) {
            color = Position.fromFen(fen).sideToMove() == Position.WHITE ? 0 : 2;
        }
    }

    @Override
    public void opened() {
        champion = Chess.settings().champion();
        difficulty = Chess.settings().difficulty;
        count();
    }

    /** Remembers the opponent for the next time and for the panels of electric boards. */
    private void remember() {
        Chess.settings().champion = champion.id();
        Chess.settings().difficulty = difficulty;
        Chess.saveSettings();
    }

    private void count() {
        record = new int[3];
        GameFilter filter = new GameFilter(champion.botName(), GameFilter.ALL.outcome(), null, GameRecord.Source.AI);
        for (GameRecord r : Chess.library().find(filter)) {
            double s = r.result().scoreFor(Math.max(0, r.playerSide()));
            record[s == 1 ? 0 : s == 0 ? 2 : 1]++;
        }
    }

    /** Round monogram in the champion's color, used instead of a portrait. */
    public static void emblem(Canvas c, Champion ch, float cx, float cy, float r) {
        c.circle(cx, cy, r, Colors.mix(ch.color(), 0xFF000000, 0.55f));
        c.ring(cx, cy, r, Math.max(1.5f, r * 0.08f), ch.color());
        String[] words = ch.fullName().split(" ");
        String initials = words[0].substring(0, 1) + words[words.length - 1].charAt(0);
        TextStyle st = new TextStyle(Font.BOLD, r * 0.86f);
        c.textCentered(initials, cx - c.width(initials, st) / 2, cy, st, Colors.mix(ch.color(), 0xFFFFFFFF, 0.55f));
    }

    @Override
    public void render(Ui ui, Rect area) {
        Canvas c = ui.c;
        WorldBoard target = Chess.boards().target();
        if (fen != null) {
            Rect chip = new Rect(area.right() - 300, area.y() + 2, 300, 34);
            c.label("The game starts from your position.", chip.x(), chip.y(), 206, 34, TextStyle.SMALL, Theme.ACCENT, Align.RIGHT);
            if (ui.button(chip.right(84), "Reset", "x", Ui.Kind.NORMAL)) {
                fen = null;
            }
        }
        ui.title(fen == null ? area : area.before(320), "Play Against Champions", target != null ? "Choose an opponent for the " + target.kind().title.toLowerCase(java.util.Locale.ROOT) + "." : Champion.DISCLAIMER);
        Rect body = area.below(66);
        Rect list = body.left(Math.min(520, body.w() * 0.5f));
        Champion[] all = Champion.values();
        float rowHeight = (list.h() - 4 * 10) / 5;
        for (int i = 0; i < all.length; i++) {
            Champion ch = all[i];
            Rect r = list.row(i / 2, rowHeight, 10).column(i % 2, 2, 10);
            if (ui.card(r, ch == champion, ch)) {
                champion = ch;
                scroll.offset = 0;
                remember();
                count();
            }
            float e = Math.min(25, rowHeight * 0.27f);
            emblem(c, ch, r.x() + 12 + e, r.cy(), e);
            float x = r.x() + 22 + 2 * e;
            TextStyle name = TextStyle.HEADING.size(15);
            c.textCentered(c.ellipsize(ch.fullName(), name, r.right() - x - 6), x, r.cy() - 17, name, Theme.TEXT);
            c.textCentered(c.ellipsize(ch.nickname(), TextStyle.SMALL_STRONG, r.right() - x - 6), x, r.cy() + 3, TextStyle.SMALL_STRONG, ch.color());
            c.textCentered(c.ellipsize(ch.title(), TextStyle.SMALL, r.right() - x - 6), x, r.cy() + 20, TextStyle.SMALL, Theme.MUTED);
        }
        details(ui, body.after(list.w() + 20), target);
    }

    private void details(Ui ui, Rect r, WorldBoard target) {
        Canvas c = ui.c;
        ui.panel(r);
        Rect in = r.inset(20, 16);
        emblem(c, champion, in.x() + 32, in.y() + 32, 32);
        c.text(champion.fullName(), in.x() + 80, in.y() + 4, TextStyle.TITLE, Theme.TEXT);
        c.label(champion.country() + " · " + champion.years() + " · " + champion.peak(), in.x() + 80, in.y() + 34, in.w() - 80, 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        int games = record[0] + record[1] + record[2];
        if (games > 0) {
            c.label("Your score: " + record[0] + " won, " + record[1] + " drawn, " + record[2] + " lost", in.x() + 80, in.y() + 50, in.w() - 80, 18, TextStyle.SMALL, Theme.FAINT, Align.LEFT);
        }
        float setup = 238;
        Rect text = new Rect(in.x(), in.y() + 78, in.w(), in.h() - 78 - setup);
        String style = String.join("\n", champion.tendencies().stream().map(t -> "•  " + t).toList());
        float h = c.paragraphHeight(champion.profile(), TextStyle.BODY, text.w() - 14) + 14 + 5 * 22 + 12 + c.paragraphHeight(style, TextStyle.BODY, text.w() - 14) + 14 + 58;
        ui.beginScroll(scroll, text, h);
        float y = text.y();
        y += c.paragraph(champion.profile(), text.x(), y, text.w() - 14, TextStyle.BODY, Theme.TEXT) + 14;
        for (Object[] bar : bars(champion.style())) {
            c.label((String) bar[0], text.x(), y, 96, 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            ui.progress(new Rect(text.x() + 100, y + 6, text.w() - 120, 6), (Float) bar[1], champion.color());
            y += 22;
        }
        y += 12;
        y += c.paragraph(style, text.x(), y, text.w() - 14, TextStyle.BODY, Theme.MUTED) + 14;
        for (int i = 0; i < 2; i++) {
            c.label(i == 0 ? "As White" : "As Black", text.x(), y, 70, 22, TextStyle.SMALL_STRONG, Theme.FAINT, Align.LEFT);
            c.label(i == 0 ? champion.whiteOpenings() : champion.blackOpenings(), text.x() + 74, y, text.w() - 90, 22, TextStyle.SMALL, Theme.TEXT, Align.LEFT);
            y += 24;
        }
        ui.endScroll(scroll, text);

        Rect s = in.bottom(setup);
        c.separator(s.x(), s.y() + 2, s.w(), Theme.BORDER);
        c.label("Strength", s.x(), s.y() + 12, 120, 18, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
        c.label("Simulated rating about " + difficulty.rating(), s.x(), s.y() + 12, s.w(), 18, TextStyle.SMALL, Theme.FAINT, Align.RIGHT);
        String[] names = java.util.Arrays.stream(Difficulty.values()).map(Difficulty::label).toArray(String[]::new);
        names[2] = "Club";
        Difficulty chosen = Difficulty.values()[ui.segmented(s.below(34).top(34), difficulty.ordinal(), names)];
        if (chosen != difficulty) {
            difficulty = chosen;
            remember();
        }
        Rect row = s.below(82);
        c.label("Your color", row.x(), row.y(), 200, 18, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
        color = ui.segmented(row.below(22).top(34).left(row.w() * 0.55f), color, "White", "Random", "Black");
        Rect t = row.below(22).top(34).after(row.w() * 0.55f + 12);
        c.label("Clock", t.x(), row.y(), 200, 18, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
        List<String> controls = new ArrayList<>(List.of("No clock"));
        TimeControl.PRESETS.forEach(p -> controls.add(p.label() + " " + p.category().label()));
        ui.dropdown(t, controls, time, i -> time = i);
        Rect go = s.bottom(66);
        if (ui.button(go.top(40), "Play against " + champion.fullName().substring(champion.fullName().lastIndexOf(' ') + 1), "swords", Ui.Kind.PRIMARY)) {
            start(target);
        }
        c.label(target != null ? Champion.DISCLAIMER : "Unrated. Hints, take-backs and the coach are available.", go.x(), go.y() + 46, go.w(), 18, TextStyle.CAPTION, Theme.FAINT, Align.CENTER);
    }

    private static List<Object[]> bars(StyleProfile s) {
        return List.of(new Object[]{"Attack", norm(s.attack())}, new Object[]{"Risk", norm((s.sacrifice() + s.complexity()) / 2)},
                new Object[]{"Strategy", norm((s.structure() + s.restriction()) / 1.4)}, new Object[]{"Activity", norm(s.activity())}, new Object[]{"Endgame", norm(s.endgame())});
    }

    private static Float norm(double v) {
        return (float) Math.max(0.06, Math.min(1, 0.32 + v * 0.62));
    }

    private void start(WorldBoard target) {
        int side = color == 1 ? (Math.random() < 0.5 ? Position.WHITE : Position.BLACK) : color == 0 ? Position.WHITE : Position.BLACK;
        TimeControl control = time == 0 ? TimeControl.UNLIMITED : TimeControl.PRESETS.get(time - 1);
        ChampionSession s = new ChampionSession(champion, difficulty, side, control, fen);
        fen = null;
        Chess.boards().attachToTarget(s);
        Chess.sessions().start(s);
        if (target != null) {
            Minecraft.getInstance().setScreen(null);
            Chess.boards().sit(target, side);
        } else {
            ChessScreen.show(Section.PLAY);
        }
    }
}
