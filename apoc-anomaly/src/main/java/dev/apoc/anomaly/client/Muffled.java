package dev.apoc.anomaly.client;

import com.mojang.blaze3d.audio.Channel;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.mixin.client.ChannelAccessor;
import dev.apoc.anomaly.mixin.client.SoundEngineAccessor;
import dev.apoc.anomaly.mixin.client.SoundManagerAccessor;
import dev.apoc.anomaly.relic.Shown;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import net.neoforged.neoforge.client.event.sound.PlayStreamingSourceEvent;
import net.neoforged.neoforge.client.event.sound.SoundEngineLoadEvent;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.EXTEfx;

/**
 * What this player hears of the world while they are muffled ({@link Shown#muffled}): quieter, and what is high all but gone,
 * by a filter of the sound card's (OpenAL's EFX) on each sound that plays. Music and what the menus say are not of the
 * world and stay as they are. Put on again every tick, as another mod that filters sounds sets its own as they start.
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID, value = Dist.CLIENT)
final class Muffled {
    /** How much of it comes or goes in a tick. */
    private static final float EASE = 0.08f;
    private static volatile float left = 1;
    /** 0 for none yet. Of the sound engine's thread alone, but for its going with the engine. */
    private static volatile int filter;

    private Muffled() {}

    /** With another sound engine there is nothing left of what the last one had. */
    static void loaded(SoundEngineLoadEvent event) {
        filter = 0;
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        float to = mc.player == null ? 1 : Shown.muffled(mc.player);
        if (left == 1 && to == 1) return;
        left = Mth.approach(left, to, EASE);
        ((SoundEngineAccessor) ((SoundManagerAccessor) mc.getSoundManager()).apoc_anomaly$engine()).apoc_anomaly$playing().forEach((sound, handle) -> {
            if (ofTheWorld(sound)) handle.execute(Muffled::put);
        });
    }

    @SubscribeEvent
    static void starts(PlaySoundSourceEvent event) {
        if (left < 1 && ofTheWorld(event.getSound())) put(event.getChannel());
    }

    @SubscribeEvent
    static void starts(PlayStreamingSourceEvent event) {
        if (left < 1 && ofTheWorld(event.getSound())) put(event.getChannel());
    }

    private static boolean ofTheWorld(SoundInstance sound) {
        // What the echo gives back is as dull already, by a filter of its own.
        return sound.getSource() != SoundSource.MUSIC && sound.getSource() != SoundSource.MASTER && !(sound instanceof EchoSound);
    }

    /** On the sound engine's thread. */
    private static void put(Channel channel) {
        // No such thing on this sound card: it is heard as it is.
        if (AL.getCapabilities().alGenFilters == 0) return;
        float now = left;
        int source = ((ChannelAccessor) channel).apoc_anomaly$source();
        if (now >= 1) {
            AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
        } else {
            if (filter == 0) {
                filter = EXTEfx.alGenFilters();
                EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
            }
            EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAIN, Mth.sqrt(now));
            EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAINHF, now * now * now);
            AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, filter);
        }
        // Whatever it did not like is not for the game to find.
        AL10.alGetError();
    }
}
