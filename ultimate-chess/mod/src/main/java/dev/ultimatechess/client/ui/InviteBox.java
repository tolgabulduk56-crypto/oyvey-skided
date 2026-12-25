package dev.ultimatechess.client.ui;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.gfx.Align;
import dev.ultimatechess.client.gfx.Canvas;
import dev.ultimatechess.client.gfx.TextStyle;
import dev.ultimatechess.client.online.DirectLink;
import dev.ultimatechess.client.online.Invitation;
import dev.ultimatechess.client.world.WorldBoard;
import dev.ultimatechess.core.chess.TimeControl;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Form for an invitation to a friendly game, followed by the open invitations. */
public final class InviteBox {
    private static final List<TimeControl> TIMES = new ArrayList<>(TimeControl.PRESETS);
    private static final List<String> LABELS = new ArrayList<>();

    static {
        TIMES.add(TimeControl.UNLIMITED);
        for (TimeControl t : TIMES) {
            LABELS.add(t.isUnlimited() ? "No clock" : t.label() + "  " + t.category().label());
        }
    }

    private final TextField player = new TextField(18);
    private final Ui.Scroll scroll = new Ui.Scroll();
    private int time = 6;
    private int color = 2;
    private boolean byChat;

    public void render(Ui ui, Rect r) {
        Canvas c = ui.c;
        boolean online = Chess.online().isOnline();
        boolean chat = Chess.direct().isAvailable();
        boolean direct = chat && (byChat || !online);
        ui.panel(r);
        Rect in = r.inset(18, 16);
        c.text("Invite a player", in.x(), in.y(), TextStyle.HEADING, Theme.TEXT);
        ui.badge(in.right() - 132, in.y() + 10, "FRIENDLY · UNRATED", Theme.BLUE);
        float y = 32;
        WorldBoard target = Chess.boards().target();
        if (target != null) {
            c.icon(target.kind().icon, in.x() + 8, in.y() + y + 9, 15, Theme.ACCENT);
            c.label("The game appears on your " + target.kind().title.toLowerCase(Locale.ROOT) + ".", in.x() + 22, in.y() + y, in.w() - 60, 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
            if (ui.iconButton(new Rect(in.right() - 22, in.y() + y - 2, 22, 22), "x", "Play on the screen instead")) {
                Chess.boards().setTarget(null);
            }
            y += 26;
        }
        ui.textField(player, in.below(y).top(36), online && !direct ? "Name of a player on the chess server" : "Name of a player on this Minecraft server", "user");
        y += 44;
        y = suggestions(ui, in, y);
        Rect row = in.below(y).top(34);
        ui.dropdown(row.left(row.w() * 0.44f), LABELS, time, i -> time = i);
        color = ui.segmented(row.after(row.w() * 0.44f + 10), color, "White", "Black", "Random");
        y += 44;
        if (online && chat) {
            byChat = ui.toggle(in.below(y).top(24), "Send as a private message (/msg)", byChat);
            y += 32;
        }
        String name = player.text().trim();
        boolean ready = !name.isEmpty() && (direct ? Chess.direct().isPresent(name) : online);
        if (ui.button(in.below(y).top(38), "Send invitation", "send", Ui.Kind.PRIMARY, ready) || ready && player.submitted()) {
            if (direct) {
                Chess.direct().invite(name, TIMES.get(time), color, target);
            } else {
                Chess.online().invite(name, TIMES.get(time), color);
            }
            player.set("");
        }
        y += 46;
        String note = direct ? "Both of you need this mod. The game runs through private messages on this Minecraft server; no chess server is involved."
                : online ? "The other player has to be connected to the same chess server." : "Join a Minecraft server or connect to a chess server to invite somebody.";
        c.paragraph(note, in.x(), in.y() + y, in.w(), TextStyle.SMALL, Theme.FAINT);
        y += c.paragraphHeight(note, TextStyle.SMALL, in.w()) + 12;
        List<Invitation> open = Invitation.all();
        c.separator(in.x(), in.y() + y, in.w(), Theme.BORDER);
        c.label("Open invitations", in.x(), in.y() + y + 10, in.w(), 18, TextStyle.SMALL_STRONG, Theme.MUTED, Align.LEFT);
        Rect list = in.below(y + 34);
        if (open.isEmpty()) {
            c.label("None at the moment.", list.x(), list.y(), list.w(), 20, TextStyle.SMALL, Theme.FAINT, Align.LEFT);
            return;
        }
        ui.beginScroll(scroll, list, open.size() * 60);
        for (int i = 0; i < open.size(); i++) {
            invitation(ui, new Rect(list.x(), list.y() + i * 60, list.w() - (open.size() * 60 > list.h() ? 12 : 0), 52), open.get(i));
        }
        ui.endScroll(scroll, list);
    }

    private float suggestions(Ui ui, Rect in, float y) {
        Canvas c = ui.c;
        List<String> near = DirectLink.players();
        String typed = player.text().trim().toLowerCase(Locale.ROOT);
        float x = in.x();
        int shown = 0;
        for (String n : near) {
            if (n.equalsIgnoreCase(typed) || !n.toLowerCase(Locale.ROOT).startsWith(typed)) {
                continue;
            }
            float w = c.width(n, TextStyle.SMALL_STRONG) + 20;
            if (x + w > in.right()) {
                break;
            }
            if (ui.button(new Rect(x, in.y() + y, w, 26), n, null, Ui.Kind.NORMAL)) {
                player.set(n);
            }
            x += w + 6;
            shown++;
        }
        return shown == 0 ? y : y + 34;
    }

    private static void invitation(Ui ui, Rect r, Invitation i) {
        Canvas c = ui.c;
        c.round(r.x(), r.y(), r.w(), r.h(), 8, 0xFF16181E);
        float buttons = i.incoming() ? 168 : 84;
        String who = i.player() + (i.rating() > 0 ? " (" + i.rating() + ")" : "");
        c.label((i.incoming() ? "From " : "To ") + who, r.x() + 12, r.y() + 7, r.w() - buttons - 20, 20, TextStyle.STRONG, Theme.TEXT, Align.LEFT);
        c.label(i.describe(), r.x() + 12, r.y() + 27, r.w() - buttons - 20, 18, TextStyle.SMALL, Theme.MUTED, Align.LEFT);
        Rect b = new Rect(r.right() - buttons - 8, r.cy() - 16, buttons, 32);
        if (!i.incoming()) {
            if (ui.button(b, "Cancel", null, Ui.Kind.NORMAL)) {
                i.cancel();
            }
            return;
        }
        if (ui.button(b.column(0, 2, 6), "Accept", null, Ui.Kind.PRIMARY)) {
            i.answer(true);
        }
        if (ui.button(b.column(1, 2, 6), "Decline", null, Ui.Kind.NORMAL)) {
            i.answer(false);
        }
    }

    /** Fills in a name, for example of a player who stands next to the board. */
    public void suggest(String name) {
        player.set(name);
    }
}
