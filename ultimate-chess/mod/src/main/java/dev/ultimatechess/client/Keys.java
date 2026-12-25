package dev.ultimatechess.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/** Key bindings; all of them can be changed in Minecraft's controls menu. */
public final class Keys {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(UltimateChess.MOD_ID, "chess"));

    public static final KeyMapping MENU = key("menu", GLFW.GLFW_KEY_K);
    public static final KeyMapping PLACE = key("place", GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping VISIBILITY = key("visibility", GLFW.GLFW_KEY_UNKNOWN);
    public static final KeyMapping SIT = key("sit", GLFW.GLFW_KEY_UNKNOWN);

    private Keys() {
    }

    private static KeyMapping key(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(new KeyMapping("key.ultimatechess." + name, InputConstants.Type.KEYSYM, code, CATEGORY));
    }

    static void register() {
        // Loading the class registers the keys.
    }
}
