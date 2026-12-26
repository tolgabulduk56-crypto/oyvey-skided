package dev.clienttv.browser;

import java.nio.file.Path;
import java.util.List;

/**
 * @param executable browser to run
 * @param profile    folder of the TV's own profile, separate from the player's everyday browser
 * @param hidden     run without any window
 * @param arguments  extra command line arguments
 */
public record BrowserSettings(Path executable, Path profile, boolean hidden, int width, int height, int quality, List<String> arguments) {
}
