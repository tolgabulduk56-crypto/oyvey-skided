package dev.ultimatechess.client;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.ultimatechess.client.online.DirectLink;
import dev.ultimatechess.client.online.Invitation;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.world.BoardKind;
import dev.ultimatechess.core.chess.TimeControl;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;

/** The client command {@code /chess}. Nothing of it reaches the Minecraft server. */
final class Commands {
    private Commands() {
    }

    static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) -> register(dispatcher));
    }

    private static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        LiteralArgumentBuilder<FabricClientCommandSource> root = literal("chess").executes(c -> open(ChessScreen.section()));
        for (Section s : Section.values()) {
            root.then(literal("open").then(literal(s.name().toLowerCase(Locale.ROOT)).executes(c -> open(s))));
        }
        for (BoardKind k : BoardKind.values()) {
            root.then(literal("place").then(literal(k.id).executes(c -> place(k, 0))
                    .then(argument("size", FloatArgumentType.floatArg(1, 8)).executes(c -> place(k, FloatArgumentType.getFloat(c, "size"))))));
        }
        root.then(literal("accept").executes(c -> answer(c, null, true)).then(player().executes(c -> answer(c, StringArgumentType.getString(c, "player"), true))));
        root.then(literal("decline").executes(c -> answer(c, null, false)).then(player().executes(c -> answer(c, StringArgumentType.getString(c, "player"), false))));
        root.then(literal("invite").then(player().executes(c -> invite(c, TimeControl.of(10, 0)))
                .then(argument("minutes", IntegerArgumentType.integer(0, 180)).executes(c -> invite(c, TimeControl.of(IntegerArgumentType.getInteger(c, "minutes"), 0)))
                        .then(argument("increment", IntegerArgumentType.integer(0, 180))
                                .executes(c -> invite(c, TimeControl.of(IntegerArgumentType.getInteger(c, "minutes"), IntegerArgumentType.getInteger(c, "increment"))))))));
        root.then(literal("connect").executes(c -> connect(null)).then(argument("address", StringArgumentType.greedyString()).executes(c -> connect(StringArgumentType.getString(c, "address")))));
        root.then(literal("disconnect").executes(c -> {
            Chess.online().disconnect();
            return 1;
        }));
        dispatcher.register(root);
    }

    private static RequiredArgumentBuilder<FabricClientCommandSource, String> player() {
        return argument("player", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(DirectLink.players(), b));
    }

    /** Opens a screen after the chat has closed itself. */
    private static int open(Section s) {
        Minecraft mc = Minecraft.getInstance();
        mc.schedule(() -> ChessScreen.open(s));
        return 1;
    }

    private static int place(BoardKind kind, float size) {
        Minecraft.getInstance().schedule(() -> Chess.boards().placement().start(kind, size));
        return 1;
    }

    private static int answer(CommandContext<FabricClientCommandSource> c, String player, boolean accept) {
        List<Invitation> open = Invitation.all().stream().filter(i -> i.incoming() && (player == null || i.player().equalsIgnoreCase(player))).toList();
        if (open.isEmpty()) {
            c.getSource().sendError(Component.literal("There is no open invitation" + (player == null ? "." : " from " + player + ".")));
            return 0;
        }
        Minecraft.getInstance().schedule(() -> open.getLast().answer(accept));
        return 1;
    }

    private static int invite(CommandContext<FabricClientCommandSource> c, TimeControl control) {
        String name = StringArgumentType.getString(c, "player");
        if (Chess.direct().isAvailable() && Chess.direct().isPresent(name)) {
            Chess.direct().invite(name, control, 2, null);
        } else if (Chess.online().isOnline()) {
            Chess.online().invite(name, control, 2);
        } else {
            c.getSource().sendError(Component.literal(name + " is not on this Minecraft server, and you are not connected to a chess server."));
            return 0;
        }
        c.getSource().sendFeedback(Component.literal("Invitation sent to " + name + " (" + (control.isUnlimited() ? "no clock" : control.label()) + ", friendly)."));
        return 1;
    }

    private static int connect(String address) {
        if (address != null) {
            Chess.settings().server = address.trim();
            Chess.saveSettings();
        }
        Chess.online().connect();
        return 1;
    }
}
