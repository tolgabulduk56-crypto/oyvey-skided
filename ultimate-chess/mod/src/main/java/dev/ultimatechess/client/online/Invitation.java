package dev.ultimatechess.client.online;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.core.chess.TimeControl;
import java.util.ArrayList;
import java.util.List;

/**
 * An open invitation to a friendly game.
 *
 * @param rating other player's rating, 0 when unknown
 * @param color  side of the local player: 0 white, 1 black, 2 random
 * @param direct sent as a private chat message instead of through a chess server
 */
public record Invitation(String id, String player, int rating, TimeControl control, int color, boolean incoming, boolean direct) {
    public static List<Invitation> all() {
        List<Invitation> all = new ArrayList<>(Chess.online().invitations());
        all.addAll(Chess.direct().invitations());
        return all;
    }

    public void answer(boolean accept) {
        if (direct) {
            Chess.direct().answer(this, accept);
        } else {
            Chess.online().answer(this, accept);
        }
    }

    public void cancel() {
        if (direct) {
            Chess.direct().cancel(this);
        } else {
            Chess.online().cancel(this);
        }
    }

    public String describe() {
        return (control.isUnlimited() ? "No clock" : control.label() + " " + control.category().label()) + (color == 0 ? " · you have White" : color == 1 ? " · you have Black" : " · random colors");
    }
}
