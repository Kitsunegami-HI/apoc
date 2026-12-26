package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedDamage;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.kind.Breath;
import dev.apoc.mobs.kind.Gob;
import dev.apoc.mobs.kind.Puddle;
import dev.apoc.mobs.kind.Spit;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Those that spit ({@link Spit}) and breathe fire ({@link Breath}), and what is left on the ground ({@link Puddle}): how
 * they go about it, whom it hurts, how long it lies. The numbers are the ones shipped. Everything stands on the arena's
 * ground (y 0): what has no AI would hang in the air above it. Puddles are counted by dimension, so the tests that make
 * them share a batch only with others that make few.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class SpitGameTests {
    private SpitGameTests() {}

    /** A spitter stops a way off, its throat fills for 16 ticks, and the gob hits one who stands still: 3, and a puddle at its feet. */
    @GameTest(template = MobsGameTests.ARENA, batch = "spit", timeoutTicks = 200)
    public static void aSpitterHitsWhoeverStandsStill(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.SPITTER.get(), new Vec3(8.5, 0, 13.5));
        IronGolem prey = golem(h, new Vec3(8.5, 0, 3.5));
        t.setTarget(prey);
        boolean[] filled = {false};
        h.onEachTick(() -> filled[0] |= t.act() == 16);
        h.succeedWhen(() -> {
            List<Puddle> puddles = puddles(h, prey.position(), 1.5);
            h.assertTrue(!puddles.isEmpty(), "no puddle at its prey's feet (yet)");
            h.assertTrue(filled[0], "it spat without its throat filling");
            h.assertTrue(puddles.getFirst().of() == Puddle.Of.ACID, "the puddle is of " + puddles.getFirst().of());
            h.assertTrue(prey.getHealth() <= prey.getMaxHealth() - 3, "the gob took " + (prey.getMaxHealth() - prey.getHealth()));
            h.assertTrue(t.distanceTo(prey) >= 5, "it spat from " + t.distanceTo(prey) + " off");
        });
    }

    /** A gob comes down where it was sent, near or far: whoever has walked off by then is not hit. */
    @GameTest(template = MobsGameTests.ARENA, batch = "spit", timeoutTicks = 60)
    public static void aGobComesDownWhereItWasSent(GameTestHelper h) {
        Spit spit = Spit.ALL.of(InfectedTypes.SPITTER.get());
        Infected t = h.spawn(InfectedTypes.SPITTER.get(), new Vec3(2.5, 0, 14.5));
        t.setNoAi(true);
        List<Vec3> aims = List.of(new Vec3(2.5, 0, 9.0), new Vec3(8.5, 0, 6.5), new Vec3(13.5, 0, 3.5));
        for (Vec3 aim : aims) Gob.spit(h.getLevel(), t, h.absoluteVec(aim), spit);
        h.runAfterDelay(35, () -> {
            for (Vec3 aim : aims) {
                Vec3 at = h.absoluteVec(aim);
                h.assertTrue(!puddles(h, at, 0.8).isEmpty(), "none within 0.8 of " + aim + "; they lie at "
                        + puddles(h, h.absoluteVec(new Vec3(8.5, 0, 8.5)), 14).stream().map(p -> h.relativeVec(p.position())).toList());
            }
            h.succeed();
        });
    }

    /** Dying spills exactly one gob's worth at the spitter's feet, without a projectile. */
    @GameTest(template = MobsGameTests.ARENA, batch = "spit-death")
    public static void aDeadSpitterLeavesAcid(GameTestHelper h) {
        Infected t = AnatomyGameTests.target(h, Archetype.SPITTER);
        Vec3 at = t.position();
        t.hurt(h.getLevel().damageSources().generic(), 100);
        h.runAfterDelay(5, () -> {
            List<Puddle> left = puddles(h, at, 0.1);
            h.assertTrue(t.isDeadOrDying() && left.size() == 1, "left " + left.size() + " puddles");
            Puddle puddle = left.getFirst();
            Puddle.Spec spit = Spit.ALL.of(t.getType()).puddle();
            h.assertTrue(puddle.of() == Puddle.Of.ACID && puddle.radius() == spit.radius(), "not its usual acid");
            h.succeed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "spit-death")
    public static void aShatteredSpitterLeavesNoAcid(GameTestHelper h) {
        Infected t = AnatomyGameTests.target(h, Archetype.SPITTER);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 1, 4.5));
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            AnatomyGameTests.strike(h, p, t, AnatomyGameTests::core, true);
            AnatomyGameTests.strike(h, p, t, AnatomyGameTests::core, true);
        } finally {
            TestPlayers.leave(p);
        }
        h.assertTrue(t.isDeadOrDying() && AnatomyGameTests.state(t).shattered(), "its core did not shatter");
        h.runAfterDelay(5, () -> {
            h.assertTrue(puddles(h, t.position(), 2).isEmpty(), "it spilled acid without its core");
            h.succeed();
        });
    }

    /** Up close a spitter only bites. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void aSpitterOnlyBites(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.SPITTER.get(), new Vec3(0.5, 1, 0.5));
        Villager villager = h.spawn(EntityType.VILLAGER, new Vec3(0.5, 1, 0.5));
        for (int i = 0; i < 12; i++) {
            villager.setHealth(villager.getMaxHealth());
            villager.invulnerableTime = 0;
            t.doHurtTarget(villager);
            h.assertTrue(villager.getLastDamageSource() != null && villager.getLastDamageSource().is(InfectedDamage.BITE), "it struck with " + villager.getLastDamageSource());
        }
        h.succeed();
    }

    /** Acid eats at whoever stands in it, its own side too but not a spitter, slows them, and is gone after six seconds. */
    @GameTest(template = MobsGameTests.ARENA, batch = "spit", timeoutTicks = 160)
    public static void acidEatsAtBothSides(GameTestHelper h) {
        Puddle.Spec acid = Spit.ALL.of(InfectedTypes.SPITTER.get()).puddle();
        Vec3 at = new Vec3(8.5, 0, 8.5);
        IronGolem in = golem(h, at);
        Infected own = still(h, h.spawn(InfectedTypes.SHAMBLER.get(), at.add(1, 0, 0))), spitter = still(h, h.spawn(InfectedTypes.SPITTER.get(), at.add(-1, 0, 0)));
        IronGolem out = golem(h, at.add(0, 0, 3));
        Puddle puddle = Puddle.spill(h.getLevel(), acid, h.absoluteVec(at), null);
        h.assertTrue(puddle != null, "it was not spilt");
        h.runAfterDelay(45, () -> {
            float lost = in.getMaxHealth() - in.getHealth();
            h.assertTrue(lost >= 3 && lost <= 5, "two seconds of 2 a second took " + lost);
            h.assertTrue(in.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "it does not slow");
            h.assertTrue(own.getHealth() < own.getMaxHealth(), "it spares its own side");
            h.assertTrue(spitter.getHealth() == spitter.getMaxHealth() && out.getHealth() == out.getMaxHealth(), "it eats at a spitter, or at one outside it");
        });
        h.runAfterDelay(118, () -> h.assertFalse(puddle.isRemoved(), "it is gone before its time"));
        h.runAfterDelay(124, () -> {
            h.assertTrue(puddle.isRemoved(), "it lies there still");
            h.succeed();
        });
    }

    /** Only so many puddles lie at a time: one more takes the oldest away. */
    @GameTest(template = MobsGameTests.ARENA, batch = "spit-cap")
    public static void oneTooManyTakesTheOldestAway(GameTestHelper h) {
        Puddle.Spec acid = new Puddle.Spec(Puddle.Of.ACID, 0.5F, 200, 0);
        int was = MobsConfig.setPuddlesForTests(3);
        Puddle[] p = new Puddle[4];
        try {
            for (int i = 0; i < 4; i++) p[i] = Puddle.spill(h.getLevel(), acid, h.absoluteVec(new Vec3(2.5 + 3 * i, 0, 8.5)), null);
        } finally {
            MobsConfig.setPuddlesForTests(was);
        }
        h.assertTrue(p[0].isRemoved() && !p[1].isRemoved() && !p[2].isRemoved() && !p[3].isRemoved(), "of four, with room for three, the oldest did not go");
        for (Puddle puddle : p) puddle.discard();
        h.succeed();
    }

    /** Fire on the ground sets alight, does not hurt a scorcher, and is not to be had in water. */
    @GameTest(template = MobsGameTests.ARENA, batch = "spit", timeoutTicks = 60)
    public static void fireSetsAlight(GameTestHelper h) {
        Puddle.Spec fire = Breath.ALL.of(InfectedTypes.SCORCHER.get()).puddle();
        Vec3 at = new Vec3(4.5, 0, 4.5);
        Villager in = still(h, h.spawn(EntityType.VILLAGER, at));
        Infected scorcher = still(h, h.spawn(InfectedTypes.SCORCHER.get(), at.add(0.7, 0, 0)));
        h.assertTrue(Puddle.spill(h.getLevel(), fire, h.absoluteVec(at), null) != null, "it was not lit");
        BlockPos pool = new BlockPos(12, 0, 12);
        h.setBlock(pool, Blocks.WATER);
        h.assertTrue(Puddle.spill(h.getLevel(), fire, h.absoluteVec(Vec3.atBottomCenterOf(pool)), null) == null, "it burns on water");
        h.runAfterDelay(25, () -> {
            h.assertTrue(in.isOnFire() && in.getHealth() < in.getMaxHealth(), "whoever stands in it does not burn");
            h.assertTrue(scorcher.getHealth() == scorcher.getMaxHealth(), "it burns a scorcher");
            h.succeed();
        });
    }

    /**
     * A scorcher breathes on whoever is before it, after a second's warning: they burn, one behind it does not; and the ground it breathed over burns on.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "spit", timeoutTicks = 160)
    public static void aScorcherBreathesFire(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.SCORCHER.get(), new Vec3(8.5, 0, 8.5));
        IronGolem prey = golem(h, new Vec3(8.5, 0, 4.8));
        Cow behind = still(h, h.spawn(EntityType.COW, new Vec3(8.5, 0, 11))); // nothing it hunts
        t.setYRot(180);
        t.setYBodyRot(180);
        t.setTarget(prey);
        long[] warned = {0};
        float[] unhurt = {0};
        h.onEachTick(() -> {
            if (t.act() > 0) warned[0]++;
            if (t.act() > 0) unhurt[0] = prey.getHealth();
        });
        h.succeedWhen(() -> {
            h.assertTrue(puddles(h, t.position(), 6).size() == 2, "the ground burns in " + puddles(h, t.position(), 6).size() + " places (yet)");
            h.assertTrue(warned[0] >= 18 && unhurt[0] == prey.getMaxHealth(), "warned for " + warned[0] + " ticks, by when it had " + unhurt[0]);
            float lost = prey.getMaxHealth() - prey.getHealth();
            h.assertTrue(lost >= 6 && prey.isOnFire(), "two seconds of 4 a second took " + lost);
            h.assertTrue(behind.getHealth() == behind.getMaxHealth(), "it burnt one behind it");
        });
    }

    private static List<Puddle> puddles(GameTestHelper h, Vec3 at, double within) {
        return h.getLevel().getEntitiesOfClass(Puddle.class, new AABB(at, at).inflate(within + 3), p -> p.position().subtract(at).horizontalDistance() <= within);
    }

    private static IronGolem golem(GameTestHelper h, Vec3 at) {
        return still(h, h.spawn(EntityType.IRON_GOLEM, at));
    }

    private static <T extends LivingEntity> T still(GameTestHelper h, T e) {
        if (e instanceof net.minecraft.world.entity.Mob mob) mob.setNoAi(true);
        return e;
    }
}
