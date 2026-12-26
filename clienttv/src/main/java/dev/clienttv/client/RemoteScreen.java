package dev.clienttv.client;

import dev.clienttv.browser.PageStatus;
import dev.clienttv.browser.TvPage;
import dev.clienttv.browser.WebAddress;
import dev.clienttv.tv.Tv;
import dev.clienttv.tv.TvManager;
import dev.clienttv.tv.TvPlayer;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/** The remote: the picture of the TV, usable like a touch screen, and its controls. */
public final class RemoteScreen extends Screen {
	private static final int MARGIN = 8;
	private static final int GAP = 4;
	private static final int BUTTON = 20;
	private static final int BAR = 5;

	private record WebKey(String name, int code) {
	}

	private static final Map<Integer, WebKey> KEYS = Map.of(
			GLFW.GLFW_KEY_ENTER, new WebKey("Enter", 13),
			GLFW.GLFW_KEY_KP_ENTER, new WebKey("Enter", 13),
			GLFW.GLFW_KEY_BACKSPACE, new WebKey("Backspace", 8),
			GLFW.GLFW_KEY_DELETE, new WebKey("Delete", 46),
			GLFW.GLFW_KEY_TAB, new WebKey("Tab", 9),
			GLFW.GLFW_KEY_LEFT, new WebKey("ArrowLeft", 37),
			GLFW.GLFW_KEY_UP, new WebKey("ArrowUp", 38),
			GLFW.GLFW_KEY_RIGHT, new WebKey("ArrowRight", 39),
			GLFW.GLFW_KEY_DOWN, new WebKey("ArrowDown", 40));

	private final ClientTv mod;
	private final TvManager manager;
	private final Tv tv;
	private EditBox address;
	private Button power;
	private Button play;
	private Button rewind;
	private Button forward;
	private Button back;
	private Button fill;
	private String typed = "";
	private int pictureX;
	private int pictureY;
	private int pictureWidth;
	private int pictureHeight;
	private int barY;
	private boolean touching;
	private boolean seeking;
	private boolean confirmRemove;

	public RemoteScreen(ClientTv mod, Tv tv) {
		super(Component.translatable("clienttv.remote.title"));
		this.mod = mod;
		this.manager = mod.manager();
		this.tv = tv;
	}

	@Override
	protected void init() {
		confirmRemove = false;
		int content = Math.min(width - MARGIN * 2, 480);
		int rows = MARGIN * 2 + BUTTON * 3 + GAP * 4 + BAR + font.lineHeight + GAP;
		pictureHeight = Math.max(60, Math.min(height - rows, content * 9 / 16));
		pictureWidth = pictureHeight * 16 / 9;
		int left = (width - content) / 2;
		int right = left + content;
		int top = Math.max(MARGIN, (height - rows - pictureHeight) / 2 + MARGIN);

		back = button("clienttv.remote.back", left, top, 40, () -> {
			if (page() != null) page().back();
		});
		button("clienttv.remote.home", left + 40 + GAP, top, 40, () -> open(WebAddress.HOME));
		int addressX = left + (40 + GAP) * 2;
		address = new EditBox(font, addressX, top, right - addressX - 40 - GAP, BUTTON, Component.translatable("clienttv.remote.address"));
		address.setMaxLength(2000);
		address.setHint(Component.translatable("clienttv.remote.address"));
		address.setValue(typed);
		address.setResponder(text -> typed = text);
		addRenderableWidget(address);
		button("clienttv.remote.go", right - 40, top, 40, this::submit);

		pictureX = (width - pictureWidth) / 2;
		pictureY = top + BUTTON + GAP;
		barY = pictureY + pictureHeight + GAP;

		int row = barY + BAR + GAP + font.lineHeight + GAP;
		int column = (content - GAP * 5) / 6;
		power = button("clienttv.remote.turn_on", left, row, column, () -> {
			if (manager.isOn(tv)) manager.turnOff(tv);
			else manager.turnOn(tv);
		});
		rewind = button("clienttv.remote.rewind", left + (column + GAP), row, column, () -> page().seekBy(-10));
		play = button("clienttv.remote.play", left + (column + GAP) * 2, row, column, () -> page().togglePlay());
		forward = button("clienttv.remote.forward", left + (column + GAP) * 3, row, column, () -> page().seekBy(10));
		int volumeX = left + (column + GAP) * 4;
		addRenderableWidget(new Volume(volumeX, row, right - volumeX));

		row += BUTTON + GAP;
		fill = button("clienttv.remote.fill_on", left, row, column, () -> {
			tv.fill = !tv.fill;
			manager.save();
		});
		fill.setTooltip(Tooltip.create(Component.translatable("clienttv.remote.fill.tooltip")));
		button("clienttv.remote.smaller", left + (column + GAP), row, column, () -> resize(-1));
		button("clienttv.remote.bigger", left + (column + GAP) * 2, row, column, () -> resize(1));
		button("clienttv.remote.move", left + (column + GAP) * 3, row, column, () -> place(tv));
		button("clienttv.remote.new", left + (column + GAP) * 4, row, column, () -> place(null));
		addRenderableWidget(Button.builder(Component.translatable("clienttv.remote.remove"), pressed -> {
			if (!confirmRemove) {
				confirmRemove = true;
				pressed.setMessage(Component.translatable("clienttv.remote.remove_confirm"));
				return;
			}
			manager.remove(tv);
			onClose();
		}).bounds(left + (column + GAP) * 5, row, right - left - (column + GAP) * 5, BUTTON).build());
		refresh();
	}

