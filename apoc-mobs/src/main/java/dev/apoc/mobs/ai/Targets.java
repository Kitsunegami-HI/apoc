package dev.apoc.mobs.ai;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.entity.Infected;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * Who the infected hunt, and in what order (design doc, mobs: a downed player is the lowest priority: with another
 * target near, they leave the downed alone, which gives the squad its window to rescue). Players they must see; villagers,
 * iron golems, bandits and companions ({@code #apoc:companion}) they find. The nearest that is up wins; the downed only when there
 * is no one else. Downed is apoc-medical's to say ({@link MedicalApi}); without it nobody is.
 */
public final class Targets {
    private static Predicate<LivingEntity> downed = e -> MedicalApi.get().isDowned(e);

    private Targets() {}

    public static boolean downed(LivingEntity entity) {
        return downed.test(entity);
    }

    /** The best target for {@code mob} now: the nearest that is up, else the nearest downed; null for none. */
    public static @Nullable LivingEntity best(Infected mob) {
        return best(mob, 4, e -> prey(mob, e));
    }

    /** The same of any mob, among those of {@code prey} no more than {@code height} blocks above or below it. */
    public static @Nullable LivingEntity best(Mob mob, double height, Predicate<LivingEntity> prey) {
        double range = mob.getAttributeValue(Attributes.FOLLOW_RANGE);
        AABB box = mob.getBoundingBox().inflate(range, height, range);
        LivingEntity up = null, down = null;
        double upDist = range * range, downDist = range * range;
        for (LivingEntity e : mob.level().getEntitiesOfClass(LivingEntity.class, box, prey)) {
            double d = mob.distanceToSqr(e);
            if (downed(e)) {
                if (d < downDist) {
                    downDist = d;
                    down = e;
                }
            } else if (d < upDist) {
                upDist = d;
                up = e;
            }
        }
        return up != null ? up : down;
    }

    static boolean prey(Infected mob, LivingEntity e) {
        if (e == mob || !e.isAlive() || !e.canBeSeenAsEnemy() || mob.isAlliedTo(e)) return false;
        if (e instanceof Player player) {
            return !player.isCreative() && !player.isSpectator() && mob.getSensing().hasLineOfSight(player);
        }
        return e instanceof AbstractVillager || e instanceof IronGolem || e instanceof Bandit || e.getType().is(ApocTags.Entities.COMPANION);
    }

    /** For tests: who counts as downed, in place of apoc-medical. Returns what it replaced, to put back. */
    public static Predicate<LivingEntity> setDownedForTests(Predicate<LivingEntity> test) {
        Predicate<LivingEntity> was = downed;
        downed = test;
        return was;
    }
}
