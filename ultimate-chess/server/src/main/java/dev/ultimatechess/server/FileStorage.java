package dev.ultimatechess.server;

import com.google.gson.JsonParseException;
import dev.ultimatechess.core.protocol.ServerMessage;
import dev.ultimatechess.core.util.Json;
import dev.ultimatechess.core.util.JsonFile;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Stores players and games as JSON lines. Changes are appended immediately, so a crash loses nothing;
 * the player file is compacted at every start. Games stay on disk and only their index is kept in
 * memory.
 */
public final class FileStorage implements Storage {
    private final Path playersFile;
    private final RandomAccessFile gamesFile;
    private final Map<String, PlayerData> players = new LinkedHashMap<>();
    private final Map<String, String> names = new HashMap<>();
    private final Map<String, Long> gameOffsets = new HashMap<>();
    private final Map<String, List<ServerMessage.HistoryEntry>> histories = new HashMap<>();

    public FileStorage(Path directory) throws IOException {
        Files.createDirectories(directory);
        this.playersFile = directory.resolve("players.jsonl");
        loadPlayers();
        this.gamesFile = new RandomAccessFile(directory.resolve("games.jsonl").toFile(), "rw");
        loadGames();
    }

    private void loadPlayers() throws IOException {
        if (!Files.isRegularFile(playersFile)) {
            return;
        }
        try (BufferedReader in = Files.newBufferedReader(playersFile)) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                try {
                    PlayerData p = Json.GSON.fromJson(line, PlayerData.class);
                    if (p != null && p.id != null) {
                        index(p);
                    }
                } catch (JsonParseException e) {
                    // incomplete last line after a crash
                }
            }
        }
        StringBuilder sb = new StringBuilder();
        for (PlayerData p : players.values()) {
            sb.append(Json.GSON.toJson(p)).append('\n');
        }
        JsonFile.writeAtomically(playersFile, sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private void loadGames() throws IOException {
        long offset = 0;
        long complete = 0;
        gamesFile.seek(0);
        byte[] buffer = new byte[1 << 16];
        java.io.ByteArrayOutputStream line = new java.io.ByteArrayOutputStream();
        int read;
        while ((read = gamesFile.read(buffer)) > 0) {
            for (int i = 0; i < read; i++) {
                offset++;
                if (buffer[i] != '\n') {
                    line.write(buffer[i]);
                    continue;
                }
                try {
                    StoredGame g = Json.GSON.fromJson(line.toString(StandardCharsets.UTF_8), StoredGame.class);
                    if (g != null && g.game() != null) {
                        index(g, complete);
                    }
                } catch (JsonParseException e) {
                    // skip the damaged line
                }
                line.reset();
                complete = offset;
            }
        }
        gamesFile.setLength(complete); // drop a half-written last line
    }

    private void index(PlayerData p) {
        PlayerData old = players.put(p.id, p);
        if (old != null) {
            names.remove(old.name.toLowerCase(Locale.ROOT), old.id);
        }
        names.put(p.name.toLowerCase(Locale.ROOT), p.id);
    }

    private void index(StoredGame g, long offset) {
        ServerMessage.GameInfo i = g.game();
        gameOffsets.put(i.id(), offset);
        int plies = i.moves().isEmpty() ? 0 : i.moves().split(" ").length;
        ServerMessage.HistoryEntry e = new ServerMessage.HistoryEntry(i.id(), g.time(), i.white(), i.black(), i.whiteRating(), i.blackRating(),
                i.base(), i.increment(), i.ranked(), i.result(), i.reason(), plies);
        for (String id : new String[]{g.whiteId(), g.blackId()}) {
            if (id != null) {
                histories.computeIfAbsent(id, k -> new ArrayList<>()).add(e);
            }
        }
    }

    @Override
    public synchronized PlayerData playerById(String id) {
        return players.get(id);
    }

    @Override
    public synchronized PlayerData playerByName(String name) {
        String id = names.get(name.toLowerCase(Locale.ROOT));
        return id == null ? null : players.get(id);
    }

    @Override
    public synchronized Collection<PlayerData> players() {
        return List.copyOf(players.values());
    }

    @Override
    public synchronized void savePlayer(PlayerData player) {
        names.values().removeIf(player.id::equals);
        index(player);
        try {
            Files.writeString(playersFile, Json.GSON.toJson(player) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized void saveGame(StoredGame game) {
        try {
            long offset = gamesFile.length();
            gamesFile.seek(offset);
            gamesFile.write((Json.GSON.toJson(game) + "\n").getBytes(StandardCharsets.UTF_8));
            index(game, offset);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized StoredGame game(String id) {
        Long offset = gameOffsets.get(id);
        if (offset == null) {
            return null;
        }
        try {
            gamesFile.seek(offset);
            String line = gamesFile.readLine(); // ASCII only: names and moves
            return Json.GSON.fromJson(line, StoredGame.class);
        } catch (IOException | JsonParseException e) {
            return null;
        }
    }

    @Override
    public synchronized int gameCount(String playerId) {
        return histories.getOrDefault(playerId, List.of()).size();
    }

    @Override
    public synchronized List<ServerMessage.HistoryEntry> history(String playerId, int offset, int limit) {
        List<ServerMessage.HistoryEntry> all = histories.getOrDefault(playerId, List.of());
        List<ServerMessage.HistoryEntry> out = new ArrayList<>();
        for (int i = all.size() - 1 - Math.max(0, offset); i >= 0 && out.size() < limit; i--) {
            out.add(all.get(i));
        }
        return out;
    }

    @Override
    public synchronized void close() {
        try {
            gamesFile.close();
        } catch (IOException ignored) {
            // nothing left to save
        }
    }
}
