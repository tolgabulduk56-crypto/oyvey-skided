package dev.ultimatechess.gametest;

import com.mojang.authlib.GameProfile;
import dev.ultimatechess.core.direct.DirectMessage;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import java.time.Instant;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import net.minecraft.commands.arguments.ArgumentSignatures;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.phys.Vec3;

/** Another player on the Minecraft server, controlled by the test. All methods run on the server thread. */
final class Neighbor {
    final String name;
    private final ServerPlayer player;
    private final EmbeddedChannel channel;
    private final List<DirectMessage> inbox = new ArrayList<>();

    Neighbor(MinecraftServer server, String name, Vec3 at, float yaw) {
        this.name = name;
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name), false);
        player = new ServerPlayer(server, server.overworld(), cookie.gameProfile(), cookie.clientInformation());
        // Nothing goes over a network: whispers are kept, the rest of the world does not matter to Bob.
        Connection connection = new Connection(PacketFlow.SERVERBOUND) {
            @Override
            public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {
                if (packet instanceof ClientboundPlayerChatPacket p && p.chatType().chatType().is(ChatType.MSG_COMMAND_INCOMING)) {
                    DirectMessage m = DirectMessage.parse(p.unsignedContent() != null ? p.unsignedContent().getString() : p.body().content());
                    if (m != null) {
                        inbox.add(m);
                    }
                }
            }
        };
        channel = new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.snapTo(at.x, at.y, at.z, yaw, 20);
        player.setYHeadRot(yaw);
    }

    void leave(MinecraftServer server) {
        server.getPlayerList().remove(player);
        channel.close();
    }

    /** Sends {@code /msg} the way a client without a chat signature does. */
    void whisper(String to, String text) {
        player.connection.handleSignedChatCommand(new ServerboundChatCommandSignedPacket("msg " + to + " " + text, Instant.now(), 0, ArgumentSignatures.EMPTY,
                new LastSeenMessages.Update(0, new BitSet(), LastSeenMessages.Update.IGNORE_CHECKSUM)));
    }

    /** Takes the next message of a kind out of what was whispered to this player, or returns null. */
    <T extends DirectMessage> T poll(Class<T> type) {
        for (DirectMessage m : inbox) {
            if (type.isInstance(m)) {
                inbox.remove(m);
                return type.cast(m);
            }
        }
        return null;
    }
}
