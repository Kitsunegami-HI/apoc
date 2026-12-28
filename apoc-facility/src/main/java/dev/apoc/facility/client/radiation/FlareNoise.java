package dev.apoc.facility.client.radiation;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.radiation.Flare;
import dev.apoc.facility.radiation.FlareSounds;
import dev.apoc.facility.radiation.Glow;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.facility.reactor.Course;
import dev.apoc.facility.reactor.ReactorPayloads;
import java.util.IdentityHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * What is heard of a radiation source that shows its flares ({@link Glow}): before it rises its pipes knock, one after the other
 * along the hull; its water boils while it is bright; and at last that dies down. All by {@link Flare}'s clock, so everybody hears
 * the same knock at the same moment, and whoever comes late hears the rest of it. How loud each is it works out itself
 * ({@link Glow#heard}); the game only has it come from where it is. Once it is going to blow up ({@link Course}) they knock without a pause,
 * faster and faster, anywhere along the pipes; and afterwards there is nothing left to knock.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
final class FlareNoise {
    /** How far from the pit the boiling is heard, in blocks. */
    private static final double BOILS = 32;
    /** More ticks than this at once, and the clock has been set: what would have been heard meanwhile is not made up for. */
    private static final int JUMP = 20;
    /** This far back, and it is another clock: a server that lags puts this one's back by less, and nothing is heard twice for that. */
    private static final int BACK = 200;

    /** What a source sounds like now: up to which tick it has been gone through, and its boiling. */
    private static final class Heard {
        long done;
        @Nullable Boiling boiling;
    }

    private static final Map<RadiationSourceBlockEntity, Heard> HEARD = new IdentityHashMap<>();

    private FlareNoise() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) return;
        RadiationSourceBlockEntity.SEEN.removeIf(s -> s.isRemoved() || s.getLevel() != level);
        HEARD.keySet().retainAll(RadiationSourceBlockEntity.SEEN);
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        long now = level.getGameTime();
        for (RadiationSourceBlockEntity source : RadiationSourceBlockEntity.SEEN) {
            RadiationSourceBlockEntity.Shown shown = source.shown();
            if (shown == null) {
                HEARD.remove(source);
                continue;
            }
            Heard heard = HEARD.computeIfAbsent(source, s -> new Heard());
            if (now - heard.done > JUMP || heard.done - now > BACK) heard.done = now - 1;
            for (; heard.done < now; heard.done++) once(mc, source, shown, heard.done + 1, ear);
            // Also one that the game did not take, muted or with too much else to play: it is not left silent for good.
            if (Boiling.loud(source, shown, now, ear) > 0 && mc.options.getSoundSourceVolume(SoundSource.BLOCKS) > 0 && (heard.boiling == null || heard.boiling.isStopped() || !mc.getSoundManager().isActive(heard.boiling))) {
                heard.boiling = new Boiling(source);
                mc.getSoundManager().play(heard.boiling);
            }
        }
    }

    /** What begins at that moment. */
    private static void once(Minecraft mc, RadiationSourceBlockEntity source, RadiationSourceBlockEntity.Shown shown, long time, Vec3 ear) {
        Glow glow = shown.glow();
        Course course = ReactorPayloads.course(source.getBlockPos());
        if (course.gone()) return;
        if (course.omen(time)) {
            int which = course.knock(time);
            if (which < 0 || glow.pipes().isEmpty()) return;
            // Here and there, the same for everybody.
            double along = Math.floorMod(which * 0x9E3779B1, 1000) / 1000.0;
            play(mc, FlareSounds.KNOCK.get(), glow, ear, glow.along(along), 0.7f + 0.3f * (which * 7 % 10) / 9, 0.92f + 0.16f * (which * 3 % 10) / 9 + 0.12f * (float) course.white(time));
            return;
        }
        Flare.Knock knock = glow.pipes().isEmpty() ? null : shown.flare().knock(time);
        if (knock != null) {
            Vec3 at = glow.along(knock.along());
            // No two pipes ring alike.
            play(mc, FlareSounds.KNOCK.get(), glow, ear, at, knock.hard(), 0.92f + 0.16f * (knock.which() * 7 % 10) / 9);
        }
        if (course.stays() == Course.NEVER && shown.flare().fades(time)) play(mc, FlareSounds.FADE.get(), glow, ear, glow.pit(), 1, 1);
    }

    private static void play(Minecraft mc, SoundEvent sound, Glow glow, Vec3 ear, Vec3 at, float hard, float pitch) {
        float loud = (float) glow.heard(ear, at) * hard;
        if (loud < 0.01f) return;
        mc.getSoundManager().play(new SimpleSoundInstance(sound.getLocation(), SoundSource.BLOCKS, loud, pitch, SoundInstance.createUnseededRandom(), false, 0,
                SoundInstance.Attenuation.NONE, at.x, at.y, at.z, false));
    }

    /** The water, as long as the light stands over it and somebody is near. */
    private static final class Boiling extends AbstractTickableSoundInstance {
        private final RadiationSourceBlockEntity source;

        Boiling(RadiationSourceBlockEntity source) {
            super(FlareSounds.BOIL.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.source = source;
            looping = true;
            delay = 0;
            attenuation = Attenuation.NONE;
            tick();
        }

        static float loud(RadiationSourceBlockEntity source, RadiationSourceBlockEntity.Shown shown, long time, Vec3 ear) {
            double near = 1 - ear.distanceTo(shown.glow().pit()) / BOILS;
            return near <= 0 ? 0 : (float) (near * Math.sqrt(ReactorPayloads.course(source.getBlockPos()).share(time, shown.flare())));
        }

        @Override
        public void tick() {
            Minecraft mc = Minecraft.getInstance();
            RadiationSourceBlockEntity.Shown shown = source.isRemoved() || source.getLevel() != mc.level ? null : source.shown();
            volume = shown == null ? 0 : loud(source, shown, mc.level.getGameTime(), mc.gameRenderer.getMainCamera().getPosition());
            // With the blocks turned down to nothing the game lets go of it and still calls it active: so it stops by itself.
            if (volume <= 0 || mc.options.getSoundSourceVolume(SoundSource.BLOCKS) <= 0) {
                stop();
                return;
            }
            Vec3 pit = shown.glow().pit();
            x = pit.x;
            y = pit.y;
            z = pit.z;
        }
    }

    @SubscribeEvent
    static void gone(ClientPlayerNetworkEvent.LoggingOut event) {
        HEARD.clear();
        // Leaving a world removes none of its block entities, and they would keep all of it.
        RadiationSourceBlockEntity.SEEN.clear();
    }
}
