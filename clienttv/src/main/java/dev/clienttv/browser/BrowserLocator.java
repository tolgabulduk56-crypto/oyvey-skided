package dev.clienttv.browser;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Finds a Chromium-based browser that is already installed. */
public final class BrowserLocator {
	private BrowserLocator() {
	}

	public static Optional<Path> find(String configured) {
		if (configured != null && !configured.isBlank()) {
			Path path = Path.of(configured.strip());
			return Files.isRegularFile(path) ? Optional.of(path) : Optional.empty();
		}
		return candidates().stream().filter(Files::isRegularFile).findFirst();
	}

	private static List<Path> candidates() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		List<Path> paths = new ArrayList<>();
		if (os.contains("win")) {
			for (String relative : List.of(
					"Google\\Chrome\\Application\\chrome.exe",
					"Microsoft\\Edge\\Application\\msedge.exe",
					"BraveSoftware\\Brave-Browser\\Application\\brave.exe",
					"Chromium\\Application\\chrome.exe")) {
				for (String variable : List.of("ProgramFiles", "ProgramFiles(x86)", "LocalAppData")) {
					String root = System.getenv(variable);
					if (root != null) paths.add(Path.of(root, relative));
				}
			}
		} else if (os.contains("mac")) {
			for (String app : List.of("Google Chrome", "Microsoft Edge", "Brave Browser", "Chromium")) {
				paths.add(Path.of("/Applications/" + app + ".app/Contents/MacOS/" + app));
			}
		} else {
			String search = System.getenv("PATH");
			for (String name : List.of("google-chrome-stable", "google-chrome", "chromium", "chromium-browser", "microsoft-edge", "brave-browser")) {
				if (search == null) break;
				for (String directory : search.split(File.pathSeparator)) {
					if (!directory.isEmpty()) paths.add(Path.of(directory, name));
				}
			}
		}
		return paths;
	}
}
