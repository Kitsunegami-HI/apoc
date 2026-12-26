package dev.apoc.mobs.gametest;

import static dev.apoc.mobs.gametest.AnatomyGameTests.anatomy;
import static dev.apoc.mobs.gametest.AnatomyGameTests.core;
import static dev.apoc.mobs.gametest.AnatomyGameTests.onBody;
import static dev.apoc.mobs.gametest.AnatomyGameTests.state;
import static dev.apoc.mobs.gametest.AnatomyGameTests.target;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Rounds from other mods' guns, as TaCZ and Superb Warfare deal them, with neither installed: a damage type that is none
 * of vanilla's projectiles ({@code #apoc_mobs:hits_where_struck}), from a bullet still where its step of flight began,
 * longer than from there to what it hits; and what goes through armour a hit of its own, with nothing of the half-second
 * of invulnerability between.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class GunGameTests {
    private static final ResourceKey<DamageType> BULLET = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("gametest/bullet"));
    private static final ResourceKey<DamageType> THROUGH = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("gametest/bullet_through"));

    private static final ResourceKey<DamageType> CORE_BREAKER = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("gametest/core_breaker"));

    private GunGameTests() {}

    /** A round strikes the core, piercing, or a limb, as an arrow does. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void aRoundStrikesWhereItFlies(GameTestHelper h) {
        Infected head = target(h, Archetype.SHAMBLER);
        fire(h, head, core(head).add(0, 0, -15), core(head), 4, 0);
        h.assertTrue(state(head).core(anatomy(head)) == 4, "a round of 4 should take 4 × 2 × 1.5 off the core's 16, left " + state(head).core(anatomy(head)));
        h.assertTrue(head.getHealth() == 22, "a round of 4 to the core should take 8 off 30, left " + head.getHealth());
        fire(h, head, core(head).add(0, 0, -15), core(head), 4, 0);
        h.assertTrue(state(head).shattered() && head.isDeadOrDying(), "a second round to the core did not shatter it");

        Infected leg = target(h, Archetype.SHAMBLER);
        Vec3 at = onBody(leg, 0.12, 0.4, 0);
        fire(h, leg, at.add(0, 0, -15), at, 8, 0);
        h.assertTrue(state(leg).limbHealth(anatomy(leg), Limb.RIGHT_LEG) == 4, "a round of 8 should take half off the leg, left " + state(leg).limbHealth(anatomy(leg), Limb.RIGHT_LEG));
        h.assertTrue(leg.getHealth() == 22, "a round of 8 to the leg left " + leg.getHealth());
        fire(h, leg, at.add(0, 0, -15), at, 8, 0);
        h.assertTrue(state(leg).limb(Limb.RIGHT_LEG) == Limb.State.CRIPPLED, "two rounds to the leg did not cripple it");
        h.succeed();
    }

    /** A round made to break cores strikes the core wherever it lands. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void aCoreBreakerStrikesTheCore(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        Vec3 leg = onBody(t, 0.12, 0.4, 0);
        fire(h, t, leg.add(0, 0, -15), leg, 4, 0, CORE_BREAKER);
        h.assertTrue(state(t).core(anatomy(t)) == 4 && t.getHealth() == 22, "to the leg, it left the core's 16 at " + state(t).core(anatomy(t)) + " and the body's 30 at " + t.getHealth());
        h.assertTrue(state(t).limbHealth(anatomy(t), Limb.RIGHT_LEG) == 8, "it left the leg " + state(t).limbHealth(anatomy(t), Limb.RIGHT_LEG));
        fire(h, t, leg.add(0, 0, -15), leg, 0, 4, CORE_BREAKER);
        h.assertTrue(state(t).shattered() && t.isDeadOrDying(), "a second round did not shatter the core");
        h.succeed();
    }

    /** Dealt in two goes, a round takes what it would in one, and rings once. */
    @GameTest(template = MobsGameTests.ARENA, batch = "guns-ring")
    public static void aRoundInTwoGoesIsOne(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        List<Vec3> rings = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> hear = e -> {
            if (e.getSound() != null && e.getSound().value() == MobsSounds.CORE_HIT.get()) rings.add(e.getPosition());
        };
        NeoForge.EVENT_BUS.addListener(hear);
        try {
            fire(h, t, core(t).add(0, 0, -15), core(t), 3, 1);
        } finally {
            NeoForge.EVENT_BUS.unregister(hear);
        }
        h.assertTrue(state(t).core(anatomy(t)) == 4, "3 and 1 should take (3 + 1) × 2 × 1.5 off the core's 16, left " + state(t).core(anatomy(t)));
        h.assertTrue(t.getHealth() == 22, "3 and 1 to the core should take 8 off 30, left " + t.getHealth());
        h.assertTrue(rings.size() == 1, "one round to the core rang " + rings.size() + " times");

        // All of it through armour: the first is nothing.
        rings.clear();
        Infected other = target(h, Archetype.SHAMBLER);
        NeoForge.EVENT_BUS.addListener(hear);
        try {
            fire(h, other, core(other).add(0, 0, -15), core(other), 0, 4);
        } finally {
            NeoForge.EVENT_BUS.unregister(hear);
        }
        h.assertTrue(state(other).core(anatomy(other)) == 4, "0 and 4 left the core's 16 at " + state(other).core(anatomy(other)));
        h.assertTrue(rings.size() == 1, "one round to the core, all of it through armour, rang " + rings.size() + " times");
        h.succeed();
    }

    /** One lying dormant is woken by the first of a round; the rest of it lands in the core too, though it stands by then. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void theRestOfARoundLandsWhereTheFirstDid(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        t.fallDormant();
        h.runAfterDelay(2, () -> {
            h.assertTrue(t.isLying() && t.getBbHeight() < 1, "it does not lie");
            fire(h, t, core(t).add(0, 0, -15), core(t), 2, 2);
            h.assertTrue(!t.isLying(), "the round did not wake it");
            h.assertTrue(state(t).core(anatomy(t)) == 4, "2 and 2 should take (2 + 2) × 2 × 1.5 off the core's 16, left " + state(t).core(anatomy(t)));
            h.succeed();
        });
    }

    /** One that comes in aslant lands where it meets the body, not where it came within a hand's breadth of it. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void oneAslantLandsWhereItMeetsTheBody(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        fire(h, t, onBody(t, -1.75, 1.05, 3.3), onBody(t, 0.25, 1.05, 0.3), 4, 0);
        h.assertTrue(state(t).limbHealth(anatomy(t), Limb.RIGHT_ARM) == 6, "it left the right arm " + state(t).limbHealth(anatomy(t), Limb.RIGHT_ARM));
        h.succeed();
    }

    /** One that passes just by it (a gun that makes up for lag) lands where it passed nearest, not where it would be later. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void oneJustByItLandsWhereItPassed(GameTestHelper h) {
        Infected t = target(h, Archetype.SHAMBLER);
        Vec3 at = onBody(t, 0.7, 1.1, 0);
        fire(h, t, at.add(0, 1.5, -5), at, 4, 0);
        h.assertTrue(state(t).limbHealth(anatomy(t), Limb.RIGHT_ARM) == 6, "past its right arm, it left the arm " + state(t).limbHealth(anatomy(t), Limb.RIGHT_ARM)
                + " and the leg " + state(t).limbHealth(anatomy(t), Limb.RIGHT_LEG));
        h.succeed();
    }

    /** A round from {@code from} through {@code at} deals {@code amount} to {@code t}, and then {@code through} past its armour. */
    private static void fire(GameTestHelper h, Infected t, Vec3 from, Vec3 at, float amount, float through) {
        fire(h, t, from, at, amount, through, null);
    }

    /** @param all the damage type of all of it, if it is another */
    private static void fire(GameTestHelper h, Infected t, Vec3 from, Vec3 at, float amount, float through, @Nullable ResourceKey<DamageType> all) {
        Snowball bullet = new Snowball(EntityType.SNOWBALL, h.getLevel());
        bullet.setPos(from);
        bullet.setDeltaMovement(at.subtract(from).normalize().scale(25));
        t.invulnerableTime = 0;
        t.hurt(source(h, all == null ? BULLET : all, bullet), amount);
        t.invulnerableTime = 0;
        t.hurt(source(h, all == null ? THROUGH : all, bullet), through);
        t.invulnerableTime = 0;
    }

    private static DamageSource source(GameTestHelper h, ResourceKey<DamageType> type, Snowball bullet) {
        return new DamageSource(h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type), bullet, null);
    }
}
