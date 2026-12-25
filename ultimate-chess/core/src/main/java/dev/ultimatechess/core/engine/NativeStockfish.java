package dev.ultimatechess.core.engine;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Extracts the Stockfish executable bundled for the current platform. The file is only rewritten when
 * it is missing or differs from the bundled one, which also protects against tampering.
 */
public final class NativeStockfish {
    private static final String RESOURCES = "/assets/ultimatechess/engine/";

    private NativeStockfish() {
    }

    /** File name of the bundled engine for this machine, or null when the platform is not covered. */
    public static String resourceName(String osName, String osArch) {
        String os = osName.toLowerCase(Locale.ROOT);
        String arch = osArch.toLowerCase(Locale.ROOT);
        String cpu = switch (arch) {
            case "amd64", "x86_64", "x64" -> "x64";
            case "aarch64", "arm64" -> "arm64";
            default -> null;
        };
        if (cpu == null) {
            return null;
        }
        if (os.contains("win")) {
            return "stockfish-windows-" + cpu + ".exe";
        }
        if (os.contains("mac") || os.contains("darwin")) {
            return "stockfish-macos-" + cpu;
        }
        return os.contains("linux") ? "stockfish-linux-" + cpu : null;
    }

    /** @throws EngineException when there is no engine for this platform or it cannot be written */
    public static Path extract(Path directory) {
        String name = resourceName(System.getProperty("os.name", ""), System.getProperty("os.arch", ""));
        if (name == null) {
            throw new EngineException("No bundled Stockfish for this platform.");
        }
        try (InputStream in = NativeStockfish.class.getResourceAsStream(RESOURCES + name)) {
            if (in == null) {
                throw new EngineException("Stockfish is missing from the mod file.");
            }
            byte[] bytes = in.readAllBytes();
            Files.createDirectories(directory);
            Path target = directory.resolve(name);
            if (!Files.isRegularFile(target) || !sha256(Files.readAllBytes(target)).equals(sha256(bytes))) {
                Path temp = Files.createTempFile(directory, "engine", ".tmp");
                Files.write(temp, bytes);
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            if (!target.toFile().canExecute() && !target.toFile().setExecutable(true, true)) {
                throw new EngineException("Stockfish could not be made executable.");
            }
            return target;
        } catch (IOException e) {
            throw new EngineException("Could not extract Stockfish: " + e.getMessage(), e);
        }
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
