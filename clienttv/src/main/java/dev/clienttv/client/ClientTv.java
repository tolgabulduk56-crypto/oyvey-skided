package dev.clienttv.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.clienttv.tv.Tv;
import dev.clienttv.tv.TvManager;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ClientTv implements ClientModInitializer {
	public static final String ID = "clienttv";
	public static final Logger LOGGER = LoggerFactory.getLogger("ClientTV");
	private static final double CLICK_REACH = 8;
	private static final double KEY_REACH = 64;

	private static ClientTv instance;

	private TvManager manager;
	private KeyMapping remoteKey;
	private Placement placement;
	/** A click used by the mod must not also act on the world while the button stays down. */
	private boolean holdUse;
	private boolean holdAttack;

	public static ClientTv get() {
		return instance;
	}

	@Override
	public void onInitializeClient() {
		instance = this;
		FabricLoader loader = FabricLoader.getInstance();
		Path config = loader.getConfigDir().resolve(ID);
		manager = new TvManager(Config.load(config.resolve("config.json")), config, loader.getGameDir().resolve(ID).resolve("browser"));

		remoteKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.clienttv.remote", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J,
				KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ID, "main"))));
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> manager.shutdown());
		TvRenderer.register(this);
	}

	public TvManager manager() {
		return manager;
	}

	/** Null unless the player is choosing where a TV goes. */
	public Placement placement() {
		return placement;
	}

	public void startPlacement(Tv moved) {
		placement = new Placement(moved);
	}

	private void tick(Minecraft client) {
		manager.tick(client);
		if (!client.options.keyUse.isDown()) holdUse = false;
		if (!client.options.keyAttack.isDown()) holdAttack = false;
		if (client.player == null) {
			placement = null;
			return;
		}
		while (remoteKey.consumeClick()) openRemote(client);
		if (placement != null && client.screen == null) client.player.displayClientMessage(placement.hint(), true);
	}

	private void openRemote(Minecraft client) {
		if (placement != null) {
			endPlacement(client);
			return;
		}
		Tv.Hit hit = manager.lookedAt(client, KEY_REACH);
		Tv tv = hit != null ? hit.tv() : manager.nearest(client.player.getEyePosition(), KEY_REACH);
		if (tv == null) startPlacement(null);
		else client.setScreen(new RemoteScreen(this, tv));
	}

	private void endPlacement(Minecraft client) {
		placement = null;
		client.player.displayClientMessage(net.minecraft.network.chat.Component.empty(), true);
	}

	/** Right click. Returns true when the click was for a TV: nothing is then sent to the server. */
	public boolean onUse(Minecraft client) {
		if (holdUse) return true;
		if (client.player == null) return false;
		if (placement != null) {
			placement.aim(client, 1);
			Tv placed = placement.confirm();
			if (placement.moved() == null) manager.add(placed);
			else manager.save();
			endPlacement(client);
			holdUse = true;
			return true;
		}
		Tv.Hit hit = manager.lookedAt(client, CLICK_REACH);
		if (hit == null) return false;
		holdUse = true;
		client.setScreen(new RemoteScreen(this, hit.tv()));
		return true;
	}

	/** Left click. Cancels the placement. */
	public boolean onAttack(Minecraft client) {
		if (placement != null) {
			endPlacement(client);
			holdAttack = true;
		}
		return holdAttack;
	}

	public boolean onScroll(double amount) {
		if (placement == null || amount == 0) return false;
		placement.resize(Math.signum(amount));
		return true;
	}
}