	private Button button(String key, int x, int y, int width, Runnable action) {
		return addRenderableWidget(Button.builder(Component.translatable(key), pressed -> action.run()).bounds(x, y, width, BUTTON).build());
	}

	private TvPage page() {
		TvPlayer player = manager.player(tv);
		return player == null ? null : player.page();
	}

	private void open(String input) {
		manager.open(tv, input);
		typed = "";
		address.setValue("");
		setFocused(null);
	}

	private void submit() {
		if (!address.getValue().isBlank()) open(address.getValue());
	}

	private void resize(int steps) {
		tv.resize(tv.width + steps * Tv.SIZE_STEP);
		manager.save();
	}

	private void place(Tv moved) {
		mod.startPlacement(moved);
		onClose();
	}

	@Override
	public void tick() {
		if (!manager.tvs().contains(tv)) onClose();
		else refresh();
	}

	private void refresh() {
		TvPage page = page();
		boolean video = page != null && page.status().video();
		power.setMessage(Component.translatable(manager.isOn(tv) ? "clienttv.remote.turn_off" : "clienttv.remote.turn_on"));
		play.setMessage(Component.translatable(video && !page.status().paused() ? "clienttv.remote.pause" : "clienttv.remote.play"));
		fill.setMessage(Component.translatable(tv.fill ? "clienttv.remote.fill_on" : "clienttv.remote.fill_off"));
		back.active = page != null;
		play.active = video;
		rewind.active = video;
		forward.active = video;
	}

	// Drawing

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		TvPlayer player = manager.player(tv);
		Identifier picture = player == null ? null : player.picture();
		int right = pictureX + pictureWidth;
		int bottom = pictureY + pictureHeight;
		graphics.fill(pictureX - 1, pictureY - 1, right + 1, bottom + 1, getFocused() == null && picture != null ? 0xFF9AA0AC : 0xFF3A3D45);
		graphics.fill(pictureX, pictureY, right, bottom, 0xFF07080A);
		if (picture != null) {
			graphics.blit(picture, pictureX, pictureY, right, bottom, 0, 1, 0, 1);
		} else {
			Component text = player != null ? Component.translatable("clienttv.message.starting")
					: manager.message(tv) != null ? manager.message(tv) : Component.translatable("clienttv.message.off");
			var lines = font.split(text, pictureWidth - 20);
			int y = pictureY + (pictureHeight - lines.size() * font.lineHeight) / 2;
			for (var line : lines) {
				graphics.drawString(font, line, pictureX + (pictureWidth - font.width(line)) / 2, y, 0xFFC4C7CF);
				y += font.lineHeight;
			}
		}

