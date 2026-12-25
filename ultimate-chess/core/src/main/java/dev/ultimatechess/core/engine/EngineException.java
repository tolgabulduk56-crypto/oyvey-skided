package dev.ultimatechess.core.engine;

/** The engine crashed, hung or could not be started. */
public class EngineException extends RuntimeException {
    public EngineException(String message) {
        super(message);
    }

    public EngineException(String message, Throwable cause) {
        super(message, cause);
    }
}
