package dev.apoc.raid.collectible;

import dev.apoc.raid.ApocRaid;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Lightweight server-side melody scheduler for musical collectibles (music box, golden phonograph, jeweled music egg).
 * Zero cost when idle; no block entities needed.
 */
@EventBusSubscriber(modid = ApocRaid.MODID)
public final class CollectibleTunes {
    private static final int MAX_ACTIVE = 32;
    private static final List<Playing> ACTIVE = new ArrayList<>();

    private static final class Playing {
        final ServerLevel level;
        final Vec3 pos;
        final SoundEvent sound;
        final float[] pitches;
        final int[] delays;
        final float volume;
        final boolean sparkles;
        int index;
        int wait;

        Playing(ServerLevel level, Vec3 pos, SoundEvent sound, float[] pitches, int[] delays, float volume, boolean sparkles) {
            this.level = level;
            this.pos = pos;
            this.sound = sound;
            this.pitches = pitches;
            this.delays = delays;
            this.volume = volume;
            this.sparkles = sparkles;
        }
    }

    private CollectibleTunes() {}

    public static void play(ServerLevel level, Vec3 pos, SoundEvent sound, float[] pitches, int interval, float volume, boolean sparkles) {
        int[] delays = new int[pitches.length];
        java.util.Arrays.fill(delays, Math.max(1, interval));
        play(level, pos, sound, pitches, delays, volume, sparkles);
    }

    public static void play(ServerLevel level, Vec3 pos, SoundEvent sound, float[] pitches, int[] delays, float volume, boolean sparkles) {
        if (ACTIVE.size() >= MAX_ACTIVE) ACTIVE.removeFirst();
        ACTIVE.add(new Playing(level, pos, sound, pitches, delays, volume, sparkles));
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (ACTIVE.isEmpty()) return;
        Iterator<Playing> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Playing p = it.next();
            if (p.wait > 0) {
                p.wait--;
                continue;
            }
            float pitch = p.pitches[p.index++];
            p.level.playSound(null, p.pos.x, p.pos.y, p.pos.z, p.sound, SoundSource.BLOCKS, p.volume, pitch);
            p.level.sendParticles(ParticleTypes.NOTE, p.pos.x, p.pos.y + 0.45, p.pos.z, 1, 0.15, 0.1, 0.15, 0.5);
            if (p.sparkles) {
                p.level.sendParticles(ParticleTypes.END_ROD, p.pos.x, p.pos.y + 0.35, p.pos.z, 2, 0.2, 0.15, 0.2, 0.01);
            }
            if (p.index >= p.pitches.length) {
                it.remove();
            } else {
                p.wait = Math.max(1, p.delays[p.index - 1]);
            }
        }
    }
}
