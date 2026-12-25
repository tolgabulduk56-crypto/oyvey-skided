package dev.ultimatechess.core.util;

import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Supplier;

/** One JSON document on disk. Writes are atomic, and unreadable files are kept as a backup instead of being lost. */
public final class JsonFile<T> {
    private final Path path;
    private final Class<T> type;
    private final Supplier<T> fallback;

    public JsonFile(Path path, Class<T> type, Supplier<T> fallback) {
        this.path = path;
        this.type = type;
        this.fallback = fallback;
    }

    public Path path() {
        return path;
    }

    public T load() {
        if (Files.isRegularFile(path)) {
            try {
                T value = Json.GSON.fromJson(Files.readString(path), type);
                if (value != null) {
                    return value;
                }
            } catch (IOException | JsonParseException e) {
                try {
                    Files.copy(path, path.resolveSibling(path.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {
                    // the original file is still there
                }
            }
        }
        return fallback.get();
    }

    public void save(T value) throws IOException {
        writeAtomically(path, Json.PRETTY.toJson(value).getBytes(StandardCharsets.UTF_8));
    }

    public static void writeAtomically(Path path, byte[] content) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        Path temp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.write(temp, content);
        try {
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
