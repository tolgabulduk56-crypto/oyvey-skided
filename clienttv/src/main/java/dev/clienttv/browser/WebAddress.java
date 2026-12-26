package dev.clienttv.browser;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns what the player types into an address the TV can open. */
public final class WebAddress {
	public static final String HOME = "https://www.youtube.com/";

	private static final Pattern DOMAIN = Pattern.compile("(?i)(localhost|(?:[a-z0-9-]+\\.)+[a-z]{2,})(?::\\d+)?(?:[/?#]\\S*)?");
	private static final Pattern YOUTUBE_SHORT_LINK = Pattern.compile("(?i)https?://youtu\\.be/([\\w-]{6,})(?:\\?(.*))?");
	private static final Pattern YOUTUBE_VERTICAL = Pattern.compile("(?i)https?://(?:www\\.|m\\.)?youtube\\.com/shorts/([\\w-]{6,}).*");

	private WebAddress() {
	}

	/** Web addresses are opened, anything else is searched on YouTube. */
	public static String parse(String input) {
		String text = input == null ? "" : input.strip();
		if (text.isEmpty()) return HOME;
		if (text.regionMatches(true, 0, "http://", 0, 7) || text.regionMatches(true, 0, "https://", 0, 8)) {
			return isValid(text) ? normalize(text) : search(text);
		}
		if (DOMAIN.matcher(text).matches() && isValid("https://" + text)) return normalize("https://" + text);
		return search(text);
	}

	public static String search(String words) {
		return "https://www.youtube.com/results?search_query=" + URLEncoder.encode(words, StandardCharsets.UTF_8);
	}

	/** Only web pages: a saved TV must never open a local file or a browser settings page. */
	public static boolean isWeb(String url) {
		return url != null && (url.startsWith("https://") || url.startsWith("http://")) && isValid(url);
	}

	private static boolean isValid(String url) {
		try {
			String host = URI.create(url.replace(" ", "%20").replace("|", "%7C")).getHost();
			return host != null && !host.isEmpty();
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	private static String normalize(String url) {
		Matcher shortLink = YOUTUBE_SHORT_LINK.matcher(url);
		if (shortLink.matches()) {
			String query = shortLink.group(2);
			return "https://www.youtube.com/watch?v=" + shortLink.group(1) + (query == null || query.isEmpty() ? "" : "&" + query);
		}
		Matcher vertical = YOUTUBE_VERTICAL.matcher(url);
		if (vertical.matches()) return "https://www.youtube.com/watch?v=" + vertical.group(1);
		return url;
	}
}
