package dev.apoc.mobs.ai;

import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.threat.Ability;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;

/**
 * In a safehouse that is on, with no one it can get at, it goes for the generator (#185, decided item 51): no target, or
 * no way to the one it has. It hits the generator as it would a target, until it breaks or someone comes within reach.
 * Only while a player is within {@link #PLAYER_RANGE} blocks, and only inside: it does not come from outside for it.
 * Doors and the like on the way are {@link BreachGoal}'s, which heads for {@link #generator()} too.
 */
public class GeneratorGoal extends Goal {
    /** With no player this near, safehouses are left alone (design doc, breaching). */
    static final double PLAYER_RANGE = 64;
    /** Ticks between blows, as vanilla's melee. */
    static final int INTERVAL = 20;

    private static Supplier<SafehouseQuery> safehouses = SafehouseQuery::get;

    private final Infected mob;
    private final double speed;
    private @Nullable BlockPos generator;
    private int cooldown;
    /**
     * Finds the way to its target without walking it. Its own navigation would not do: while that has a path it hands
     * the same one back, whatever it leads to.
     */
    private @Nullable GroundPathNavigation scout;

    public GeneratorGoal(Infected mob, double speed) {
        this.mob = mob;
        this.speed = speed;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** The generator it is going for, if any. */
    public @Nullable BlockPos generator() {
        return generator;
    }

    /** Looks again at whether to go for a generator. Apart from {@link #canUse}, as it breaches its way there too. */
    public void look() {
        // In the air it can find no way anywhere: leave it as it was.
        if (mob.onGround() || mob.isInLiquid()) generator = wanted();
    }

    private @Nullable BlockPos wanted() {
        if (!(mob.level() instanceof ServerLevel level)) return null;
        Optional<SafehouseQuery.Safehouse> safehouse = safehouses.get().at(level, mob.blockPosition());
        if (safehouse.isEmpty()) return null;
        if (level.getNearestPlayer(mob.getX(), mob.getY(), mob.getZ(), PLAYER_RANGE,
                e -> e instanceof Player p && p.isAlive() && !p.isSpectator()) == null) return null;
        LivingEntity target = mob.getTarget();
        if (target != null && target.isAlive() && canGetAt(target)) return null;
        // Its hunt keeps to one it sees, though it cannot get at them: whoever is nearest, if it can, it turns to.
        LivingEntity nearest = Targets.best(mob);
        if (nearest != null && nearest != target && canGetAt(nearest)) {
            mob.setTarget(nearest);
            return null;
        }
        return safehouse.get().generator();
    }

    private boolean canGetAt(LivingEntity target) {
        if (mob.canStrike(target)) return true;
        if (scout == null) scout = new GroundPathNavigation(mob, mob.level());
        // A closed door it can break is a way; one it cannot is none.
        scout.setCanOpenDoors(mob.canBreak() && mob.has(Ability.BREAK_DOORS));
        Path path = scout.createPath(target, 1);
        return path != null && path.canReach();
    }

    @Override
    public boolean canUse() {
        return generator != null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        cooldown = 0;
    }

    @Override
    public void tick() {
        if (generator == null || !(mob.level() instanceof ServerLevel level)) return;
        mob.getLookControl().setLookAt(generator.getX() + 0.5, generator.getY() + 0.5, generator.getZ() + 0.5);
        if (cooldown > 0) cooldown--;
        if (!mob.canStrike(generator)) {
            // To the cells beside it: the block itself would be taken for the cell on top of it.
            if ((mob.tickCount + mob.getId()) % 10 == 0) {
                Set<BlockPos> beside = Direction.Plane.HORIZONTAL.stream().map(generator::relative).collect(Collectors.toSet());
                mob.getNavigation().moveTo(mob.getNavigation().createPath(beside, 0), speed);
            }
            // The last step: a path may leave it half a block short, too far for a bite.
            if (mob.getNavigation().isDone() && generator.closerToCenterThan(mob.position(), 2)) {
                mob.getMoveControl().setWantedPosition(generator.getX() + 0.5, generator.getY(), generator.getZ() + 0.5, speed);
            }
            return;
        }
        mob.getNavigation().stop();
        if (cooldown > 0) return;
        cooldown = INTERVAL;
        mob.swing(InteractionHand.MAIN_HAND);
        level.broadcastEntityEvent(mob, mob.isArmless() ? Infected.EVENT_BITE : Infected.EVENT_ATTACK);
        safehouses.get().hit(level, generator, mob.blow(mob.isArmless()), mob);
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }

    /** The safehouses that are on: the provider's, or a test's. */
    public static SafehouseQuery safehouses() {
        return safehouses.get();
    }

    /** For tests: the safehouses, in place of their provider; null puts the provider back. */
    public static void setSafehousesForTests(@Nullable SafehouseQuery query) {
        safehouses = query == null ? SafehouseQuery::get : () -> query;
    }
}