		PageStatus status = player == null ? PageStatus.EMPTY : player.status();
		graphics.fill(pictureX, barY, right, barY + BAR, 0xFF3A3D45);
		if (status.duration() > 0) {
			int filled = (int) (pictureWidth * Mth.clamp(status.time() / status.duration(), 0, 1));
			graphics.fill(pictureX, barY, pictureX + filled, barY + BAR, 0xFFE5484D);
		}
		int textY = barY + BAR + GAP;
		String time = status.video() ? clock(status.time()) + (status.duration() > 0 ? " / " + clock(status.duration()) : "") : "";
		graphics.drawString(font, time, right - font.width(time), textY, 0xFFC4C7CF);
		String title = font.plainSubstrByWidth(status.title(), pictureWidth - font.width(time) - GAP * 2);
		graphics.drawString(font, title, pictureX, textY, 0xFFFFFFFF);
	}

	private static String clock(double seconds) {
		long total = (long) seconds;
		return total >= 3600
				? String.format(Locale.ROOT, "%d:%02d:%02d", total / 3600, total / 60 % 60, total % 60)
				: String.format(Locale.ROOT, "%d:%02d", total / 60, total % 60);
	}

	// Input

	private boolean overPicture(double x, double y) {
		return x >= pictureX && x < pictureX + pictureWidth && y >= pictureY && y < pictureY + pictureHeight;
	}

	/** Left, top, width and height of the picture on this screen. */
	public int[] pictureBounds() {
		return new int[] {pictureX, pictureY, pictureWidth, pictureHeight};
	}

	private double u(double x) {
		return (x - pictureX) / pictureWidth;
	}

	private double v(double y) {
		return (y - pictureY) / pictureHeight;
	}

	private void seek(double x) {
		TvPage page = page();
		if (page != null && page.status().duration() > 0) page.seekTo(Mth.clamp(u(x), 0, 1) * page.status().duration());
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		TvPage page = page();
		if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && page != null) {
			if (overPicture(event.x(), event.y())) {
				setFocused(null);
				touching = true;
				page.mouse("mouseMoved", u(event.x()), v(event.y()), 0, 0);
				page.mouse("mousePressed", u(event.x()), v(event.y()), 1, doubleClick ? 2 : 1);
				return true;
			}
			if (event.x() >= pictureX && event.x() < pictureX + pictureWidth && event.y() >= barY - 2 && event.y() < barY + BAR + 2) {
				seeking = true;
				seek(event.x());
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			seeking = false;
			if (touching) {
				touching = false;
				if (page() != null) page().mouse("mouseReleased", u(event.x()), v(event.y()), 0, 1);
				return true;
			}
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double deltaX, double deltaY) {
		if (touching && page() != null) {
			page().mouse("mouseMoved", u(event.x()), v(event.y()), 1, 0);
			return true;
		}
		return seeking || super.mouseDragged(event, deltaX, deltaY);
	}

	@Override
	public void mouseMoved(double x, double y) {
		if (!touching && page() != null && overPicture(x, y)) page().mouse("mouseMoved", u(x), v(y), 0, 0);
		super.mouseMoved(x, y);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
		if (page() != null && overPicture(x, y)) {
			page().scroll(u(x), v(y), vertical);
			return true;
		}
		return super.mouseScrolled(x, y, horizontal, vertical);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (address.isFocused() && event.isConfirmation() && event.key() != GLFW.GLFW_KEY_SPACE) {
			submit();
			return true;
		}
		// With no control selected, the keyboard belongs to the page.
		if (getFocused() == null && page() != null && !event.isEscape()) {
			WebKey key = KEYS.get(event.key());
			if (key != null) page().key(key.name(), key.code());
			else if (event.isPaste()) page().type(minecraft.keyboardHandler.getClipboard());
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (getFocused() == null && page() != null) {
			page().type(event.codepointAsString());
			return true;
		}
		return super.charTyped(event);
	}

	@Override
	public void onClose() {
		manager.save();
		super.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private final class Volume extends AbstractSliderButton {
		private Volume(int x, int y, int width) {
			super(x, y, width, BUTTON, CommonComponents.EMPTY, tv.volume);
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.translatable("clienttv.remote.volume", Math.round(value * 100)));
		}

		@Override
		protected void applyValue() {
			tv.volume = (float) value;
		}
	}
}
