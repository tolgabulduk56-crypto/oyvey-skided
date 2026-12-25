package dev.ultimatechess.server;

import dev.ultimatechess.core.chess.TimeControl;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

/**
 * Pairs waiting players. Ranked and friendly searches are separate queues; in ranked play the
 * accepted rating difference starts small and grows with the waiting time.
 */
final class Matchmaker {
    /** A waiting player. */
    record Seek(Session session, TimeControl control, boolean ranked, int rating, int deviation, long since) {
        /** Largest rating difference this player accepts; wider for uncertain ratings and after waiting for a while. */
        int range(long now) {
            return (int) Math.min(900, 40 + deviation + (now - since) / 1000 * 15);
        }
    }

    record Pair(Seek a, Seek b) {
    }

    private final List<Seek> queue = new ArrayList<>();

    void add(Seek seek) {
        remove(seek.session());
        queue.add(seek);
    }

    boolean remove(Session session) {
        return queue.removeIf(s -> s.session() == session);
    }

    Seek of(Session session) {
        for (Seek s : queue) {
            if (s.session() == session) {
                return s;
            }
        }
        return null;
    }

    List<Seek> waiting() {
        return queue;
    }

    /**
     * Takes all possible pairs out of the queue, longest waiting players first and each with the
     * closest rating available.
     *
     * @param allowed extra rule for ranked pairs (abuse prevention)
     */
    List<Pair> match(long now, BiPredicate<Session, Session> allowed) {
        List<Pair> out = new ArrayList<>();
        for (int i = 0; i < queue.size(); i++) {
            Seek a = queue.get(i);
            Seek best = null;
            for (int j = i + 1; j < queue.size(); j++) {
                Seek b = queue.get(j);
                if (a.ranked() != b.ranked() || !a.control().equals(b.control())) {
                    continue;
                }
                int gap = Math.abs(a.rating() - b.rating());
                if (a.ranked() && (gap > Math.min(a.range(now), b.range(now)) || !allowed.test(a.session(), b.session()))) {
                    continue;
                }
                if (best == null || gap < Math.abs(a.rating() - best.rating())) {
                    best = b;
                }
            }
            if (best != null) {
                out.add(new Pair(a, best));
                queue.remove(best);
                queue.remove(i--);
            }
        }
        return out;
    }
}
