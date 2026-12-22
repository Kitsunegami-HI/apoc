package dev.apoc.anomaly.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.ApocAnomaly;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * Ball lightning (球状闪电): it floats round its route, and strikes whoever it touches, and from them whoever is near. It
 * is scattered by that, and gathers again further on. No armour helps against it, and being wet makes it worse. It is
 * nothing but its damage and what is seen of it: the game's own lightning would burn, turn villagers and charge creepers,
 * and even one that is only for show scrapes copper clean and sets off lightning rods.
 *
 * @param speed      how fast it goes round its route, in blocks a second
 * @param sway       how far it drifts about where it was put, with no route, in blocks; on one, a fifth of that
 * @param damage     dealt to whoever touches it
 * @param leaps      to how many more it leaps
 * @param leap       how far it leaps, from it or from one it has struck, in blocks
 * @param leapDamage dealt to those
 * @param wet        both times this, for those who are wet
 */
public record BallLightning(float speed, float sway, float damage, int leaps, float leap, float leapDamage, float wet) implements Behaviour {
    public static final MapCodec<BallLightning> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.floatRange(0, 20).optionalFieldOf("speed", 1.8f).forGetter(BallLightning::speed),
            Codec.floatRange(0, 8).optionalFieldOf("sway", 1f).forGetter(BallLightning::sway),
            Codec.floatRange(0, 1.0e6f).fieldOf("damage").forGetter(BallLightning::damage),
            ExtraCodecs.intRange(0, 32).optionalFieldOf("leaps", 0).forGetter(BallLightning::leaps),
            Codec.floatRange(0, 16).optionalFieldOf("leap", 4f).forGetter(BallLightning::leap),
            Codec.floatRange(0, 1.0e6f).optionalFieldOf("leap_damage", 0f).forGetter(BallLightning::leapDamage),
            Codec.floatRange(0, 100).optionalFieldOf("wet", 1f).forGetter(BallLightning::wet)
    ).apply(i, BallLightning::new));
    public static final ResourceKey<DamageType> STRUCK = ResourceKey.create(Registries.DAMAGE_TYPE, ApocAnomaly.id("struck"));
    /** How far along its route it looks to either side for where it is, in blocks: what rounds the corners off. */
    private static final double ROUNDS = 1;
    private static final int SAMPLES = 8;

    /**
     * One bolt of a strike.
     *
     * @param from   who it leaps from; null for the ball
     * @param touched whether {@code to} touched the ball
     */
    public record Bolt(@Nullable Entity from, Entity to, boolean touched) {}

    @Override
    public MapCodec<BallLightning> codec() {
        return TYPE;
    }

    @Override
    public Vec3 at(AnomalyEntity self, long time) {
        List<Vec3> route = self.placement().route();
        boolean goes = route.size() > 1;
        Vec3 home = goes ? along(route, time * (double) speed / 20) : route.isEmpty() ? self.home() : route.getFirst();
        // Never the same way twice, as these do not go into each other; and no two of them alike.
        double t = time + (self.home().x * 31 + self.home().z * 17) % 1000, far = goes ? sway / 5 : sway;
        return home.add(far * Math.sin(t * 0.031), far * 0.35 * Math.sin(t * 0.053), far * Math.sin(t * 0.023 + 1.3));
    }

    /**
     * {@code distance} blocks along {@code route}, from point to point and from the last back to the first, over and over; at
     * an even speed, slower only as it turns, each corner cut a little: always between the points, never outside of them.
     */
    static Vec3 along(List<Vec3> route, double distance) {
        double all = 0;
        for (int i = 0; i < route.size(); i++) all += route.get(i).distanceTo(route.get((i + 1) % route.size()));
        if (all < 1.0e-3) return route.getFirst();
        // The middle of a stretch of it: straight on a straight line, and a curve round a corner.
        double rounds = Math.min(ROUNDS, all / 8), x = 0, y = 0, z = 0;
        for (int s = 0; s < SAMPLES; s++) {
            double left = distance + rounds * ((s + 0.5) * 2 / SAMPLES - 1);
            left -= Math.floor(left / all) * all;
            Vec3 from = route.getFirst(), at = from;
            for (int i = 1; i <= route.size(); i++) {
                Vec3 to = route.get(i % route.size());
                double leg = from.distanceTo(to);
                at = leg > left ? from.lerp(to, left / leg) : to;
                if (leg > left) break;
                left -= leg;
                from = to;
            }
            x += at.x;
            y += at.y;
            z += at.z;
        }
        return new Vec3(x / SAMPLES, y / SAMPLES, z / SAMPLES);
    }

    @Override
    public boolean within(AnomalyEntity self, ServerLevel level, List<Entity> inside) {
        return true;
    }

    @Override
    public void discharging(AnomalyEntity self, ServerLevel level, int tick) {
        if (tick > 0) return;
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(STRUCK), self);
        for (Bolt bolt : strike(self, AnomalyEntity::feels)) {
            if (bolt.to() instanceof LivingEntity who) who.hurt(source, (bolt.touched() ? damage : leapDamage) * (who.isInWaterRainOrBubble() ? wet : 1));
        }
    }

    /**
     * What it strikes if it goes off now, of those of whom {@code who} holds: all that touch it, and then, one after another,
     * whoever is nearest to it or to one struck already with nothing solid between. A client works it out for itself, to
     * draw it.
     */
    public List<Bolt> strike(AnomalyEntity self, Predicate<Entity> who) {
        List<Entity> near = new ArrayList<>(self.level().getEntities(self, self.bounds().inflate(leap * leaps), who));
        List<Bolt> bolts = new ArrayList<>();
        near.removeIf(e -> self.touches(e) && bolts.add(new Bolt(null, e, true)));
        for (int i = 0; i < leaps; i++) {
            Bolt next = null;
            double least = leap * leap;
            for (int from = -1; from < bolts.size(); from++) {
                Entity by = from < 0 ? null : bolts.get(from).to();
                Vec3 at = by == null ? self.middle() : by.getBoundingBox().getCenter();
                for (Entity to : near) {
                    Vec3 there = to.getBoundingBox().getCenter();
                    double far = there.distanceToSqr(at);
                    if (far > least || self.level().clip(new ClipContext(at, there, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() != HitResult.Type.MISS) continue;
                    least = far;
                    next = new Bolt(by, to, false);
                }
            }
            if (next == null) break;
            bolts.add(next);
            near.remove(next.to());
        }
        return bolts;
    }
}
