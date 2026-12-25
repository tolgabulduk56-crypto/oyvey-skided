package dev.ultimatechess.core.engine;

import java.util.function.Consumer;

/**
 * A chess engine that runs one search at a time. {@link #search} blocks, so it must be called from a
 * worker thread; {@link #stop} may be called from any thread and makes the search return early.
 */
public interface ChessEngine extends AutoCloseable {
    String name();

    /**
     * @param progress receives intermediate results as the search deepens, may be null
     * @throws EngineException when the engine failed; the caller should fall back to another engine
     */
    SearchResult search(SearchRequest request, Consumer<SearchResult> progress);

    void stop();

    /** Clears learned information between unrelated games. */
    void newGame();

    boolean isUsable();

    @Override
    void close();
}
