package dev.apoc.mobs.gametest;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.threat.Ability;
import dev.apoc.mobs.threat.Threat;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The threat level and the abilities it unlocks (design doc, mobs: T0 breaks doors and hears, T20 breaches and herds,
 * T35 leaps). The ones where things move run in batches of their own, so no other test's noise or bodies get in the way.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class ThreatGameTests {
    /** The walls run past the cleared ground on both sides, so the only way through is through. */
    private static final int WALL_FROM = -6, WALL_TO = 22, WALL_BLOCKS = (WALL_TO - WALL_FROM + 1) * 3;

    private ThreatGameTests() {}

    /** Added without spawn rules in a new world (T about 0), it draws the T0 abilities and nothing above. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void aNewWorldGivesTheT0Abilities(GameTestHelper h) {
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(0.5, 1, 0.5));
        h.runAfterDelay(1, () -> {
            h.assertTrue(s.threat() < 1, "the test site is at T " + s.threat());
            h.assertTrue(s.abilities().equals(Set.of(Ability.BREAK_DOORS, Ability.HEAR)), "drew " + s.abilities());
            h.assertFalse(s.canLeap(), "a T0 shambler leaps");
            h.assertTrue(s.getMaxHealth() < 30.5F, "near T0 its health grew to " + s.getMaxHealth());
            h.succeed();
        });
    }

    /** At T 60 it has every ability of M1's ladder, and more health and damage; its core stays as it was. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void threatScalesTheBodyNotTheCore(GameTestHelper h) {
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(0.5, 1, 0.5));
        s.draw(60, true);
        h.assertTrue(s.abilities().containsAll(Set.of(Ability.BREAK_DOORS, Ability.HEAR, Ability.BREACH, Ability.HERD, Ability.LEAP)),
                "T 60 drew only " + s.abilities());
        float health = (float) (30 * (1 + 60 * MobsConfig.healthPerLevel()));
        h.assertTrue(Math.abs(s.getMaxHealth() - health) < 1e-3 && Math.abs(s.getHealth() - health) < 1e-3,
                "T 60 health is " + s.getHealth() + "/" + s.getMaxHealth() + ", not " + health);
        h.assertTrue(s.getAttributeValue(Attributes.ATTACK_DAMAGE) > 3, "T 60 did not raise its damage");
        h.assertTrue(Anatomies.state(s).core(Anatomies.of(s.getType())) == 16, "T 60 hardened the core");
        h.assertTrue(s.canLeap(), "a T 60 shambler does not leap");
        // Saved and loaded, it keeps all of it.
        CompoundTag saved = s.saveWithoutId(new CompoundTag());
        Infected copy = InfectedTypes.SHAMBLER.get().create(h.getLevel());
        copy.load(saved);
        h.assertTrue(copy.threat() == 60 && copy.abilities().equals(s.abilities()), "the copy has " + copy.threat() + " " + copy.abilities());
        h.assertTrue(Math.abs(copy.getMaxHealth() - health) < 1e-3, "the copy's health is " + copy.getMaxHealth());
        h.succeed();
    }

    /** The local reckoning answers at the test site, and the runner always leaps. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void localThreatAndRunners(GameTestHelper h) {
        h.assertTrue(Threat.source() == Threat.Source.LOCAL, "without apoc-raid the threat should be local, is " + Threat.source());
        float t = Threat.at(h.getLevel(), h.absolutePos(BlockPos.ZERO));
        h.assertTrue(t >= 0 && t <= Threat.MAX, "T out of range: " + t);
        Infected r = h.spawn(InfectedTypes.RUNNER.get(), new Vec3(0.5, 1, 0.5));
        h.assertTrue(r.canLeap(), "a runner does not leap");
        h.succeed();
    }

    /** A noise sends one that hears to look; one without the ability stays put. */
    @GameTest(template = MobsGameTests.ARENA, batch = "hearing", timeoutTicks = 400)
    public static void itGoesToWhatItHears(GameTestHelper h) {
        Infected hears = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(2.5, 0, 2.5));
        Infected deaf = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(2.5, 0, 4.5));
        h.runAfterDelay(2, () -> {
            deaf.abilities().remove(Ability.HEAR);
            deaf.setNoAi(true);
            Vec3 noise = h.absoluteVec(new Vec3(10.5, 0, 10.5));
            NoiseEvent.post(h.getLevel(), noise, 24, ResourceLocation.fromNamespaceAndPath("apoc_mobs", "test"), null);
            h.assertTrue(hears.lead() != null, "it did not hear a noise 11 blocks off with a range of 24");
            h.assertTrue(deaf.lead() == null, "one without hearing heard");
            h.succeedWhen(() -> h.assertTrue(hears.position().distanceTo(noise) < 3, "it has not reached the noise (yet)"));
        });
    }

    /** With the herd ability it goes where the nearest of its kind that is going somewhere is going. */
    @GameTest(template = MobsGameTests.ARENA, batch = "herd", timeoutTicks = 100)
    public static void itFollowsTheHerd(GameTestHelper h) {
        Infected leader = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(4.5, 1, 4.5));
        Infected follower = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 1, 4.5));
        h.runAfterDelay(2, () -> {
            leader.setNoAi(true);
            Vec3 where = h.absoluteVec(new Vec3(4.5, 1, 14.5));
            leader.follow(where);
            follower.abilities().remove(Ability.HEAR);
            follower.abilities().add(Ability.HERD);
            h.succeedWhen(() -> h.assertTrue(where.equals(follower.lead()), "the follower has not taken up the herd's lead"));
        });
    }

    /** Doors at T0: it breaks a closed wooden door between it and its target. */
    @GameTest(template = MobsGameTests.ARENA, batch = "door", timeoutTicks = 500)
    public static void itBreaksADoor(GameTestHelper h) {
        Breaking.resetBudget();
        BlockPos door = wall(h, Blocks.STONE.defaultBlockState(), true);
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 3.5));
        Villager prey = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 0, 13.5));
        prey.setNoAi(true);
        h.runAfterDelay(2, () -> s.setTarget(prey));
        h.succeedWhen(() -> h.assertBlockNotPresent(Blocks.OAK_DOOR, door));
    }

    /** Glass takes the T20 ability: without it the wall holds; with it, it comes down. */
    @GameTest(template = MobsGameTests.ARENA, batch = "glass", timeoutTicks = 400)
    public static void glassNeedsBreach(GameTestHelper h) {
        Breaking.resetBudget();
        wall(h, Blocks.GLASS.defaultBlockState(), false);
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 3.5));
        Villager prey = h.spawn(EntityType.VILLAGER, new Vec3(8.5, 0, 13.5));
        prey.setNoAi(true);
        h.runAfterDelay(2, () -> s.setTarget(prey));
        h.runAtTickTime(160, () -> {
            h.assertTrue(glassLeft(h) == WALL_BLOCKS, "it broke glass without the ability to breach");
            s.abilities().add(Ability.BREACH);
            h.succeedWhen(() -> h.assertTrue(glassLeft(h) < WALL_BLOCKS, "it has not breached the glass (yet)"));
        });
    }

    /**
     * The rules before the budget: only the tag, the mobGriefing rule unless the pack turned it off, and then at most
     * four blocks a chunk per ten seconds.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "griefing")
    public static void breakingRulesAndBudget(GameTestHelper h) {
        Breaking.resetBudget();
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 8.5));
        BlockPos glass = h.absolutePos(new BlockPos(1, 0, 1));
        BlockPos stone = h.absolutePos(new BlockPos(1, 0, 2));
        h.getLevel().setBlockAndUpdate(glass, Blocks.GLASS.defaultBlockState());
        h.getLevel().setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        GameRules.BooleanValue griefing = h.getLevel().getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
        boolean wasGriefing = griefing.get();
        boolean wasObey = MobsConfig.obeyMobGriefing();
        try {
            h.assertTrue(Breaking.allowed(s, glass, Blocks.GLASS.defaultBlockState()), "glass is not breakable");
            h.assertFalse(Breaking.allowed(s, stone, Blocks.STONE.defaultBlockState()), "stone is breakable");
            griefing.set(false, h.getLevel().getServer());
            h.assertFalse(Breaking.allowed(s, glass, Blocks.GLASS.defaultBlockState()), "mobGriefing off, yet allowed");
            MobsConfig.setObeyMobGriefing(false);
            h.assertTrue(Breaking.allowed(s, glass, Blocks.GLASS.defaultBlockState()), "the pack's own budget does not override the rule");
            // Five glass blocks stacked in one chunk: four break, the fifth waits for the window.
            int broke = 0;
            for (int i = 0; i < 5; i++) {
                BlockPos at = h.absolutePos(new BlockPos(3, i, 3));
                h.getLevel().setBlockAndUpdate(at, Blocks.GLASS.defaultBlockState());
                if (Breaking.tryBreak(s, at)) broke++;
            }
            h.assertTrue(broke == MobsConfig.perChunk(), broke + " blocks broke in one chunk within ten seconds");
        } finally {
            griefing.set(wasGriefing, h.getLevel().getServer());
            MobsConfig.setObeyMobGriefing(wasObey);
            Breaking.resetBudget();
        }
        h.succeed();
    }

    /** A wall across the arena and past it at z 8, three high; with a closed oak door in the middle if {@code door}. Returns the door. */
    private static BlockPos wall(GameTestHelper h, BlockState block, boolean door) {
        for (int x = WALL_FROM; x <= WALL_TO; x++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 8), block);
        BlockPos at = new BlockPos(8, 0, 8);
        if (door) {
            BlockState d = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
            h.setBlock(at, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
            h.setBlock(at.above(), d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        }
        return at;
    }

    private static int glassLeft(GameTestHelper h) {
        int n = 0;
        for (int x = WALL_FROM; x <= WALL_TO; x++) for (int y = 0; y < 3; y++) if (h.getBlockState(new BlockPos(x, y, 8)).is(Blocks.GLASS)) n++;
        return n;
    }
}
