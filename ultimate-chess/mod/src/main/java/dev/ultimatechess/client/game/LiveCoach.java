package dev.ultimatechess.client.game;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.core.analysis.GameAnalyzer;
import dev.ultimatechess.core.analysis.MoveReview;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.coach.Explanation;
import dev.ultimatechess.core.coach.MoveExplainer;
import dev.ultimatechess.core.coach.PositionExplainer;
import dev.ultimatechess.core.engine.EngineService;
import dev.ultimatechess.core.engine.Score;
import dev.ultimatechess.core.engine.SearchRequest;
import dev.ultimatechess.core.engine.SearchResult;

/** Comments on a running game against a bot or a friend at the same computer. */
public final class LiveCoach {
    private GameSession session;
    private int ply = -1;
    private EngineService.Job<MoveReview> reviewJob;
    private EngineService.Job<SearchResult> evalJob;
    private EngineService.Job<SearchResult> hintJob;
    private MoveReview review;
    private Explanation explanation;
    private Score whiteScore;
    private int hintMove;
    private String hintText;

    /** Call every frame for the shown session; starts work when the position changed. */
    public void update(GameSession s) {
        int size = s.game().size();
        if (s == session && size == ply) {
            return;
        }
        if (s != session) {
            review = null;
            explanation = null;
            whiteScore = null;
        }
        session = s;
        ply = size;
        hintMove = Move.NONE;
        hintText = null;
        cancel();
        if (!s.allowsHelp()) {
            return;
        }
        ChessGame copy = ChampionSession.copy(s.game());
        boolean coach = Chess.settings().liveCoach;
        if (coach && size > 0 && (s.playerSide() < 0 || (s.game().sideToMove() ^ 1) == s.playerSide())) {
            review = null;
            explanation = null;
            Position before = copy.positionAt(size - 1);
            reviewJob = Chess.analysis().submit(engine -> GameAnalyzer.reviewLastMove(copy, engine, GameAnalyzer.Quality.FAST));
            reviewJob.future().thenAccept(r -> Chess.onClient(() -> {
                if (ply == size && session == s && r != null) {
                    review = r;
                    explanation = MoveExplainer.explain(before, r, Chess.settings().coachLevel);
                }
            }));
        } else if (size == 0) {
            review = null;
            explanation = null;
        }
        if (Chess.settings().showEvaluation && !s.isOver()) {
            int sign = copy.sideToMove() == Position.WHITE ? 1 : -1;
            evalJob = Chess.analysis().search(SearchRequest.of(copy, 13, 500, 1), null);
            evalJob.future().thenAccept(r -> Chess.onClient(() -> {
                if (ply == size && session == s && r != null && r.score() != null) {
                    whiteScore = sign > 0 ? r.score() : r.score().negate();
                }
            }));
        }
    }

    public void cancel() {
        for (EngineService.Job<?> j : new EngineService.Job<?>[]{reviewJob, evalJob, hintJob}) {
            if (j != null) {
                j.cancel();
            }
        }
        reviewJob = null;
        evalJob = null;
        hintJob = null;
    }

    /** Looks for a good move. The first request explains the idea, the second one shows the move. */
    public void hint() {
        if (session == null || session.isOver() || hintJob != null && !hintJob.future().isDone()) {
            return;
        }
        int size = ply;
        Position pos = session.game().position().copy();
        hintJob = Chess.engine().search(SearchRequest.of(ChampionSession.copy(session.game()), 15, 900, 1), null);
        hintJob.future().thenAccept(r -> Chess.onClient(() -> {
            if (ply == size && r != null && r.bestMove() != Move.NONE) {
                hintMove = r.bestMove();
                hintText = PositionExplainer.hint(pos, hintMove);
            }
        }));
    }

    public boolean isSearchingHint() {
        return hintJob != null && !hintJob.future().isDone();
    }

    public int hintMove() {
        return hintMove;
    }

    public String hintText() {
        return hintText;
    }

    public MoveReview review() {
        return review;
    }

    public Explanation explanation() {
        return explanation;
    }

    public boolean isReviewing() {
        return reviewJob != null && !reviewJob.future().isDone();
    }

    /** Latest evaluation from White's point of view, or null. */
    public Score whiteScore() {
        return whiteScore;
    }
}
