package dev.ultimatechess.client.game;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.online.DirectSession;
import dev.ultimatechess.client.online.OnlineSession;
import dev.ultimatechess.client.sound.Sounds;
import dev.ultimatechess.core.chess.ChessGame;
import dev.ultimatechess.core.chess.GameResult;
import dev.ultimatechess.core.chess.Move;
import dev.ultimatechess.core.chess.Position;
import dev.ultimatechess.core.library.GameRecord;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** All games on this computer: ticks them, plays their sounds and stores them when they end. */
public final class Sessions {
    private final List<GameSession> sessions = new ArrayList<>();
    private final Map<GameSession, Integer> heard = new HashMap<>();
    private GameSession current;
    private long time;
    private long lastNanos = System.nanoTime();

    /** Milliseconds that passed while games could be played. */
    public long time() {
        advance();
        return time;
    }

    private void advance() {
        long now = System.nanoTime();
        long passed = (now - lastNanos) / 1_000_000;
        if (passed > 0) {
            lastNanos += passed * 1_000_000;
            if (!Minecraft.getInstance().isPaused()) {
                time += passed;
            }
        }
    }

    /** The game shown on the Play page, or null. */
    public GameSession current() {
        return current;
    }

    public List<GameSession> all() {
        return List.copyOf(sessions);
    }

    /** Starts a game and shows it on the Play page. */
    public void start(GameSession s) {
        if (current != null && current != s && Chess.boards().boardOf(current) == null && !(current.isOver())) {
            current.close();
        }
        add(s);
        current = s;
        Sounds.START.play(0.8f, 1);
    }

    public void add(GameSession s) {
        if (!sessions.contains(s)) {
            sessions.add(s);
            heard.put(s, s.game().size());
        }
    }

    public void focus(GameSession s) {
        current = s;
    }

    /** Continues with a new game on the same board. */
    public void replace(GameSession old, GameSession next) {
        Chess.boards().replace(old, next);
        old.close();
        if (current == old) {
            current = next;
        }
        add(next);
        Sounds.START.play(0.8f, 1);
    }

    public void remove(GameSession s) {
        s.close();
        sessions.remove(s);
        heard.remove(s);
        if (current == s) {
            current = null;
        }
        Chess.boards().replace(s, null);
    }

    public void tick() {
        advance();
        for (GameSession s : List.copyOf(sessions)) {
            s.tick();
            sounds(s);
            if (s.isOver() && s.recordId == null) {
                finished(s);
            }
            if (s.isClosed() && s != current && Chess.boards().boardOf(s) == null) {
                sessions.remove(s);
                heard.remove(s);
            }
        }
    }

    private void sounds(GameSession s) {
        ChessGame g = s.game();
        Integer before = heard.put(s, g.size());
        boolean ended = s.isOver() && s.recordId == null;
        if (before != null && before < g.size()) {
            moveSound(g.positionAt(g.size() - 1), g.lastMove(), Chess.boards().soundPosition(s));
        }
        if (ended && g.result() != GameResult.ABORTED) {
            double score = s.playerSide() < 0 ? -1 : g.result().scoreFor(s.playerSide());
            (score < 0 || score == 1 ? Sounds.WIN : score == 0 ? Sounds.LOSS : Sounds.DRAW).play(0.9f, 1);
        }
    }

    /** Plays the sound that belongs to a move. */
    public static void moveSound(Position before, int move, Vec3 at) {
        if (move == Move.NONE) {
            return;
        }
        Sounds s = before.givesCheck(move) ? Sounds.CHECK : before.isCastling(move) ? Sounds.CASTLE : Move.promotion(move) != 0 ? Sounds.PROMOTE
                : before.isCapture(move) ? Sounds.CAPTURE : Sounds.MOVE;
        float pitch = 0.95f + (float) Math.random() * 0.1f;
        if (at == null) {
            s.play(1, pitch);
        } else {
            s.play(at, 1.2f, pitch);
        }
    }

    private void finished(GameSession s) {
        ChessGame g = s.game();
        if (g.result() == GameResult.ABORTED || g.size() < 2 || !s.isStored()) {
            s.recordId = "";
            return;
        }
        GameRecord r = s.record();
        s.recordId = r.id();
        Chess.reviews().add(r, Chess.settings().autoReview);
    }

    /** Ends what belongs to the world that is being left. The current game and own online games go on. */
    public void leaveWorld() {
        for (GameSession s : List.copyOf(sessions)) {
            boolean online = s.playerSide() >= 0 && !s.isOver() && (s instanceof OnlineSession || s instanceof DirectSession);
            if (Chess.boards().boardOf(s) != null && s != current && !online) {
                remove(s);
            }
        }
    }
}
