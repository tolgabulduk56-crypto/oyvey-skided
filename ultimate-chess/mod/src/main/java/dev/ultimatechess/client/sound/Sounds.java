package dev.ultimatechess.client.sound;

import dev.ultimatechess.client.Chess;
import dev.ultimatechess.client.Settings;
import dev.ultimatechess.client.UltimateChess;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** The mod's own sounds. They are played locally and need no registration on a server. */
public enum Sounds {
    CLICK, MOVE, CAPTURE, CHECK, CASTLE, PROMOTE, ILLEGAL, START, WIN, LOSS, DRAW, LOW_TIME, CORRECT, WRONG, NOTIFY, PULSE, SIT;

    private final SoundEvent event = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath(UltimateChess.MOD_ID, name().toLowerCase(Locale.ROOT)));

    public static void click() {
        if (Chess.settings().interfaceSounds) {
            CLICK.play(0.35f, 1);
        }
    }

    public void play() {
        play(1, 1);
    }

    /** Plays without a position, as part of the interface. */
    public void play(float volume, float pitch) {
        Settings s = Chess.settings();
        if (s.volume > 0 && audible(s)) {
            Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(event.location(), SoundSource.UI, volume * s.volume, pitch,
                    SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        }
    }

    /** Plays at a place in the world. */
    public void play(Vec3 at, float volume, float pitch) {
        Settings s = Chess.settings();
        if (s.volume > 0 && audible(s)) {
            Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(event, SoundSource.BLOCKS, volume * s.volume, pitch,
                    SoundInstance.createUnseededRandom(), at.x, at.y, at.z));
        }
    }

    private boolean audible(Settings s) {
        return switch (this) {
            case MOVE, CAPTURE, CHECK, CASTLE, PROMOTE, PULSE -> s.moveSounds;
            case LOW_TIME -> s.clockWarning;
            case CLICK -> s.interfaceSounds;
            default -> true;
        };
    }
}
