package dev.ultimatechess.client.game;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.engine.EngineService;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.engine.SearchRequest;
import dev.ultimatechess.core.engine.SearchResult;

/** Engine lines for the position on an analysis board. They get better while the position is shown. */
public final class LiveAnalysis {
    private static final int DEPTH = 22;
    private static final long TIME = 6000;

    private String key;
    private int side;
    private EngineService.Job<SearchResult> job;
    private volatile SearchResult result;

    /** Copy of the first moves of a game. */
    public static ChessGame prefix(ChessGame g, int plies) {
        ChessGame copy = new ChessGame(g.startFen());
        for (int i = 0; i < plies; i++) {
            ChessGame.Ply p = g.plies().get(i);
            copy.play(p.move(), p.clockMillis());
        }
        return copy;
    }

    /** Call every frame with the shown position. */
    public void update(ChessGame g, int ply) {
        String now = g.startFen() + ply + (ply == 0 ? "" : g.plies().get(ply - 1).fenAfter());
        if (now.equals(key)) {
            return;
        }
        stop();
        key = now;
        Position p = g.positionAt(ply);
        side = p.sideToMove();
        if (!p.hasLegalMoves()) {
            return;
        }
        String asked = now;
        job = Chess.analysis().search(SearchRequest.of(prefix(g, ply), DEPTH, TIME, 3), r -> {
            if (asked.equals(key)) {
                result = r;
            }
        });
        job.future().thenAccept(r -> Chess.onClient(() -> {
            if (asked.equals(key) && r != null && !r.lines().isEmpty()) {
                result = r;
            }
        }));
    }

    public void stop() {
        if (job != null) {
            job.cancel();
        }
        job = null;
        key = null;
        result = null;
    }

    public boolean isRunning() {
        return job != null && !job.future().isDone();
    }

    /** Best lines for the side to move, or null while nothing is known. */
    public SearchResult result() {
        return result;
    }

    /** Score of a line from White's point of view. */
    public Score white(Score s) {
        return side == Position.WHITE ? s : s.negate();
    }
}
