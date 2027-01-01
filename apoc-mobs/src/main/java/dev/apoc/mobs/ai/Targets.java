package dev.apoc.mobs.ai;

import dev.apoc.lib.service.LampQuery;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.threat.Ability;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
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
 *
 * <p>A player with a lamp on in the dark is seen from further off ({@link #range}), by the bandits too. Who has one on is
 * apoc-optics' to say ({@link LampQuery}); without it nobody has.
 */
public final class Targets {
    /** A lamp shows where there is less light than this. */
    private static final int DARK = 8;
    /** How far off the relentless smell a player through anything, and how far above or below them, in blocks. */
    private static final double SCENT = 40, DEPTH = 32;

    private static Predicate<LivingEntity> downed = e -> MedicalApi.get().isDowned(e);
    private static Predicate<LivingEntity> lit = e -> LampQuery.get().lit(e);

    private Targets() {}

    public static boolean downed(LivingEntity entity) {
        return downed.test(entity);
    }

    /** The best target for {@code mob} now: the nearest that is up, else the nearest downed; null for none. */
    public static @Nullable LivingEntity best(Infected mob) {
        boolean relentless = mob.has(Ability.RELENTLESS);
        return best(mob, inRange(mob, relentless ? DEPTH : 4, e -> prey(mob, e)), mob.has(Ability.MERCILESS));
    }

    /** The same of any mob, among those of {@code prey} no more than {@code height} blocks above or below it. */
    public static @Nullable LivingEntity best(Mob mob, double height, Predicate<LivingEntity> prey) {
        return best(mob, inRange(mob, height, prey), false);
    }

    /** The same among those of {@code prey} whose box is no more than {@code reach} blocks from its own: it need not see so far. */
    public static @Nullable LivingEntity touched(Mob mob, double reach, Predicate<LivingEntity> prey) {
        return best(mob, mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(reach), e -> e != mob && prey.test(e)), false);
    }

    private static @Nullable LivingEntity best(Mob mob, List<LivingEntity> of, boolean merciless) {
        LivingEntity up = null, down = null;
        double upDist = Double.MAX_VALUE, downDist = Double.MAX_VALUE;
        for (LivingEntity e : of) {
            double d = mob.distanceToSqr(e);
            if (!merciless && downed(e)) {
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

    private static List<LivingEntity> inRange(Mob mob, double height, Predicate<LivingEntity> prey) {
        AABB box = mob.getBoundingBox();
        double range = mob.getAttributeValue(Attributes.FOLLOW_RANGE), lampRange = range * MobsConfig.lampRange();
        List<LivingEntity> found = mob.level().getEntitiesOfClass(LivingEntity.class, box.inflate(range, height, range),
                e -> mob.distanceToSqr(e) < range * range && prey.test(e));
        // Further off than that only players' lamps show, and of players there are few to look through.
        if (lampRange > range) {
            AABB further = box.inflate(lampRange, height, lampRange);
            for (Player p : mob.level().players()) {
                double d = mob.distanceToSqr(p);
                if (d >= range * range && d < lampRange * lampRange && further.intersects(p.getBoundingBox()) && givenAway(p) && prey.test(p)) found.add(p);
            }
        }
        return found;
    }

    /** How far off {@code mob} sees {@code e}, and goes after them. */
    public static double range(Mob mob, @Nullable LivingEntity e) {
        double range = mob.getAttributeValue(Attributes.FOLLOW_RANGE);
        return givenAway(e) ? range * MobsConfig.lampRange() : range;
    }

    /** Whether {@code e} has a lamp on ({@link LampQuery}, or what tests have in its place). */
    public static boolean lamplit(LivingEntity e) {
        return lit.test(e);
    }

    /** Whether {@code e} is a player with a lamp on, in the dark. */
    private static boolean givenAway(@Nullable LivingEntity e) {
        return e instanceof Player && e.level().getMaxLocalRawBrightness(BlockPos.containing(e.getEyePosition())) < DARK && lit.test(e);
    }

    static boolean prey(Infected mob, LivingEntity e) {
        return fair(mob, e) && (!(e instanceof Player) || mob.has(Ability.RELENTLESS) && mob.distanceToSqr(e) < SCENT * SCENT
                || dev.apoc.mobs.npc.Smoke.sees(mob, e));
    }

    /** Whether {@code e} is one of those the infected hunt, seen or not. */
    public static boolean fair(Mob mob, LivingEntity e) {
        if (e == mob || !e.isAlive() || !e.canBeSeenAsEnemy() || mob.isAlliedTo(e)) return false;
        if (e instanceof Player player) return !player.isCreative() && !player.isSpectator();
        // One a story sends is sent to the player: it is not led a dance by his companions.
        if (mob instanceof Infected infected && infected.harmless()) return false;
        return e instanceof AbstractVillager || e instanceof IronGolem || e instanceof Bandit || e.getType().is(ApocTags.Entities.COMPANION);
    }

    /** For tests: who counts as downed, in place of apoc-medical. Returns what it replaced, to put back. */
    public static Predicate<LivingEntity> setDownedForTests(Predicate<LivingEntity> test) {
        Predicate<LivingEntity> was = downed;
        downed = test;
        return was;
    }

    /** For tests: who has a lamp on, in place of apoc-optics. Returns what it replaced, to put back. */
    public static Predicate<LivingEntity> setLitForTests(Predicate<LivingEntity> test) {
        Predicate<LivingEntity> was = lit;
        lit = test;
        return was;
    }
}
