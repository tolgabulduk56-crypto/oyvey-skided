package dev.ultimatechess.core.protocol;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Identifies "the same place" for players of one Minecraft server without telling the chess server
 * which server that is: only a hash of values known to people who are in that world is sent.
 */
public final class WorldRoom {
    private WorldRoom() {
    }

    public static String key(long hashedSeed, String dimension) {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            byte[] hash = sha.digest(("ucm-world|" + hashedSeed + "|" + dimension).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static boolean isValid(String key) {
        return key != null && key.matches("[0-9a-f]{64}");
    }
}
