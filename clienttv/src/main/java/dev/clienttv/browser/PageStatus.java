package dev.clienttv.browser;

/** What the page of a TV is doing, as last reported by the page itself. */
public record PageStatus(String url, String title, boolean video, boolean paused, double time, double duration) {
	public static final PageStatus EMPTY = new PageStatus("", "", false, true, 0, 0);
}
