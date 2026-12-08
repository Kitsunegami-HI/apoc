package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.Anatomy;
import dev.apoc.mobs.anatomy.AnatomyState;
import dev.apoc.mobs.anatomy.HitLocator;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedDamage;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.function.Function;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The core and the limbs (design doc, mobs: the core, parts and severing), with the benchmarks the design doc sets: two
 * fully charged iron-sword blows to the core, one arrow from a full draw, one iron-axe blow to a leg, and five iron-sword
 * blows to the trunk alone. A player three blocks off swings at a still shambler facing it, aiming where the test says.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class AnatomyGameTests {
    private static final Vec3 PLAYER = new Vec3(8.5, 1, 4.5);
    private static final Vec3 TARGET = new Vec3(8.5, 1, 7.5);

    private AnatomyGameTests() {}

    /** Benchmark: two fully charged iron-sword blows to the core shatter it, and the second kills, credited to the player. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void twoSwordBlowsShatterTheCore(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            strike(h, p, t, AnatomyGameTests::core, true);
            h.assertTrue(t.isAlive(), "one blow to the core killed");
            h.assertTrue(state(t).core(anatomy(t)) == 4, "the core should be 16 - 6 × 2 = 4, is " + state(t).core(anatomy(t)));
            h.assertTrue(t.getHealth() == 18, "a core blow should take 6 × 2 off 30, left " + t.getHealth());
            strike(h, p, t, AnatomyGameTests::core, true);
            h.assertTrue(t.isDeadOrDying(), "two fully charged sword blows to the core did not kill");
            h.assertTrue(state(t).shattered(), "the core did not shatter");
            h.assertTrue(t.getKillCredit() == p, "the kill is not credited to the player");
        } finally {
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** Benchmark: one arrow from a full draw shatters the core. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void oneFullDrawArrowShattersTheCore(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        shoot(h, p, core(t));
        h.succeedWhen(() -> {
            h.assertTrue(t.isDeadOrDying(), "the arrow has not killed (yet)");
            h.assertTrue(state(t).shattered(), "it died without the core shattering");
            TestPlayers.leave(p);
        });
    }

    /** Benchmark: one fully charged iron-axe blow takes a leg off, and the body drops to crawl, under a one-block gap. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void oneAxeBlowSeversALeg(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_AXE));
            strike(h, p, t, e -> onBody(e, 0.12, 0.4, 0.3), true);
            h.assertTrue(state(t).limb(Limb.RIGHT_LEG) == Limb.State.SEVERED, "the right leg is " + state(t).limb(Limb.RIGHT_LEG));
            h.assertTrue(t.isAlive() && t.getHealth() == 21, "an axe to the leg should take 9 off 30, left " + t.getHealth());
            h.assertTrue(t.isLying(), "with a leg gone it does not crawl");
            h.assertTrue(state(t).core(anatomy(t)) == 16, "a leg blow reached the core");
        } finally {
            TestPlayers.leave(p);
        }
        h.runAfterDelay(2, () -> {
            h.assertTrue(t.getPose() == Pose.SWIMMING, "a crawler stands in pose " + t.getPose());
            h.assertTrue(t.getBbHeight() < 1, "a crawler is " + t.getBbHeight() + " tall: it would not fit under a one-block gap");
            h.succeed();
        });
    }

    /** Benchmark: on the trunk alone, it takes five iron-sword blows; four leave it standing, nothing else booked. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void fiveSwordBlowsToTheTrunk(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            for (int blow = 1; blow <= 4; blow++) {
                strike(h, p, t, e -> onBody(e, 0, 1.1, 0.3), true);
                h.assertTrue(t.isAlive(), "dead after " + blow + " sword blows to the trunk");
            }
            h.assertTrue(t.getHealth() == 6, "four blows should leave 6, left " + t.getHealth());
            h.assertTrue(state(t).core(anatomy(t)) == 16, "trunk blows reached the core");
            for (Limb l : Limb.ALL) h.assertTrue(state(t).limb(l) == Limb.State.INTACT, "a trunk blow reached the " + l);
            strike(h, p, t, e -> onBody(e, 0, 1.1, 0.3), true);
            h.assertTrue(t.isDeadOrDying(), "five sword blows to the trunk did not kill");
            h.assertFalse(state(t).shattered(), "a trunk death counted as a shattered core");
        } finally {
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** A blow straight after the last (not charged) that lands on the core is a plain head blow: the core is untouched. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void unchargedBlowsMissTheCore(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            strike(h, p, t, AnatomyGameTests::core, false);
            h.assertTrue(t.getHealth() < 30, "the uncharged blow did not land");
            h.assertTrue(state(t).core(anatomy(t)) == 16, "an uncharged blow took " + (16 - state(t).core(anatomy(t))) + " off the core");
            h.assertTrue(t.getHealth() > 30 - 2, "an uncharged blow was doubled: left " + t.getHealth());
        } finally {
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** A mace cripples a leg but never takes it off (it limps instead); a blade then severs what is left. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void bluntCripplesAndBladesSever(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            double walking = t.getAttributeValue(Attributes.MOVEMENT_SPEED);
            TestPlayers.wield(p, new ItemStack(Items.MACE));
            strike(h, p, t, e -> onBody(e, -0.12, 0.4, 0.3), true);
            strike(h, p, t, e -> onBody(e, -0.12, 0.4, 0.3), true);
            h.assertTrue(state(t).limb(Limb.LEFT_LEG) == Limb.State.CRIPPLED, "two mace blows left the left leg " + state(t).limb(Limb.LEFT_LEG));
            h.assertFalse(t.isLying(), "a crippled leg made it crawl");
            h.assertTrue(t.getAttributeValue(Attributes.MOVEMENT_SPEED) < walking * 0.75, "a crippled leg does not limp");
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            strike(h, p, t, e -> onBody(e, -0.12, 0.4, 0.3), true);
            h.assertTrue(state(t).limb(Limb.LEFT_LEG) == Limb.State.SEVERED, "a blade did not take the crippled leg off");
            h.assertTrue(t.isLying(), "with the leg off it does not crawl");
        } finally {
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** An arrow is placed by its line of flight: one at the legs strikes a leg (at half), not the core. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void arrowsStrikeWhereTheyFly(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        shoot(h, p, onBody(t, 0.12, 0.4, 0));
        h.succeedWhen(() -> {
            float leg = state(t).limbHealth(anatomy(t), Limb.RIGHT_LEG);
            h.assertTrue(leg < 8, "the arrow has not struck the right leg (yet)");
            h.assertTrue(leg >= 3 && leg <= 5, "an arrow should take 6–10 × 0.5 off the leg, left " + leg);
            h.assertTrue(state(t).core(anatomy(t)) == 16, "an arrow at the legs reached the core");
            h.assertTrue(state(t).limb(Limb.RIGHT_LEG) == Limb.State.INTACT, "one arrow broke the leg");
            TestPlayers.leave(p);
        });
    }

    /** With both arms off it bites: the bite damage type, which is what apoc-medical reads for infection. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void armlessItBites(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_AXE));
            strike(h, p, t, e -> onBody(e, 0.29, 1.1, 0.3), true);
            strike(h, p, t, e -> onBody(e, -0.29, 1.1, 0.3), true);
            h.assertTrue(state(t).limb(Limb.RIGHT_ARM) == Limb.State.SEVERED, "the right arm is " + state(t).limb(Limb.RIGHT_ARM));
            h.assertTrue(state(t).limb(Limb.LEFT_ARM) == Limb.State.SEVERED, "the left arm is " + state(t).limb(Limb.LEFT_ARM));
            h.assertTrue(t.isArmless() && !t.isLying(), "armless and standing is not what it is");
        } finally {
            TestPlayers.leave(p);
        }
        Villager villager = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 1, 8.5));
        for (int i = 0; i < 4; i++) {
            villager.invulnerableTime = 0;
            h.assertTrue(t.doHurtTarget(villager), "the bite did not land");
            DamageSource source = villager.getLastDamageSource();
            h.assertTrue(source != null && source.is(InfectedDamage.BITE), "an armless one struck with " + source);
        }
        h.succeed();
    }

    /** The booking is saved with the entity: a copy loaded from its save has the same core and limbs, and crawls. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void bookingIsSaved(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            strike(h, p, t, AnatomyGameTests::core, true);
            TestPlayers.wield(p, new ItemStack(Items.IRON_AXE));
            strike(h, p, t, e -> onBody(e, -0.12, 0.4, 0.3), true);
        } finally {
            TestPlayers.leave(p);
        }
        CompoundTag saved = t.saveWithoutId(new CompoundTag());
        t.discard();
        Infected copy = InfectedTypes.SHAMBLER.get().create(h.getLevel());
        copy.load(saved);
        copy.setUUID(java.util.UUID.randomUUID());
        h.getLevel().addFreshEntity(copy);
        AnatomyState s = state(copy);
        h.assertTrue(s.core(anatomy(copy)) == 4, "the saved core is " + s.core(anatomy(copy)));
        h.assertTrue(s.limb(Limb.LEFT_LEG) == Limb.State.SEVERED, "the saved left leg is " + s.limb(Limb.LEFT_LEG));
        h.runAfterDelay(2, () -> {
            h.assertTrue(copy.isLying() && copy.getPose() == Pose.SWIMMING, "the loaded copy does not crawl");
            copy.discard();
            h.succeed();
        });
    }

    // --- helpers

    /** A still {@code archetype} at {@link #TARGET}, facing the player (north). */
    static Infected target(GameTestHelper h, Archetype archetype) {
        Infected t = h.spawn(InfectedTypes.of(archetype), TARGET);
        t.setNoAi(true);
        place(h, t);
        return t;
    }

    /** Back to {@link #TARGET} facing north, still, and hurtable again at once. */
    static void place(GameTestHelper h, Infected t) {
        Vec3 at = h.absoluteVec(TARGET);
        t.moveTo(at.x, at.y, at.z, 180, 0);
        t.setYHeadRot(180);
        t.setYBodyRot(180);
        t.setDeltaMovement(Vec3.ZERO);
        t.invulnerableTime = 0;
    }

    /** One melee blow at {@code aim(t)}, charged or not, with the target put back in place first. */
    static void strike(GameTestHelper h, ServerPlayer p, Infected t, Function<Infected, Vec3> aim, boolean charged) {
        place(h, t);
        TestPlayers.charge(p, charged);
        TestPlayers.aim(p, aim.apply(t));
        p.attack(t);
    }

    /** An arrow from a full draw (speed 3, critical, no spread), from the player's eyes at {@code point}. */
    static void shoot(GameTestHelper h, ServerPlayer p, Vec3 point) {
        Vec3 eye = p.getEyePosition();
        Arrow arrow = new Arrow(h.getLevel(), p, new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
        arrow.setPos(eye.x, eye.y, eye.z);
        Vec3 d = point.subtract(eye);
        arrow.shoot(d.x, d.y, d.z, 3.0F, 0);
        arrow.setCritArrow(true);
        h.getLevel().addFreshEntity(arrow);
    }

    /** A point on {@code t}'s body: {@code right} to its right, {@code up} above its feet, {@code forward} ahead of its middle. */
    static Vec3 onBody(Infected t, double right, double up, double forward) {
        return t.position().add(HitLocator.alongBody(t.yBodyRot, new Vec3(right, up, forward)));
    }

    static Vec3 core(Infected t) {
        return HitLocator.coreCentre(t, anatomy(t).core());
    }

    static Anatomy anatomy(Infected t) {
        Anatomy a = Anatomies.of(t.getType());
        if (a == null) throw new IllegalStateException("no anatomy for " + t.getType() + ": data/apoc_mobs/apoc_mobs/anatomy did not load");
        return a;
    }

    static AnatomyState state(Infected t) {
        return Anatomies.state(t);
    }
}
