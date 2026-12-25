package dev.ultimatechess.client.game;

import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.protocol.BoardInfo;
import java.util.Objects;

/** What another player shows on a shared board: a game against the computer, a local game or a replay. */
public final class DemoSource implements BoardSource {
    private BoardInfo.Demo demo;
    private ChessGame game = new ChessGame();

    public DemoSource(BoardInfo.Demo demo) {
        show(demo);
    }

    /** Takes over the next state and keeps the moves both have in common. */
    public void show(BoardInfo.Demo d) {
        boolean same = demo != null && Objects.equals(demo.fen(), d.fen());
        demo = d;
        String[] moves = d.moves().isBlank() ? new String[0] : d.moves().trim().split(" ");
        ChessGame g = same && matches(game, moves) ? game : null;
        if (g == null) {
            g = d.fen() != null && Position.isValidFen(d.fen()) ? new ChessGame(d.fen()) : new ChessGame();
        } else if (g.size() > moves.length) {
            g.takeBack(g.size() - moves.length);
        }
        for (int i = g.size(); i < moves.length; i++) {
            if (!g.play(g.position().parseUci(moves[i]), -1)) {
                break;
            }
        }
        game = g;
    }

    private static boolean matches(ChessGame g, String[] moves) {
        for (int i = 0; i < Math.min(g.size(), moves.length); i++) {
            if (!Move.uci(g.plies().get(i).move()).equals(moves[i])) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ChessGame game() {
        return game;
    }

    @Override
    public String name(int side) {
        return side == Position.WHITE ? demo.white() : demo.black();
    }

    @Override
    public String status() {
        return demo.status();
    }
}
