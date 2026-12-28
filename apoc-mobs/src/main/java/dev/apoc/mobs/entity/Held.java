package dev.apoc.mobs.entity;

import dev.apoc.mobs.MobsConfig;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

/**
 * Whoever, or whatever boat, those of the water hold on to ({@link WaterInfected#holds}), or have on a chain
 * ({@link Anchor}): every entity is one, by a mixin.
 * Each of those that hold it says so every tick, on either side; it is let go by nobody saying so. What they do to it is done
 * to the way it goes by itself, where that is worked out: a player's, and a boat's he rows, on his own client; anybody
 * else's on the server. So nobody is pushed about from afar, and three pull no harder than one.
 */
public interface Held {
    /** How deep the water is one can still wade in, held, in blocks over the feet. */
    double WAIST = 1;

    /** One more holds it, this tick. */
    void apoc_mobs$grip();

    /** How many do. */
    int apoc_mobs$holders();

    /** It is on a chain that ends at {@code to} and gives it {@code slack}, this tick ({@link #tether}). */
    void apoc_mobs$chain(Vec3 to, double slack);

    /** Whether it is. */
    boolean apoc_mobs$chained();

    static int holders(Entity entity) {
        return ((Held) entity).apoc_mobs$holders();
    }

    static void grip(Entity entity) {
        ((Held) entity).apoc_mobs$grip();
    }

    static void chain(Entity entity, Vec3 to, double slack) {
        ((Held) entity).apoc_mobs$chain(to, slack);
    }

    static boolean chained(Entity entity) {
        return ((Held) entity).apoc_mobs$chained();
    }

    /**
     * How far {@code entity}, on a chain that ends at {@code to}, gets of the way {@code by} it means to go. A boat gets no
     * further from there than {@code slack}, but round it, and nearer; the chain does not draw it in. Anybody is hauled in until
     * they are as near as that, whatever they do about it; aside of that they get on as those do who are held.
     */
    static Vec3 tether(Entity entity, MoverType type, Vec3 by, Vec3 to, double slack) {
        if (type != MoverType.SELF) return by;
        if (entity.getType().is(WaterInfected.BOATS)) return leash(entity.position().subtract(to), by, slack);
        return entity instanceof LivingEntity ? haul(to.subtract(entity.getBoundingBox().getCenter()), by, slack, MobsConfig.haulSpeed() / 20, MobsConfig.heldSpeed()) : by;
    }

    /** What of {@code by} something gets that is at {@code now}, seen from where its chain ends, on {@code slack} blocks of it. */
    static Vec3 leash(Vec3 now, Vec3 by, double slack) {
        Vec3 then = now.add(by);
        double most = Math.max(slack * slack, now.lengthSqr());
        if (then.lengthSqr() <= most) return by;
        double far = then.horizontalDistance(), may = Math.sqrt(Math.max(0, most - then.y * then.y));
        return far <= may ? by : new Vec3(then.x * may / far - now.x, by.y, then.z * may / far - now.z);
    }

    /** What becomes of {@code by} when one is hauled {@code way}, up to {@code slack} from its end, {@code pace} a tick, and keeps {@code own} of what goes aside. */
    static Vec3 haul(Vec3 way, Vec3 by, double slack, double pace, double own) {
        Vec3 along = way.normalize();
        return along.scale(Math.clamp(way.length() - slack, 0, pace)).add(by.subtract(along.scale(by.dot(along))).scale(own));
    }

    /**
     * How far {@code entity}, held by so many, gets of the way {@code by} it means to go. A boat is slower by a share for each
     * of them, and lies still once as many hold it as can. Anybody in water over their waist goes down, whatever they do
     * about it, and gets on at half their pace; where they can stand they can wade out.
     */
    static Vec3 drag(Entity entity, MoverType type, Vec3 by, int holders) {
        if (type != MoverType.SELF) return by;
        if (entity.getType().is(WaterInfected.BOATS)) {
            double left = holders >= MobsConfig.holders() ? 0 : Math.pow(MobsConfig.heldBoatSpeed(), holders);
            return by.multiply(left, 1, left);
        }
        if (!(entity instanceof LivingEntity)) return by;
        double pace = MobsConfig.heldSpeed();
        return new Vec3(by.x * pace, entity.getFluidHeight(FluidTags.WATER) > WAIST ? -MobsConfig.dragDown() / 20 : by.y, by.z * pace);
    }
}
