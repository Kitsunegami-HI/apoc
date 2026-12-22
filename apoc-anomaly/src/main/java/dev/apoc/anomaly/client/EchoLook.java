package dev.apoc.anomaly.client;

import dev.apoc.anomaly.AnomalyTags;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.About;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.Echo;
import dev.apoc.fx.client.warp.SpaceWarp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;

/**
 * The echo: nothing to see but the air giving a little where something is heard again. This is its other half, too
 * ({@link Echo}): what people in it are heard to do is kept as it is played, and played again when it is due.
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID, value = Dist.CLIENT)
final class EchoLook implements AnomalyLook {
    /** It keeps no more than this; what is due longer than {@link #LATE} ticks is lost, as whoever heard it was far off. */
    private static final int MOST = 192, LATE = 20;
    /** How long the air gives, in ticks; one place is not stirred again within {@link #APART}. */
    private static final int STIRS = 18, APART = 4;
    /** As loud as this it comes with a gust of its own, not more often than each half second. */
    private static final float LOUD = 0.5f;
    private static final int GUSTS = 10;
    /** What is not said to be a player's has one of the people this near it, or it is the place's own (a fire, water). */
    private static final double BY_HAND = 6;

    private record Heard(long due, Vec3 at, Sound sound, SoundSource source, float volume, float pitch) {}

    private record Stir(long since, Vec3 at, float loud) {}

    private static final class Kept {
        final List<Heard> heard = new ArrayList<>();
        final List<Stir> stirs = new ArrayList<>();
        long since, gust;

        Kept(long since) {
            this.since = since;
        }
    }

    private static final Map<AnomalyEntity, Kept> KEPT = new HashMap<>();
    /** Played this tick: one is not known for what it is before the engine has looked it up. */
    private static final List<SoundInstance> PLAYED = new ArrayList<>();

    /** Last, as others may have put another in its place. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void plays(PlaySoundEvent event) {
        SoundInstance sound = event.getSound();
        Minecraft mc = Minecraft.getInstance();
        if (sound == null || sound instanceof EchoSound || !mc.isSameThread() || mc.level == null || About.in(mc.level).isEmpty()) return;
        if (sound.getSource() == SoundSource.PLAYERS || !sound.isRelative() && (sound.getSource() == SoundSource.BLOCKS || sound.getSource() == SoundSource.NEUTRAL)) PLAYED.add(sound);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null) PLAYED.forEach(sound -> keep(mc.level, mc.player, sound));
        PLAYED.clear();
    }

    private static void keep(Level level, Player listener, SoundInstance played) {
        Sound sound = played.getSound();
        if (sound == null || sound == SoundManager.EMPTY_SOUND || sound == SoundManager.INTENTIONALLY_EMPTY_SOUND || sound.shouldStream() || played.isLooping()) return;
        // A player's own may be played right at their ear, wherever that is (a gun mod does).
        Vec3 at = played.isRelative() ? listener.position() : new Vec3(played.getX(), played.getY(), played.getZ());
        for (AnomalyEntity one : About.in(level)) {
            Echo echo = Echo.of(one).orElse(null);
            if (echo == null || one.outside(at) > 0 || played.getSource() != SoundSource.PLAYERS && !someone(level, at)) continue;
            List<Heard> heard = kept(one).heard;
            if (heard.size() < MOST) heard.add(new Heard(level.getGameTime() + echo.delay(), at, sound, played.getSource(), played.getVolume(), played.getPitch()));
        }
    }

    private static boolean someone(Level level, Vec3 at) {
        return !level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(at, 2 * BY_HAND, 2 * BY_HAND, 2 * BY_HAND), e -> !e.isSpectator() && (e instanceof Player || e.getType().is(AnomalyTags.WARY))).isEmpty();
    }

    private static Kept kept(AnomalyEntity one) {
        return KEPT.computeIfAbsent(one, o -> new Kept(began(o)));
    }

    private static long began(AnomalyEntity one) {
        return one.level().getGameTime() - one.age();
    }

    @Override
    public void tick(AnomalyEntity one) {
        Kept kept = KEPT.get(one);
        Echo echo = Echo.of(one).orElse(null);
        if (kept == null || echo == null) return;
        long now = one.level().getGameTime(), began = began(one);
        // It has begun anew, though it is as calm as before: it was roused, and lets go of all it has. The clocks may be a tick apart.
        boolean roused = began > kept.since + 2;
        kept.since = began;
        kept.stirs.removeIf(s -> now - s.since() > STIRS);
        kept.heard.removeIf(h -> {
            if (!roused && h.due() > now) return false;
            if (now - h.due() <= LATE) again(one, kept, echo, h, now);
            return true;
        });
    }

    private static void again(AnomalyEntity one, Kept kept, Echo echo, Heard heard, long now) {
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        Vec3 at = Echo.across(one, heard.at());
        // Steps are played so softly that at half that nobody would hear them.
        float loud = Mth.sqrt(Mth.clamp(heard.volume(), 0, 1));
        sounds.play(new EchoSound(heard.sound(), heard.source(), loud * echo.volume(), heard.pitch() * 0.92f, at, 16 + Math.round(24 * loud)));
        if (loud >= LOUD && now - kept.gust >= GUSTS) {
            kept.gust = now;
            sounds.play(new SimpleSoundInstance(SoundEvent.createVariableRangeEvent(EchoSound.AGAIN), SoundSource.AMBIENT, loud * echo.volume(), 0.92f + 0.16f * one.level().random.nextFloat(),
                    SoundInstance.createUnseededRandom(), at.x, at.y, at.z));
        }
        if (kept.stirs.stream().noneMatch(s -> now - s.since() < APART && s.at().distanceToSqr(at) < 1)) kept.stirs.add(new Stir(now, at.add(0, 0.5, 0), loud));
    }

    @Override
    public void warps(AnomalyEntity one, float partialTick, Consumer<SpaceWarp> warps) {
        Kept kept = KEPT.get(one);
        if (kept == null) return;
        for (Stir stir : kept.stirs) {
            float t = (one.level().getGameTime() - stir.since() + partialTick) / STIRS;
            if (t >= 1) continue;
            // In, out, and still again.
            float gives = Mth.sin(t * 3 * Mth.PI) * (1 - t) * (1 - t);
            warps.accept(new SpaceWarp(stir.at(), 0.8f + 1.4f * stir.loud(), 0.45f * stir.loud() * gives, 0, 0.8f, 0));
        }
    }

    @Override
    public void gone(AnomalyEntity one) {
        KEPT.remove(one);
    }
}
