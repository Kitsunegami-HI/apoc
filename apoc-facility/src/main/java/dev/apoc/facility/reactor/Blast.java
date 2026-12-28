package dev.apoc.facility.reactor;

import dev.apoc.facility.ApocFacility;
import dev.apoc.fx.ScreenFx;
import dev.apoc.fx.ScreenStun;
import dev.apoc.lib.event.AreaStrikeEvent;
import dev.apoc.lib.event.NoiseEvent;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What the blast of a reactor does to all that is there, by how far it is from the pit: players, companions, monsters and bandits alike.
 * Near by it kills, wherever one hides; further off it depends on whether one is in the open; further still it throws everybody over. It
 * goes out as sound does, {@link #PACE} blocks a tick, and until it is through ({@link #TICKS}) all stands as it did: who had a wall before
 * him had it when it came. It is told as a noise and a strike too, for whoever hunts by ear and for hordes that are no entities.
 */
final class Blast {
    static final ResourceLocation KIND = ApocFacility.id("reactor");
    /** What it does to those near by, whom nobody can save; and to those further off, as an explosion. */
    static final ResourceKey<DamageType> CORE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocFacility.id("reactor_core")), WAVE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocFacility.id("reactor_blast"));
    /** So near it kills; so far it hurts who is in the open; and so far it throws one over. In blocks from the pit. */
    static final double DEADLY = 17, OPEN = 45, THROWS = 90;
    static final double PACE = 17;
    static final int TICKS = (int) Math.ceil(THROWS / PACE);
    /**
     * What it does in the open, at {@link #DEADLY} and at {@link #OPEN}: a body with parts (apoc-medical) has some seventy all told. And how
     * far it is heard by whoever hunts by ear.
     */
    private static final float WORST = 80, LEAST = 32, LOUD = 256;

    /** From where it is seen: who has a clear line to one of these is in the open. */
    private final List<Vec3> seen;
    private final Vec3 pit;
    /** Whom it has met. */
    private final Set<Entity> met = Collections.newSetFromMap(new IdentityHashMap<>());

    Blast(Vec3 pit, List<Vec3> seen) {
        this.pit = pit;
        this.seen = seen;
    }

    /** It is heard, by those who are still on their feet, and hordes are thinned by it: once, when it is through. */
    void tell(ServerLevel level) {
        NoiseEvent.post(level, pit, LOUD, KIND, null);
        AreaStrikeEvent.post(level, pit, (float) OPEN, WORST, KIND, null);
    }

    /** It is {@code tick} ticks old: those it meets now. */
    void goOn(ServerLevel level, int tick) {
        double front = Math.min(THROWS, PACE * (tick + 1));
        Explosion as = new Explosion(level, null, pit.x, pit.y, pit.z, (float) OPEN, false, Explosion.BlockInteraction.KEEP, List.of());
        DamageSource core = level.damageSources().source(CORE), wave = level.damageSources().source(WAVE);
        for (Entity e : level.getEntities((Entity) null, AABB.ofSize(pit, 2 * front, 2 * front, 2 * front), e -> e.isAlive() && !e.isSpectator() && !e.ignoreExplosion(as) && !met.contains(e))) {
            double far = Math.sqrt(e.getBoundingBox().distanceToSqr(pit));
            if (far > front) continue;
            met.add(e);
            if (far <= DEADLY) {
                // More than anything has, and no more than can be shared out over a body's parts.
                e.hurt(core, 10_000);
                continue;
            }
            // Further off than that it is all the same: it has grown wide, and goes round what stands there.
            boolean open = far > OPEN || open(level, e, seen);
            if (far <= OPEN && open) e.hurt(wave, hurts(far));
            if (!e.isAlive()) continue;
            throwOver(e, pit, far, open);
            if (e instanceof LivingEntity living) stun(living, far);
        }
    }

    /** What it does to whoever is in the open so {@code far} off. */
    static float hurts(double far) {
        return (float) Mth.clampedMap(far, DEADLY, OPEN, WORST, LEAST);
    }

    static boolean open(ServerLevel level, Entity e, List<Vec3> seen) {
        for (Vec3 from : seen) {
            for (Vec3 to : new Vec3[] {e.getEyePosition(), e.getBoundingBox().getCenter()}) {
                // A chunk between that is not loaded is not loaded for this.
                if (!level.hasChunksAt(BlockPos.containing(from), BlockPos.containing(to))) continue;
                if (level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS) return true;
            }
        }
        return false;
    }

    /** Off its feet, away from the pit; behind a wall only the floor under it jumps. */
    private static void throwOver(Entity e, Vec3 pit, double far, boolean open) {
        Vec3 away = e.position().subtract(pit).multiply(1, 0, 1).normalize();
        double hard = open ? Mth.clampedMap(far, DEADLY, THROWS, 1.9, 0.7) : 0.35;
        e.push(away.x * hard, open ? 0.45 : 0.25, away.z * hard);
        e.hurtMarked = true;
    }

    /** Dazed for some seconds; a player's ears ring, too. */
    private static void stun(LivingEntity e, double far) {
        float hard = (float) Mth.clampedMap(far, DEADLY, THROWS, 1, 0.45);
        e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, Math.round(100 * hard), 3, false, false, false));
        if (!(e instanceof ServerPlayer player)) return;
        ScreenFx.stun(player, ScreenStun.of(hard, Math.round(60 * hard), Math.round(140 * hard)));
        player.playNotifySound(ReactorSounds.RINGING.get(), SoundSource.PLAYERS, hard, 1);
    }

    /** The lid, coming down: whoever is under it. */
    static void crush(ServerLevel level, Vec3 at, float round) {
        for (Entity e : level.getEntities((Entity) null, AABB.ofSize(at.add(0, 1.5, 0), 2 * round, 4, 2 * round), Entity::isAlive)) {
            if (e.position().subtract(at).horizontalDistance() <= round + 0.5) e.hurt(level.damageSources().source(WAVE), WORST);
        }
    }
}
