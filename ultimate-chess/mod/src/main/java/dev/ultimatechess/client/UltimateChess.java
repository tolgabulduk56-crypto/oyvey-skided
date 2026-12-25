package dev.ultimatechess.client;

import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.world.BoardKind;
import dev.ultimatechess.client.world.WorldHud;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.Identifier;

public final class UltimateChess implements ClientModInitializer {
    public static final String MOD_ID = "ultimatechess";

    @Override
    public void onInitializeClient() {
        Keys.register();
        Commands.register();
        Chess.boards().initialize();
        Chess.direct().initialize();
        WorldHud hud = new WorldHud();
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), hud::render);
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Chess.boards().tick(mc);
            Chess.sessions().tick();
            Chess.online().tick();
            Chess.direct().tick();
            while (Keys.PLACE.consumeClick()) {
                Chess.boards().placement().start(BoardKind.WOODEN);
            }
            while (Keys.SIT.consumeClick()) {
                Chess.boards().toggleSeat();
            }
            while (Keys.VISIBILITY.consumeClick()) {
                Chess.settings().enhancedVisibility = !Chess.settings().enhancedVisibility;
                Chess.boards().restyle();
                Chess.saveSettings();
            }
            while (Keys.MENU.consumeClick()) {
                ChessScreen.open(ChessScreen.section());
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Chess.shutdown());
    }
}
