package dev.apoc.mobs.gametest;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedDamage;
import dev.apoc.mobs.entity.InfectedTypes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Run with {@code ./gradlew :apoc-mobs:runGameTestServer}, or {@code /test runall} in a dev client. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class MobsGameTests {
    static final String EMPTY = "gametest/empty";
    /** 17 × 4 × 17 of air on the test floor, for the tests where things move. */
    static final String ARENA = "gametest/arena";

    private MobsGameTests() {}

    /** The mod loads with the lib it embeds. */
    @GameTest(template = EMPTY)
    public static void loadsWithLib(GameTestHelper h) {
        h.assertTrue(ModList.get().isLoaded(ApocMobs.MODID), "apoc-mobs is not loaded");
        h.assertTrue(ModList.get().isLoaded("apoc"), "apoc-lib is missing beside apoc-mobs");
        h.succeed();
    }

    /** Each archetype comes with its own health (shambler 30, runner 20), no armour, and in {@code #apoc:infected}. */
    @GameTest(template = EMPTY)
    public static void archetypesHaveTheirHealth(GameTestHelper h) {
        for (Archetype a : Archetype.values()) {
            Infected e = h.spawn(InfectedTypes.of(a), new Vec3(0.5, 1, 0.5));
            h.assertTrue(e.archetype() == a, a + " spawned as " + e.archetype());
            h.assertTrue(e.getMaxHealth() == a.health() && e.getHealth() == a.health(),
                    a + " has " + e.getHealth() + "/" + e.getMaxHealth() + " health, not " + a.health());
            h.assertTrue(e.getAttributeValue(Attributes.ARMOR) == 0, a + " has armour");
            h.assertTrue(e.getType().is(ApocTags.Entities.INFECTED), a + " is not in #apoc:infected");
        }
        h.assertTrue(Archetype.SHAMBLER.health() == 30 && Archetype.RUNNER.health() == 20, "the design doc's health changed");
        h.succeed();
    }

    /** The infected count each other as allies (and only each other): not a zombie, which is not in the tag. */
    @GameTest(template = EMPTY)
    public static void infectedAreAllies(GameTestHelper h) {
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(0.5, 1, 0.5));
        Infected runner = h.spawn(InfectedTypes.RUNNER.get(), new Vec3(0.5, 1, 0.5));
        Zombie zombie = h.spawn(EntityType.ZOMBIE, new Vec3(0.5, 1, 0.5));
        h.assertTrue(shambler.isAlliedTo(runner) && runner.isAlliedTo(shambler), "a shambler and a runner are not allies");
        h.assertFalse(shambler.isAlliedTo(zombie), "a shambler counts a zombie as an ally");
        h.succeed();
    }

    /** A claw is the infected's own damage type, and slashing for whoever reads the lib's tags (apoc-medical: bleeding). */
    @GameTest(template = EMPTY)
    public static void clawIsSlashing(GameTestHelper h) {
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(0.5, 1, 0.5));
        Villager villager = h.spawn(EntityType.VILLAGER, new Vec3(0.5, 1, 0.5));
        h.assertTrue(shambler.doHurtTarget(villager), "the claw did not land");
        DamageSource source = villager.getLastDamageSource();
        h.assertTrue(source != null && source.is(InfectedDamage.CLAW), "the villager was not clawed: " + source);
        h.assertTrue(source.is(ApocTags.DamageTypes.SLASHING), "a claw is not in #apoc:slashing");
        h.assertTrue(villager.getHealth() == villager.getMaxHealth() - 3, "a shambler's claw did not deal 3");
        h.succeed();
    }

    /** A runner breaks into a sprint at a target it sees and closes in; a shambler never runs. */
    @GameTest(template = ARENA, batch = "chase", timeoutTicks = 100)
    public static void runnerSprintsShamblerWalks(GameTestHelper h) {
        Infected runner = h.spawn(InfectedTypes.RUNNER.get(), new Vec3(2.5, 1, 2.5));
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(2.5, 1, 14.5));
        Villager prey = h.spawn(EntityType.VILLAGER, new Vec3(14.5, 1, 8.5));
        prey.setNoAi(true);
        runner.setTarget(prey);
        shambler.setTarget(prey);
        double start = runner.distanceTo(prey);
        boolean[] sprinted = {false};
        h.onEachTick(() -> {
            if (runner.isSprinting()) sprinted[0] = true;
            if (shambler.isSprinting()) h.fail("the shambler sprinted");
        });
        h.runAtTickTime(60, () -> {
            h.assertTrue(sprinted[0], "the runner never sprinted at a target in sight");
            h.assertTrue(runner.distanceTo(prey) < start - 4, "the runner did not close in: " + start + " → " + runner.distanceTo(prey));
            h.succeed();
        });
    }
}
