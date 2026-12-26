package dev.clienttv.tv;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import dev.clienttv.client.ClientTv;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** The TVs of every world and server, by place, in one file on this computer. */
public final class TvStore {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private final Path file;
	private final Map<String, List<Tv>> places = new TreeMap<>();

	public TvStore(Path file) {
		this.file = file;
		load();
	}

	/** One place is one dimension of one world or server. */
	public List<Tv> at(String place) {
		return places.computeIfAbsent(place, key -> new ArrayList<>());
	}

	private void load() {
		if (!Files.exists(file)) return;
		try {
			Map<String, List<Tv>> read = GSON.fromJson(Files.readString(file), new TypeToken<Map<String, List<Tv>>>() { }.getType());
			if (read == null) return;
			read.forEach((place, tvs) -> {
				if (tvs == null) return;
				List<Tv> valid = new ArrayList<>(tvs);
				valid.removeIf(tv -> Objects.isNull(tv) || !tv.isValid());
				if (!valid.isEmpty()) places.put(place, valid);
			});
		} catch (IOException | JsonParseException e) {
			// Keep the damaged file: the next save would erase it.
			ClientTv.LOGGER.error("Could not read {}, it is kept as a .bak file", file, e);
			try {
				Files.copy(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
			} catch (IOException copyError) {
				ClientTv.LOGGER.error("Could not keep a copy", copyError);
			}
		}
	}

	public void save() {
		Map<String, List<Tv>> used = new TreeMap<>(places);
		used.values().removeIf(List::isEmpty);
		try {
			Files.createDirectories(file.getParent());
			Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temporary, GSON.toJson(used), StandardCharsets.UTF_8);
			Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			ClientTv.LOGGER.error("Could not save the TVs", e);
		}
	}
}
