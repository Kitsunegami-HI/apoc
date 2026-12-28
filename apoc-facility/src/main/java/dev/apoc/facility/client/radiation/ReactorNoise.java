package dev.apoc.facility.client.radiation;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.reactor.Course;
import dev.apoc.facility.reactor.ReactorPayloads;
import dev.apoc.facility.reactor.ReactorSounds;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * What carries far of a reactor that blows up: the ship's horns before it, and the blast. That comes as sound does, some seventeen blocks a
 * tick, so from afar one sees it first; and from afar it is another sound. Her pipes and the water are {@link FlareNoise}'s.
 */
@EventBusSubscriber(modid = ApocFacility.MODID, value = Dist.CLIENT)
final class ReactorNoise {
    /** Blocks a tick. */
    private static final double SOUND = 17;
    /** So far the horns are heard; so far the blast is heard as it is near by; and so far, and still so loud, from afar. */
    private static final double HORNS = 520, NEAR = 110, FAR = 800, FAINT = 0.4;
    /** An echo of a blast one was not told of in time is not made up for. */
    private static final int LATE = 40;

    /** When each blew up of those that have been heard, or never will be. */
    private static final Map<BlockPos, Long> HEARD = new HashMap<>();
    private static long done;

    private ReactorNoise() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) HEARD.clear();
        if (level == null || mc.isPaused() || ReactorPayloads.known().isEmpty()) return;
        long now = level.getGameTime();
        if (now == done) return;
        done = now;
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        ReactorPayloads.known().forEach((source, known) -> {
            Course course = known.course();
            if (course.horn(now)) {
                for (int i = 0; i < known.sight().horns().size(); i++) {
                    Vec3 at = known.sight().horns().get(i);
                    // Each of them a little lower than the one before.
                    play(mc, ReactorSounds.HORN.get(), at, (float) Math.pow(Math.max(0, 1 - ear.distanceTo(at) / HORNS), 1.4), 1 - 0.045f * i);
                }
            }
            if (!course.gone() || HEARD.getOrDefault(source, Course.NEVER) == course.blown()) return;
            double far = ear.distanceTo(known.sight().pit());
            long takes = Math.round(far / SOUND), since = now - course.blown();
            if (since < takes) return;
            HEARD.put(source, course.blown());
            if (since > takes + LATE || far > FAR) return;
            boolean near = far <= NEAR;
            play(mc, near ? ReactorSounds.BLAST.get() : ReactorSounds.FAR.get(), known.sight().pit(), near ? 1 : (float) Mth.clampedMap(far, NEAR, FAR, 1, FAINT), 1);
        });
    }

    private static void play(Minecraft mc, SoundEvent sound, Vec3 at, float loud, float pitch) {
        if (loud < 0.01f) return;
        mc.getSoundManager().play(new SimpleSoundInstance(sound.getLocation(), SoundSource.BLOCKS, loud, pitch, SoundInstance.createUnseededRandom(), false, 0,
                SoundInstance.Attenuation.NONE, at.x, at.y, at.z, false));
    }
}
