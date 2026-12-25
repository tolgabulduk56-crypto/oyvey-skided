package dev.ultimatechess.client;

import dev.ultimatechess.client.ui.ChessScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public final class UltimateChess implements ClientModInitializer {
    public static final String MOD_ID = "ultimatechess";

    @Override
    public void onInitializeClient() {
        Keys.register();
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Chess.sessions().tick();
            while (Keys.MENU.consumeClick()) {
                ChessScreen.open(ChessScreen.section());
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Chess.shutdown());
    }
}
