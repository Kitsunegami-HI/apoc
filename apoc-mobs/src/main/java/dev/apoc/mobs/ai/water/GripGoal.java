package dev.apoc.mobs.ai.water;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.entity.Craft;
import dev.apoc.mobs.entity.Held;
import dev.apoc.mobs.entity.WaterInfected;
import java.util.EnumSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;

/**
 * Takes hold of whoever it is after in the water, or of the boat they sit in, and claws them now and then. What that does to
 * them is {@link Held}'s. It lets go when it has no arm left, or they are out of the water; and when it is dead.
 */
@EventBusSubscriber(modid = ApocMobs.MODID)
public class GripGoal extends Goal {
    /** How far it reaches, in blocks. */
    private static final double REACH = 0.9;
    /** How often it claws whom it holds, in ticks. */
    static final int CLAWS = 40;
    /** Further than this from where it should hang on, what it held has been taken from it: a teleport, a boat with a will of its own. */
    private static final double TORN_OFF = 3;

    private final WaterInfected mob;
    private int claws;

    public GripGoal(WaterInfected mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    /** Held fast: no blow knocks them about, their holder's least of all. */
    @SubscribeEvent
    static void knocked(LivingKnockBackEvent event) {
        if (Held.holders(event.getEntity()) > 0) event.setCanceled(true);
    }

    @Override
    public boolean canUse() {
        LivingEntity target = mob.getTarget();
        if (target == null || !mob.afloat() || mob.isArmless() || mob.repelledFrom() != null) return false;
        Entity what = what(target);
        return what != null && mob.getBoundingBox().inflate(REACH, 0.5, REACH).intersects(what.getBoundingBox()) && WaterInfected.holders(what) < MobsConfig.holders();
    }

    /** What there is to take hold of: the boat somebody sits in, or they themselves in the water; null on land. */
    private static @Nullable Entity what(LivingEntity target) {
        Craft boat = Craft.under(target);
        return boat != null ? boat.entity() : target.isInWater() && !target.isPassenger() ? target : null;
    }

    @Override
    public void start() {
        mob.getNavigation().stop();
        mob.setRising(false);
        mob.hold(what(mob.getTarget()));
        claws = CLAWS / 2;
        // Its hands do at once what its claws do besides.
        if (mob.holds() instanceof LivingEntity whom && mob.strain() != null) mob.strain().claw().after(whom, mob);
    }

    @Override
    public boolean canContinueToUse() {
        Entity held = mob.holds();
        if (held == null || held.isRemoved() || !held.isInWater() || mob.isArmless() || mob.repelledFrom() != null) return false;
        if (mob.position().distanceTo(held.position()) > TORN_OFF) return false;
        return !whom(held).isEmpty();
    }

    /** Whom it can claw, holding {@code held}: them, or whoever is aboard. */
    private List<LivingEntity> whom(Entity held) {
        Craft boat = Craft.of(held);
        List<LivingEntity> all = boat != null ? boat.aboard() : held instanceof LivingEntity living && !living.isPassenger() ? List.of(living) : List.of();
        return all.stream().filter(e -> Targets.fair(mob, e)).toList();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        Entity held = mob.holds();
        if (held == null) return;
        Vec3 way = mob.placeAt(held).subtract(mob.position());
        mob.swim(way.lengthSqr() > 0.36 ? way.normalize().scale(0.6) : way);
        mob.face(held);
        if (--claws > 0) return;
        claws = CLAWS;
        List<LivingEntity> whom = whom(held);
        if (whom.isEmpty()) return;
        LivingEntity one = whom.get(mob.getRandom().nextInt(whom.size()));
        mob.setTarget(one);
        mob.doHurtTarget(one);
    }

    @Override
    public void stop() {
        mob.hold(null);
    }
}
