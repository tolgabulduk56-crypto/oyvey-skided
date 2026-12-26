package dev.clienttv.tv;

import dev.clienttv.browser.Frame;
import dev.clienttv.browser.PageStatus;
import dev.clienttv.browser.TvPage;
import dev.clienttv.client.ClientTv;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Playback of a TV that is turned on. Game thread only, except {@link #ready}. */
public final class TvPlayer {
	public final Tv tv;
	private final Identifier textureId;
	private ScreenTexture texture;
	private volatile TvPage page;
	private volatile boolean stopped;
	private boolean hasPicture;

	TvPlayer(Tv tv) {
		this.tv = tv;
		this.textureId = Identifier.fromNamespaceAndPath(ClientTv.ID, "screen/" + tv.id.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_"));
	}

	/** Called by the browser thread. Returns false when the TV was turned off meanwhile. */
	synchronized boolean ready(TvPage newPage) {
		if (stopped) return false;
		page = newPage;
		return true;
	}

	/** Returns the page to close, if any. */
	synchronized TvPage stop() {
		stopped = true;
		if (texture != null) {
			Minecraft.getInstance().getTextureManager().release(textureId);
			texture = null;
		}
		hasPicture = false;
		return page;
	}

	public TvPage page() {
		return page;
	}

	public boolean isStarting() {
		return !hasPicture;
	}

	public PageStatus status() {
		TvPage current = page;
		return current == null ? PageStatus.EMPTY : current.status();
	}

	/** Uploads the newest picture, at most once per rendered frame. */
	public void updatePicture() {
		TvPage current = page;
		Frame frame = current == null || stopped ? null : current.takeFrame();
		if (frame == null) return;
		try {
			boolean first = texture == null;
			if (first) texture = new ScreenTexture();
			texture.show(frame);
			if (first) Minecraft.getInstance().getTextureManager().register(textureId, texture);
			hasPicture = true;
		} finally {
			frame.free();
		}
	}

	/** Null until the first picture. */
	public Identifier picture() {
		return hasPicture ? textureId : null;
	}

	/** Remembers the page and position so the TV continues there next time. */
	void remember() {
		PageStatus status = status();
		if (!status.url().isEmpty()) {
			tv.url = status.url();
			tv.time = status.video() && status.duration() > 0 ? status.time() : 0;
		}
	}

	public Component title() {
		String title = status().title();
		return Component.literal(title.isEmpty() ? "…" : title);
	}
}
