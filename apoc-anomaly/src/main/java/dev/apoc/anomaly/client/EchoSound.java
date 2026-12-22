package dev.apoc.anomaly.client;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.mixin.client.ChannelAccessor;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.sound.PlaySoundSourceEvent;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;

/**
 * A sound that was heard, heard again by the echo ({@link EchoLook}): the very same file, whoever's it is (a gun mod's too),
 * but dull and as if in a great empty hall. In the subtitles it is the echo's.
 */
final class EchoSound extends AbstractSoundInstance {
    static final ResourceLocation AGAIN = ApocAnomaly.id("echo.again");
    private final Sound of;

    /** {@code first} again at {@code at}, carrying {@code carries} blocks. */
    EchoSound(Sound first, SoundSource source, float volume, float pitch, Vec3 at, int carries) {
        super(AGAIN, source, SoundInstance.createUnseededRandom());
        this.volume = volume;
        this.pitch = pitch;
        x = at.x;
        y = at.y;
        z = at.z;
        of = new Sound(first.getLocation(), ConstantFloat.of(1), ConstantFloat.of(1), 1, Sound.Type.FILE, false, false, carries) {
            /** As the first has it: some mods keep theirs elsewhere than a sound's name says. */
            @Override
            public ResourceLocation getPath() {
                return first.getPath();
            }
        };
    }

    @Override
    public WeighedSoundEvents resolve(SoundManager manager) {
        WeighedSoundEvents own = super.resolve(manager);
        sound = of;
        return own;
    }

    /** What it is heard through. OpenAL's own, all of it on the sound engine's thread, where these events come. */
    @EventBusSubscriber(modid = ApocAnomaly.MODID, value = Dist.CLIENT)
    static final class Hall {
        /** Of what is above some 5 kHz, how much comes straight; and how much of all goes on into the hall. */
        private static final float DULL = 0.08f, STRAIGHT = 0.7f, INTO = 0.9f, RINGS = 2.6f;
        private static long context;
        private static boolean there;
        private static int hall, dull;

        private Hall() {}

        @SubscribeEvent
        static void plays(PlaySoundSourceEvent event) {
            if (!(event.getSound() instanceof EchoSound) || !built()) return;
            // The source is the sound's alone, and gone with it.
            int source = ((ChannelAccessor) event.getChannel()).apoc_anomaly$source();
            AL10.alSourcei(source, EXTEfx.AL_DIRECT_FILTER, dull);
            AL11.alSource3i(source, EXTEfx.AL_AUXILIARY_SEND_FILTER, hall, 0, EXTEfx.AL_FILTER_NULL);
            AL10.alGetError();
        }

        /** Made the first time, and again in each new context (sounds reloaded, another device). Without it, sounds are only quieter and lower. */
        private static boolean built() {
            long now = ALC10.alcGetCurrentContext();
            if (now == context) return there;
            context = now;
            there = now != 0 && ALC10.alcIsExtensionPresent(ALC10.alcGetContextsDevice(now), "ALC_EXT_EFX");
            if (!there) return false;
            AL10.alGetError();
            dull = EXTEfx.alGenFilters();
            EXTEfx.alFilteri(dull, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
            EXTEfx.alFilterf(dull, EXTEfx.AL_LOWPASS_GAIN, STRAIGHT);
            EXTEfx.alFilterf(dull, EXTEfx.AL_LOWPASS_GAINHF, DULL);
            int reverb = EXTEfx.alGenEffects();
            EXTEfx.alEffecti(reverb, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
            EXTEfx.alEffectf(reverb, EXTEfx.AL_REVERB_DECAY_TIME, RINGS);
            EXTEfx.alEffectf(reverb, EXTEfx.AL_REVERB_DECAY_HFRATIO, 0.4f);
            EXTEfx.alEffectf(reverb, EXTEfx.AL_REVERB_GAIN, INTO);
            EXTEfx.alEffectf(reverb, EXTEfx.AL_REVERB_GAINHF, 0.35f);
            hall = EXTEfx.alGenAuxiliaryEffectSlots();
            EXTEfx.alAuxiliaryEffectSloti(hall, EXTEfx.AL_EFFECTSLOT_EFFECT, reverb);
            // The slot has a copy of it.
            EXTEfx.alDeleteEffects(reverb);
            there = AL10.alGetError() == AL10.AL_NO_ERROR;
            return there;
        }
    }
}
