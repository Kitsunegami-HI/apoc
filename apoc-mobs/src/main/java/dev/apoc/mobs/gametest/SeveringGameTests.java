package dev.apoc.mobs.gametest;

import static dev.apoc.mobs.gametest.AnatomyGameTests.anatomy;
import static dev.apoc.mobs.gametest.AnatomyGameTests.onBody;
import static dev.apoc.mobs.gametest.AnatomyGameTests.state;
import static dev.apoc.mobs.gametest.AnatomyGameTests.strike;
import static dev.apoc.mobs.gametest.AnatomyGameTests.target;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.Ash;
import dev.apoc.mobs.anatomy.FallenPart;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Taking the infected apart (design doc, mobs: the core, parts and severing): what is struck off and what bursts, by the
 * weight of the blow (damage times what the weapon is worth against a limb; {@link TestSevering} says so here) over the
 * part's health: from 0.6 of it a blow takes off what is empty, from 2.5 of it it bursts whatever is there.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class SeveringGameTests {
    private static final Vec3 PLAYER = new Vec3(8.5, 1, 4.5);
    private static final ResourceKey<DamageType> BULLET = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("gametest/bullet"));

    private static final ResourceKey<DamageType> CORE_BREAKER = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("gametest/core_breaker"));

    private SeveringGameTests() {}

    /** Three fully charged iron-sword blows to the head, clear of the core, take it off, and the body dies of it. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void threeSwordBlowsTakeTheHeadOff(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            for (int blow = 1; blow <= 2; blow++) {
                strike(h, p, t, e -> onBody(e, 0, 1.55, 0.3), true);
                h.assertTrue(state(t).limb(Limb.HEAD) == Limb.State.INTACT && t.getHealth() == 30 - 6 * blow,
                        "after " + blow + " the head is " + state(t).limb(Limb.HEAD) + " and the body has " + t.getHealth());
            }
            strike(h, p, t, e -> onBody(e, 0, 1.55, 0.3), true);
            h.assertTrue(state(t).limb(Limb.HEAD) == Limb.State.SEVERED, "after three the head is " + state(t).limb(Limb.HEAD));
            h.assertTrue(t.isDeadOrDying() && t.getKillCredit() == p, "it lives on without a head, or nobody killed it");
            h.assertTrue(state(t).core(anatomy(t)) == 16 && !t.isShattered(), "the blows reached the core");
        } finally {
            TestPlayers.leave(p);
        }
        h.runAfterDelay(1, () -> {
            List<FallenPart> fallen = fallen(t);
            h.assertTrue(fallen.size() == 1 && fallen.getFirst().limb() == Limb.HEAD && fallen.getFirst().of() == t.getType(), "what fell is " + fallen);
            h.succeed();
        });
    }

    /** Two iron-sword blows take an arm off. It falls, and within seconds it is ash. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 200)
    public static void anArmFallsAndTurnsToAsh(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        try {
            TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
            strike(h, p, t, e -> onBody(e, 0.29, 1.1, 0.3), true);
            h.assertTrue(state(t).limb(Limb.RIGHT_ARM) == Limb.State.INTACT, "one blow left the arm " + state(t).limb(Limb.RIGHT_ARM));
            strike(h, p, t, e -> onBody(e, 0.29, 1.1, 0.3), true);
            h.assertTrue(state(t).limb(Limb.RIGHT_ARM) == Limb.State.SEVERED && t.isAlive(), "two left it " + state(t).limb(Limb.RIGHT_ARM));
        } finally {
            TestPlayers.leave(p);
        }
        h.runAfterDelay(1, () -> h.assertTrue(fallen(t).size() == 1 && fallen(t).getFirst().limb() == Limb.RIGHT_ARM, "what fell is " + fallen(t)));
        h.runAfterDelay(FallenPart.LONGEST + FallenPart.ASH_TICKS + 3, () -> {
            h.assertTrue(fallen(t).isEmpty(), "still lying there: " + fallen(t));
            h.succeed();
        });
    }

    /** What is not worth enough against a limb leaves it hanging, however often it strikes; then one good blow takes it off. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void lightRoundsOnlyCripple(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        for (int i = 0; i < 3; i++) hit(h, t, round(h, t, leg(t), 0.5F, null), 7); // 3.5 of the 4.8 it takes
        h.assertTrue(state(t).limb(Limb.RIGHT_LEG) == Limb.State.CRIPPLED, "three light rounds left the leg " + state(t).limb(Limb.RIGHT_LEG));
        hit(h, t, round(h, t, leg(t), 1, null), 5);
        h.assertTrue(state(t).limb(Limb.RIGHT_LEG) == Limb.State.SEVERED, "a round of 5 left the hanging leg " + state(t).limb(Limb.RIGHT_LEG));
        h.succeed();
    }

    /** A heavy round bursts a leg nothing had touched: gone at once, with nothing left to fall. It is saved so. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void aHeavyRoundBurstsALeg(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        hit(h, t, round(h, t, leg(t), 3, null), 8);
        h.assertTrue(state(t).limb(Limb.RIGHT_LEG) == Limb.State.BURST, "8 × 3 left the leg " + state(t).limb(Limb.RIGHT_LEG));
        h.assertTrue(t.isAlive() && t.getHealth() == 22 && t.isCrawling(), "without it the body has " + t.getHealth() + ", crawling " + t.isCrawling());
        CompoundTag saved = t.saveWithoutId(new CompoundTag());
        Infected copy = new Infected(InfectedTypes.SHAMBLER.get(), h.getLevel());
        copy.load(saved);
        h.assertTrue(state(copy).limb(Limb.RIGHT_LEG) == Limb.State.BURST, "saved, the leg is " + state(copy).limb(Limb.RIGHT_LEG));
        h.runAfterDelay(2, () -> {
            h.assertTrue(fallen(t).isEmpty(), "a burst leg left " + fallen(t));
            h.succeed();
        });
    }

    /** A heavy round bursts the head, and the body dies of it: it falls and crumbles as any other. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void aHeavyRoundBurstsTheHead(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        Zombie shooter = shooter(h);
        hit(h, t, round(h, t, onBody(t, 0, 1.55, 0), 4, shooter), 10);
        h.assertTrue(state(t).limb(Limb.HEAD) == Limb.State.BURST && t.isDeadOrDying(), "10 × 4 left the head " + state(t).limb(Limb.HEAD));
        h.assertTrue(t.getLastHurtByMob() == shooter && !t.isBurst() && Ash.crumbling(t), "it is not dead as the rest are");
        h.succeed();
    }

    /**
     * A heavy round to the core bursts the head it is in, though the core alone would have killed: also one dealt in two
     * goes, whose first shatters the core. A light one, and one that strikes the core from wherever it lands, leave the head on.
     */
    @GameTest(template = MobsGameTests.ARENA)
    public static void aHeavyRoundToTheCoreBurstsTheHead(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        hit(h, t, round(h, t, AnatomyGameTests.core(t), 4, null), 10);
        h.assertTrue(state(t).limb(Limb.HEAD) == Limb.State.BURST && t.isDeadOrDying(), "10 × 4 to the core left the head " + state(t).limb(Limb.HEAD));
        h.assertTrue(!t.isShattered() && Ash.crumbling(t), "it does not fall as one whose head has burst");
        t.discard();

        Infected twice = target(h, Archetype.SHAMBLER);
        Snowball round = round(h, twice, AnatomyGameTests.core(twice), 3, null);
        hit(h, twice, round, 6);
        h.assertTrue(twice.isDeadOrDying() && twice.isShattered() && state(twice).limb(Limb.HEAD) == Limb.State.INTACT, "6 × 3 left the head " + state(twice).limb(Limb.HEAD));
        hit(h, twice, round, 7);
        h.assertTrue(state(twice).limb(Limb.HEAD) == Limb.State.BURST && !twice.isShattered(), "13 × 3 in two goes left the head " + state(twice).limb(Limb.HEAD));
        twice.discard();

        Infected light = target(h, Archetype.SHAMBLER);
        hit(h, light, round(h, light, AnatomyGameTests.core(light), 3, null), 10);
        h.assertTrue(light.isDeadOrDying() && light.isShattered() && state(light).limb(Limb.HEAD) == Limb.State.INTACT, "10 × 3 to the core left the head " + state(light).limb(Limb.HEAD));
        light.discard();

        Infected leg = target(h, Archetype.SHAMBLER);
        hit(h, leg, round(h, leg, leg(leg), 4, null), 10, CORE_BREAKER);
        h.assertTrue(leg.isShattered() && state(leg).limb(Limb.HEAD) == Limb.State.INTACT, "a core breaker to the leg left the head " + state(leg).limb(Limb.HEAD));
        h.succeed();
    }

    /** The trunk never comes off, but a blow of 2.5 times the body's full health bursts all of it; one of twice it only hurts. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 60)
    public static void aHeavierRoundBurstsTheBody(GameTestHelper h) {
        Infected light = target(h, Archetype.SHAMBLER);
        hit(h, light, round(h, light, trunk(light), 3, null), 20);
        h.assertTrue(light.isAlive() && light.getHealth() == 10 && !light.isBurst(), "20 × 3 of 30 left it at " + light.getHealth());
        light.discard();
        Infected t = target(h, Archetype.SHAMBLER);
        hit(h, t, round(h, t, trunk(t), 4, null), 20);
        h.assertTrue(t.isBurst() && t.isDeadOrDying(), "20 × 4 of 30 did not burst it, it has " + t.getHealth());
        h.assertFalse(Ash.crumbling(t), "a burst body is set to crumble");
        h.runAfterDelay(1, () -> h.assertTrue(fallen(t).size() == Limb.ALL.length, "flung off it: " + fallen(t)));
        h.runAfterDelay(Ash.DYING_TICKS + 2, () -> {
            h.assertTrue(t.isRemoved(), "still there after vanilla's dying time");
            h.succeed();
        });
    }

    /** The pellets of one shot count together against the part they all strike; as many shots one after another do not. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void thePelletsOfAShotCountTogether(GameTestHelper h) {
        Zombie shooter = shooter(h);
        Infected t = target(h, Archetype.SHAMBLER);
        for (int i = 0; i < 7; i++) hit(h, t, round(h, t, leg(t), 1, shooter), 3);
        h.assertTrue(state(t).limb(Limb.RIGHT_LEG) == Limb.State.BURST, "seven pellets of 3 at once left the leg " + state(t).limb(Limb.RIGHT_LEG));
        h.assertTrue(state(t).limb(Limb.LEFT_LEG) == Limb.State.INTACT, "they reached the other leg");
        t.discard();
        Infected other = target(h, Archetype.SHAMBLER);
        for (int i = 0; i < 7; i++) {
            Snowball round = round(h, other, leg(other), 1, shooter);
            round.tickCount = i; // each flew off a tick before the last
            hit(h, other, round, 3);
        }
        h.assertTrue(state(other).limb(Limb.RIGHT_LEG) == Limb.State.CRIPPLED, "seven shots of 3 left the leg " + state(other).limb(Limb.RIGHT_LEG));
        h.succeed();
    }

    /** What of a round goes through armour, dealt as a hit of its own, counts with the rest of it: 4 and 4 burst what 8 would. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void aRoundInTwoGoesWeighsAsOne(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        Snowball round = round(h, t, leg(t), 2.5F, null);
        hit(h, t, round, 4);
        hit(h, t, round, 4);
        h.assertTrue(state(t).limb(Limb.RIGHT_LEG) == Limb.State.BURST, "4 and 4, × 2.5, left the leg " + state(t).limb(Limb.RIGHT_LEG));
        h.succeed();
    }

    /** One nearly dead is killed by the first of a shot; the rest of the shot still bursts it, but no later shot does. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void theRestOfTheShotBurstsTheDead(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        t.setHealth(5);
        Snowball round = round(h, t, trunk(t), 3, null);
        hit(h, t, round, 8);
        h.assertTrue(t.isDeadOrDying() && !t.isBurst(), "8 × 3 of 30 burst it");
        hit(h, t, round, 20);
        h.assertTrue(t.isBurst(), "28 × 3 of 30 did not burst it");
        t.discard();
        Infected other = target(h, Archetype.SHAMBLER);
        other.setHealth(5);
        hit(h, other, round(h, other, trunk(other), 3, null), 8);
        hit(h, other, round(h, other, trunk(other), 4, null), 20);
        h.assertTrue(other.isDeadOrDying() && !other.isBurst(), "another shot burst a dead one");
        h.succeed();
    }

    /** One that crawls is mostly head to whoever strikes it: a blow too light for the core lands there. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void aCrawlerIsStruckInTheHead(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        hit(h, t, round(h, t, leg(t), 3, null), 8);
        ServerPlayer p = TestPlayers.fighter(h, PLAYER);
        h.runAfterDelay(2, () -> {
            try {
                h.assertTrue(t.getBbHeight() < 1, "it still stands");
                TestPlayers.wield(p, new ItemStack(Items.IRON_SWORD));
                strike(h, p, t, e -> e.position().add(0, 0.4, 0), false);
                float left = state(t).limbHealth(anatomy(t), Limb.HEAD);
                h.assertTrue(left < 15 && state(t).core(anatomy(t)) == 16, "it left the head " + left + " and the core " + state(t).core(anatomy(t)));
            } finally {
                TestPlayers.leave(p);
            }
            h.succeed();
        });
    }

    // --- helpers

    private static Vec3 leg(Infected t) {
        return onBody(t, 0.12, 0.4, 0);
    }

    private static Vec3 trunk(Infected t) {
        return onBody(t, 0, 1.1, 0);
    }

    private static List<FallenPart> fallen(Infected from) {
        return from.level().getEntitiesOfClass(FallenPart.class, from.getBoundingBox().inflate(5));
    }

    private static Zombie shooter(GameTestHelper h) {
        Zombie shooter = h.spawn(EntityType.ZOMBIE, new Vec3(2.5, 1, 2.5));
        shooter.setNoAi(true);
        return shooter;
    }

    /** A round from in front of {@code t} through {@code at}, just loosed, worth {@code worth} against a limb. */
    private static Snowball round(GameTestHelper h, Infected t, Vec3 at, float worth, @Nullable LivingEntity shooter) {
        Snowball round = new Snowball(EntityType.SNOWBALL, h.getLevel());
        round.setPos(at.add(0, 0, -15));
        round.setDeltaMovement(0, 0, 25);
        round.setOwner(shooter);
        TestSevering.worth(round, worth);
        return round;
    }

    private static void hit(GameTestHelper h, Infected t, Snowball round, float amount) {
        hit(h, t, round, amount, BULLET);
    }

    private static void hit(GameTestHelper h, Infected t, Snowball round, float amount, ResourceKey<DamageType> type) {
        t.invulnerableTime = 0;
        t.hurt(new DamageSource(h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type), round, round.getOwner()), amount);
        t.invulnerableTime = 0;
    }
}
