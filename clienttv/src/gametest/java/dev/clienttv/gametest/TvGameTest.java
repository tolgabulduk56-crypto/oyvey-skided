package dev.clienttv.gametest;

import com.sun.net.httpserver.HttpServer;
import dev.clienttv.browser.PageStatus;
import dev.clienttv.client.ClientTv;
import dev.clienttv.client.RemoteScreen;
import dev.clienttv.tv.Tv;
import dev.clienttv.tv.TvManager;
import dev.clienttv.tv.TvPlayer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Uses the TVs like a player would, on an official server that does not have the mod. */
public final class TvGameTest implements FabricClientGameTest {
	private static final Logger LOGGER = LoggerFactory.getLogger("ClientTV checks");
	private static final int SECOND = 20;

	private ClientGameTestContext context;
	private VanillaServer server;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		String jar = System.getenv("CLIENTTV_TEST_SERVER");
		if (jar == null) throw new IllegalStateException("CLIENTTV_TEST_SERVER must be the path of the official 1.21.11 server .jar");
		HttpServer site = null;
		try (VanillaServer vanilla = new VanillaServer(Path.of(jar), Path.of("vanilla-server"))) {
			server = vanilla;
			site = serveSite();
			String address = "http://127.0.0.1:" + site.getAddress().getPort() + "/watch.html";
			connect();
			prepareWorld();
			Tv standing = placeStandingTv();
			watch(standing, address);
			controls(standing);
			Tv wall = placeWallTv(address);
			soundFades(standing);
			leaveAndComeBack(standing, wall, address);
			check(!vanilla.log().contains("lost connection: Internal"), "the server kept the player");
		} catch (IOException | InterruptedException e) {
			throw new IllegalStateException(e);
		} finally {
			if (site != null) site.stop(0);
		}
	}

	private static HttpServer serveSite() throws IOException {
		HttpServer site = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		site.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());
		site.createContext("/", exchange -> {
			String name = exchange.getRequestURI().getPath();
			try (exchange; InputStream file = TvGameTest.class.getResourceAsStream("/site" + name)) {
				if (file == null) {
					exchange.sendResponseHeaders(404, -1);
					return;
				}
				byte[] content = file.readAllBytes();
				exchange.getResponseHeaders().set("Content-Type", name.endsWith(".webm") ? "video/webm" : "text/html");
				String range = exchange.getRequestHeaders().getFirst("Range");
				int start = range == null ? 0 : Integer.parseInt(range.replaceAll("bytes=(\\d+)-.*", "$1"));
				exchange.getResponseHeaders().set("Accept-Ranges", "bytes");
				if (range != null) exchange.getResponseHeaders().set("Content-Range", "bytes " + start + "-" + (content.length - 1) + "/" + content.length);
				exchange.sendResponseHeaders(range == null ? 200 : 206, content.length - start);
				exchange.getResponseBody().write(content, start, content.length - start);
			} catch (IOException ignored) {
				// The browser stopped reading, for example after seeking.
			}
		});
		site.start();
		return site;
	}

	// Steps

	private void connect() {
		context.runOnClient(client -> {
			String address = "127.0.0.1:" + VanillaServer.PORT;
			ConnectScreen.startConnecting(new TitleScreen(), client, ServerAddress.parseString(address),
					new ServerData("Vanilla", address, ServerData.Type.OTHER), false, null);
		});
		context.waitFor(client -> client.level != null && client.player != null && client.screen == null, 60 * SECOND);
		context.waitTicks(SECOND);
	}

	private void prepareWorld() {
		server.run("time set noon");
		server.run("weather clear");
		server.run("fill -8 -60 12 8 -50 12 minecraft:smooth_quartz");
		server.run("item replace entity @a weapon.mainhand with minecraft:stone 64");
		stand(0, 0, 25);
	}

	private void stand(double x, double z, double pitch) {
		server.run("tp @a " + x + " -60 " + z + " 0 " + pitch);
		context.waitTicks(SECOND);
	}

	private Tv placeStandingTv() {
		context.getInput().pressKey(GLFW.GLFW_KEY_J);
		context.waitTicks(2);
		check(on(client -> ClientTv.get().placement() != null), "J starts placing a TV when there is none");
		for (int i = 0; i < 3; i++) context.getInput().scroll(1);
		context.waitTicks(3);
		screenshot("1-placing");
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		context.waitTicks(10);
		List<Tv> tvs = on(client -> List.copyOf(manager().tvs()));
		check(tvs.size() == 1, "one TV placed");
		Tv tv = tvs.getFirst();
		check(tv.mount == Tv.Mount.FLOOR && tv.width == 4.5 && tv.yaw % 360 == 180, "standing, resized with the wheel and facing the player: " + tv.mount + " " + tv.width + " " + tv.yaw);
		check(on(client -> client.screen == null), "the click that placed the TV did not open its remote");
		check(on(client -> BlockPos.betweenClosedStream(-4, -60, -4, 4, -58, 8).allMatch(pos -> client.level.getBlockState(pos).isAir())),
				"the click did not place the stone held in hand");
		screenshot("2-placed-off");
		return tv;
	}

	private void watch(Tv tv, String address) {
		stand(0, 0, -2);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		context.waitForScreen(RemoteScreen.class);
		screenshot("3-remote-off");
		openAddress(address);
		waitForVideo(tv);
		context.waitTicks(2 * SECOND);
		screenshot("4-remote-playing");

		TvPlayer player = player(tv);
		long frames = player.page().frameCount();
		long start = System.nanoTime();
		context.waitTicks(3 * SECOND);
		double rate = (player.page().frameCount() - frames) / ((System.nanoTime() - start) / 1.0E9);
		LOGGER.info("Pictures per second: {}", String.format("%.1f", rate));
		check(rate > 5, "the picture moves");
		close();
		context.waitTicks(SECOND);
		screenshot("5-world-playing");
	}

	private void controls(Tv tv) {
		context.getInput().pressKey(GLFW.GLFW_KEY_J);
		context.waitForScreen(RemoteScreen.class);
		context.clickScreenButton("clienttv.remote.pause");
		waitForStatus(tv, "pause", PageStatus::paused);
		context.waitTicks(SECOND / 2);
		double before = status(tv).time();
		context.clickScreenButton("clienttv.remote.forward");
		waitForStatus(tv, "+10 s", status -> Math.abs(status.time() - (before + 10) % 30) < 1.5 || Math.abs(status.time() - 30) < 0.5);
		context.clickScreenButton("clienttv.remote.rewind");
		waitForStatus(tv, "-10 s", status -> Math.abs(status.time() - before) < 1.5 || status.time() < 21);
		context.clickScreenButton("clienttv.remote.play");
		waitForStatus(tv, "play", status -> !status.paused());

		context.clickScreenButton("clienttv.remote.fill_on");
		check(!tv.fill, "full turned off");
		context.waitTicks(SECOND);
		screenshot("6-remote-whole-page");
		touch(800, 108);
		waitForStatus(tv, "link to a new window opens in place", status -> status.url().endsWith("/other.html"));
		context.clickScreenButton("clienttv.remote.back");
		waitForVideo(tv);
		context.waitTicks(SECOND);
		touch(1000, 108);
		context.waitTicks(5);
		context.getInput().typeChars("Hi TV");
		waitForStatus(tv, "typing in the page", status -> status.title().endsWith("typed=Hi TV"));
		screenshot("7-remote-typing");
		touch(80, 395);
		waitFor("the page's full screen button fills the TV", client -> tv.fill);
		context.waitTicks(SECOND);
		screenshot("8-remote-page-fullscreen");
		waitForStatus(tv, "sound at 0.6", status -> status.title().contains("volume=0.60 muted=false"));
		close();
	}

	private Tv placeWallTv(String address) {
		context.getInput().pressKey(GLFW.GLFW_KEY_J);
		context.waitForScreen(RemoteScreen.class);
		context.clickScreenButton("clienttv.remote.new");
		stand(5.5, 9, -10);
		context.getInput().holdMouseFor(GLFW.GLFW_MOUSE_BUTTON_LEFT, 10);
		context.waitTicks(5);
		check(on(client -> ClientTv.get().placement() == null && manager().tvs().size() == 1), "left-click cancels");
		check(on(client -> BlockPos.betweenClosedStream(4, -60, 12, 7, -55, 12).noneMatch(pos -> client.level.getBlockState(pos).isAir())),
				"cancelling breaks no block");

		context.getInput().pressKey(GLFW.GLFW_KEY_J);
		context.waitForScreen(RemoteScreen.class);
		context.clickScreenButton("clienttv.remote.new");
		stand(5.5, 5, -10);
		context.waitTicks(5);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		context.waitTicks(10);
		Tv wall = on(client -> manager().tvs().getLast());
		check(on(client -> manager().tvs().size()) == 2 && wall.mount == Tv.Mount.WALL && Math.abs(wall.z - 11.89) < 0.01, "on the wall: " + wall.mount + " " + wall.z);
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
		context.waitForScreen(RemoteScreen.class);
		openAddress(address);
		waitForVideo(wall);
		close();
		stand(2, -4, 0);
		context.waitTicks(SECOND);
		check(status(wall).video() && player(on(client -> manager().tvs().getFirst())).status().video(), "two TVs play together");
		screenshot("9-two-tvs");
		stand(-10, 8, 10);
		server.run("tp @a -6 -60 0 -40 5");
		context.waitTicks(SECOND);
		screenshot("10-side");
		on(client -> {
			manager().turnOff(wall);
			return null;
		});
		return wall;
	}

	private void soundFades(Tv tv) {
		stand(0, -16, 0);
		waitForStatus(tv, "quieter from far away", status -> {
			double volume = Double.parseDouble(status.title().replaceAll("volume=([\\d.]+).*", "$1"));
			return volume > 0.01 && volume < 0.4;
		});
		stand(0, -50, 0);
		waitForStatus(tv, "silent out of range", status -> status.title().contains("volume=0.00 muted=true"));
		stand(0, 0, 0);
	}

	private void leaveAndComeBack(Tv standing, Tv wall, String address) {
		waitForStatus(standing, "some seconds played", status -> status.time() > 6 && status.time() < 20);
		double left = status(standing).time();
		disconnect();
		waitFor("no browser left after leaving the server", client -> browsers() == 0);

		connect();
		stand(0, 0, 0);
		List<Tv> tvs = on(client -> List.copyOf(manager().tvs()));
		check(tvs.size() == 2 && tvs.getFirst().id.equals(standing.id) && tvs.getLast().id.equals(wall.id), "both TVs are still there");
		check(tvs.getFirst().url.equals(address), "the TV remembers its page: " + tvs.getFirst().url);
		context.getInput().pressKey(GLFW.GLFW_KEY_J);
		context.waitForScreen(RemoteScreen.class);
		context.clickScreenButton("clienttv.remote.turn_on");
		waitForStatus(standing, "resumes around " + left, status -> status.video() && status.time() >= left - 2 && status.time() < left + 12);
		context.clickScreenButton("clienttv.remote.remove");
		context.waitTicks(2);
		check(on(client -> manager().tvs().size()) == 2, "removing asks first");
		context.clickScreenButton("clienttv.remote.remove_confirm");
		context.waitTicks(5);
		check(on(client -> manager().tvs().size()) == 1 && on(client -> client.screen == null), "removed");
		waitFor("no browser left after removing the TV", client -> browsers() == 0);
		disconnect();
	}

	private void disconnect() {
		context.runOnClient(client -> client.disconnectFromWorld(Component.literal("Leaving")));
		context.waitFor(client -> client.level == null, 20 * SECOND);
		context.setScreen(TitleScreen::new);
	}

	// Helpers

	private static TvManager manager() {
		return ClientTv.get().manager();
	}

	private TvPlayer player(Tv tv) {
		return on(client -> manager().player(tv));
	}

	private PageStatus status(Tv tv) {
		TvPlayer player = player(tv);
		return player == null ? PageStatus.EMPTY : player.status();
	}

	private <T> T on(java.util.function.Function<Minecraft, T> action) {
		return context.computeOnClient(action::apply);
	}

	private void openAddress(String address) {
		on(client -> {
			manager().open(currentTv(client), address);
			return null;
		});
	}

	private static Tv currentTv(Minecraft client) {
		Tv.Hit hit = manager().lookedAt(client, 64);
		return hit != null ? hit.tv() : manager().nearest(client.player.getEyePosition(), 64);
	}

	/** Clicks a point of the 1280 x 720 page through the remote. */
	private void touch(int pageX, int pageY) {
		double[] position = on(client -> {
			RemoteScreen screen = (RemoteScreen) client.screen;
			int[] picture = screen.pictureBounds();
			double scale = (double) client.getWindow().getScreenWidth() / client.getWindow().getGuiScaledWidth();
			return new double[] {(picture[0] + pageX / 1280.0 * picture[2]) * scale, (picture[1] + pageY / 720.0 * picture[3]) * scale};
		});
		context.getInput().setCursorPos(position[0], position[1]);
		context.waitTick();
		context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
		context.waitTick();
	}

	private void close() {
		context.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
		context.waitFor(client -> client.screen == null);
	}

	private void waitForVideo(Tv tv) {
		waitForStatus(tv, "video plays", status -> status.video() && !status.paused());
	}

	private void screenshot(String name) {
		context.runOnClient(client -> client.getToastManager().clear());
		context.waitTicks(2);
		context.takeScreenshot(name);
	}

	private void waitForStatus(Tv tv, String what, Predicate<PageStatus> condition) {
		try {
			context.waitFor(client -> manager().player(tv) != null && condition.test(manager().player(tv).status()), 25 * SECOND);
		} catch (AssertionError e) {
			throw new AssertionError("Failed: " + what + ", last state " + status(tv), e);
		}
		LOGGER.info("OK: {}", what);
	}

	private void waitFor(String what, Predicate<Minecraft> condition) {
		try {
			context.waitFor(condition::test, 40 * SECOND);
		} catch (AssertionError e) {
			throw new AssertionError("Failed: " + what, e);
		}
		LOGGER.info("OK: {}", what);
	}

	private static long browsers() {
		return ProcessHandle.current().descendants().filter(process -> process.info().commandLine().orElse("").contains("--user-data-dir")).count();
	}

	private static void check(boolean condition, String what) {
		if (!condition) throw new AssertionError("Failed: " + what);
		LOGGER.info("OK: {}", what);
	}
}
