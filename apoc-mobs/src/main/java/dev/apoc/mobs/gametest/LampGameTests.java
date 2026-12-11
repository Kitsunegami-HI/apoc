package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.BanditTier;
import dev.apoc.mobs.bandit.ai.FoeGoal;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A lamp in the dark gives whoever has it on away. There is no apoc-optics here: the tests say who has. Each in a batch
 * of its own, as the time of day is everyone's.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class LampGameTests {
    private static final long NOON = 6000, MIDNIGHT = 18000;

    private LampGameTests() {}

    @GameTest(template = MobsGameTests.ARENA, batch = "lamp-infected", timeoutTicks = 600)
    public static void theInfectedSeeALampFromFurther(GameTestHelper h) {
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 2.5));
        lampSeen(h, s, () -> Targets.best(s));
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "lamp-bandit", timeoutTicks = 600)
    public static void banditsSeeALampFromFurther(GameTestHelper h) {
        Bandit b = BanditGameTests.bandit(h, new Vec3(8.5, 0, 2.5), BanditTier.THUG);
        lampSeen(h, b, () -> FoeGoal.best(b));
    }

    /** It finds its way to one that far off: further than it looks for a way in one go. */
    @GameTest(template = MobsGameTests.ARENA, batch = "lamp-chase", timeoutTicks = 400)
    public static void theInfectedGoToTheLamp(GameTestHelper h) {
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 2.5));
        s.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(8);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 14));
        long time = h.getLevel().getDayTime();
        Predicate<LivingEntity> was = Targets.setLitForTests(e -> e == p);
        h.getLevel().setDayTime(MIDNIGHT);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(s.getTarget() == p && s.closerThan(p, 3), "it is " + s.distanceTo(p) + " blocks off"))
                .thenExecute(() -> {
                    Targets.setLitForTests(was);
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /**
     * {@code mob}, eight blocks' range and ten from a player, goes for them only with their lamp on, in sight and at
     * night, and for as long as it is; and not if the config has lamps show no further.
     */
    private static void lampSeen(GameTestHelper h, Mob mob, Supplier<LivingEntity> best) {
        mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        mob.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(8);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 12.5));
        ServerLevel level = h.getLevel();
        long time = level.getDayTime();
        double further = MobsConfig.lampRange();
        AtomicBoolean on = new AtomicBoolean();
        Predicate<LivingEntity> was = Targets.setLitForTests(e -> e == p && on.get());
        level.setDayTime(MIDNIGHT);
        h.startSequence()
                .thenIdle(40)
                .thenExecute(() -> {
                    unseen(h, mob, best, "with the lamp off");
                    on.set(true);
                    wall(h, Blocks.STONE);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    unseen(h, mob, best, "behind a wall");
                    wall(h, Blocks.AIR);
                })
                .thenWaitUntil(() -> h.assertTrue(mob.getTarget() == p, "it does not see the lamp: " + mob.getTarget()))
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertTrue(mob.getTarget() == p, "it does not keep after the lamp");
                    on.set(false);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    unseen(h, mob, best, "with the lamp off again");
                    on.set(true);
                    level.setDayTime(NOON);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    unseen(h, mob, best, "by day");
                    level.setDayTime(MIDNIGHT);
                    MobsConfig.setLampRangeForTests(1);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    unseen(h, mob, best, "with lamps that show no further");
                    MobsConfig.setLampRangeForTests(further);
                    Targets.setLitForTests(was);
                    level.setDayTime(time);
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    private static void unseen(GameTestHelper h, Mob mob, Supplier<LivingEntity> best, String when) {
        h.assertTrue(mob.getTarget() == null && best.get() == null, when + ", ten blocks off, it goes for " + mob.getTarget());
    }

    /** Across the arena, between the mob and the player. */
    private static void wall(GameTestHelper h, Block block) {
        for (int x = 0; x < 17; x++) for (int y = 0; y < 4; y++) h.setBlock(new BlockPos(x, y, 7), block);
    }
}
