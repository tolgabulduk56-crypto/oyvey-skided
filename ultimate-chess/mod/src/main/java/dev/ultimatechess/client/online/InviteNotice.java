package dev.ultimatechess.client.online;

import dev.ultimatechess.client.Keys;
import dev.ultimatechess.client.sound.Sounds;
import dev.ultimatechess.client.ui.ChessScreen;
import dev.ultimatechess.client.ui.Section;
import dev.ultimatechess.client.ui.Theme;
import dev.ultimatechess.client.ui.Toasts;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/** Announces an invitation with a sound, a notification and buttons in the chat. */
final class InviteNotice {
    private InviteNotice() {
    }

    static void show(Invitation i) {
        Sounds.NOTIFY.play();
        if (!ChessScreen.isShowing(Section.ONLINE)) {
            Toasts.show("message-circle", i.player() + " invites you", "Friendly game, " + i.describe() + ". Press " + Keys.MENU.getTranslatedKeyMessage().getString() + " to answer.", Theme.ACCENT,
                    () -> Invitation.all().contains(i));
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            mc.gui.getChat().addMessage(Component.literal("[Ultimate Chess] ").withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(i.player() + " invites you to a friendly game: " + i.describe() + "  ").withStyle(ChatFormatting.WHITE))
                    .append(button("[Accept]", ChatFormatting.GREEN, "/chess accept " + i.player(), "Start the game")).append(" ")
                    .append(button("[Decline]", ChatFormatting.RED, "/chess decline " + i.player(), "No, thanks")));
        }
    }

    private static MutableComponent button(String text, ChatFormatting color, String command, String tip) {
        return Component.literal(text).withStyle(s -> s.withColor(color).withClickEvent(new ClickEvent.RunCommand(command)).withHoverEvent(new HoverEvent.ShowText(Component.literal(tip))));
    }
}
