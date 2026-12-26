package dev.clienttv.gametest;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/** Runs before the mod reads its settings. CLIENTTV_TEST_BROWSER can name a browser to use. */
public final class TestSettings implements ModInitializer {
	@Override
	public void onInitialize() {
		String browser = System.getenv("CLIENTTV_TEST_BROWSER");
		if (browser == null) return;
		// The sandbox of the browser cannot run as root inside a container.
		List<String> arguments = "root".equals(System.getProperty("user.name")) ? List.of("--no-sandbox") : List.of();
		Path file = FabricLoader.getInstance().getConfigDir().resolve("clienttv/config.json");
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, new Gson().toJson(Map.of("browserPath", browser, "browserArguments", arguments,
					"hideBrowserWindow", Boolean.getBoolean("clienttv.test.hidden") || System.getenv("CLIENTTV_TEST_HIDDEN") != null)));
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}
}
