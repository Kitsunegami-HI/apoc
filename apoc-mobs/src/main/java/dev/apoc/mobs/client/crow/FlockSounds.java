package dev.apoc.mobs.client.crow;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.crow.CrowFlock;
import dev.apoc.mobs.crow.Ring;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * What a flock sounds like: single calls, now here now there, from where birds of it are, over the murmur of many from the
 * middle. Nothing in it goes round: the murmur is one of several recordings after the other, each beginning before the last has
 * ended, at a pitch of its own. How loud each is, is reckoned here by how far off it is, since vanilla's sounds end at sixteen
 * blocks for each step of loudness.
 */
@EventBusSubscriber(modid = ApocMobs.MODID, value = Dist.CLIENT)
public final class FlockSounds {
    /** Heard no further off than this. */
    private static final double FAR = 90;

    private static final class Voice {
        int call = 20, bed;
        int burst;
        long startled = Long.MIN_VALUE;
        boolean known;
    }

    private static final Map<CrowFlock, Voice> VOICES = new WeakHashMap<>();
    private static final Ring.Bird BIRD = new Ring.Bird();

    private FlockSounds() {}

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) return;
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        for (CrowFlock flock : CrowFlock.seen(level)) sound(mc, level, flock, ear);
    }

    @SubscribeEvent
    static void left(ClientPlayerNetworkEvent.LoggingOut event) {
        CrowFlock.seen(null);
        VOICES.clear();
    }

    private static void sound(Minecraft mc, ClientLevel level, CrowFlock flock, Vec3 ear) {
        CrowFlock.Settings s = flock.settings();
        Vec3 middle = flock.position().add(0, s.height(), 0);
        double wide = Math.max(0, Math.sqrt(Mth.square(ear.x - middle.x) + Mth.square(ear.z - middle.z)) - s.radius()), off = Math.sqrt(wide * wide + Mth.square(ear.y - middle.y));
        Voice voice = VOICES.computeIfAbsent(flock, f -> new Voice());
        if (voice.startled != flock.startled()) {
            // Not one from before it came in sight.
            if (voice.known && level.getGameTime() - flock.startled() < 40) voice.burst = 34;
            voice.startled = flock.startled();
        }
        voice.known = true;
        if (off > FAR) return;
        RandomSource random = level.random;
        float here = share(level, flock, s);
        if (here <= 0) return;
        if (--voice.bed <= 0) {
            voice.bed = 90 + random.nextInt(60);
            play(mc, MobsSounds.CROW_FLOCK.get(), middle.lerp(ear, 0.2), off, 0.55F * Mth.sqrt(here), 0.92F + random.nextFloat() * 0.16F);
        }
        if (voice.burst > 0) {
            voice.burst--;
            // All of them at once, thinning out.
            if (random.nextInt(34) < voice.burst / 2 + 4) call(mc, level, flock, s, ear, random.nextFloat() < 0.75F ? MobsSounds.CROW_ALARM.get() : MobsSounds.CROW_CAW.get(), 1);
            return;
        }
        if (--voice.call > 0) return;
        float each = Mth.clamp(620 / (s.count() * here), 7, 90);
        // Now a few together, now a breath of nothing.
        voice.call = random.nextFloat() < 0.3F ? 2 + random.nextInt(6) : (int) (each * (0.4F + 1.8F * random.nextFloat()));
        call(mc, level, flock, s, ear, random.nextFloat() < 0.2F ? MobsSounds.CROW_SERIES.get() : MobsSounds.CROW_CAW.get(), 0.8F);
    }

    /** How many of them are there, as a share. */
    private static float share(ClientLevel level, CrowFlock flock, CrowFlock.Settings s) {
        int there = 0;
        for (int n = 0; n < s.count(); n++) if (Ring.gone(flock.seed(), n, level.getDayTime(), level.getRainLevel(1), s.always()) < 0.5F) there++;
        return (float) there / s.count();
    }

    private static void call(Minecraft mc, ClientLevel level, CrowFlock flock, CrowFlock.Settings s, Vec3 ear, SoundEvent sound, float loud) {
        int n = level.random.nextInt(s.count());
        float gone = Ring.gone(flock.seed(), n, level.getDayTime(), level.getRainLevel(1), s.always());
        if (gone > 0.4F) return;
        flock.ring().place(n, level.getGameTime(), flock.fright(1), gone, BIRD);
        Vec3 at = flock.position().add(BIRD.x, BIRD.y, BIRD.z);
        // Each bird its own voice.
        play(mc, sound, at, at.distanceTo(ear), loud * (0.6F + 0.4F * level.random.nextFloat()), 0.86F + 0.24F * (n * 37 % 29) / 29F);
    }

    private static void play(Minecraft mc, SoundEvent sound, Vec3 at, double off, float loud, float pitch) {
        float heard = loud * (float) Math.pow(Mth.clamp(1 - off / FAR, 0, 1), 1.3);
        if (heard < 0.01F) return;
        mc.getSoundManager().play(new SimpleSoundInstance(sound.getLocation(), SoundSource.AMBIENT, heard, pitch, RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, at.x, at.y, at.z, false));
    }
}
