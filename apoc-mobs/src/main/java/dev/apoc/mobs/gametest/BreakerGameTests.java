package dev.apoc.mobs.gametest;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.kind.Smash;
import dev.apoc.mobs.threat.Ability;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The breaker ({@link Smash}): its blow, the walls it takes down, and what is left of either without its right arm. All stand on the arena's ground (y 0). */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class BreakerGameTests {
    private BreakerGameTests() {}

    /** Its arm goes up for a second, then comes down on whoever still stands there: 7, blunt. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 100)
    public static void itSmashesWhoeverStandsStill(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.BREAKER.get(), new Vec3(8.5, 0, 8.5));
        IronGolem prey = golem(h, new Vec3(8.5, 0, 6.3));
        t.setTarget(prey);
        int[] raised = {0};
        h.onEachTick(() -> {
            if (t.act() == 20) raised[0]++;
        });
        h.succeedWhen(() -> {
            h.assertTrue(prey.getHealth() < prey.getMaxHealth(), "it has not struck (yet)");
            h.assertTrue(raised[0] >= 18 && prey.getHealth() == prey.getMaxHealth() - 7, "after " + raised[0] + " ticks it took " + (prey.getMaxHealth() - prey.getHealth()));
            h.assertTrue(prey.getLastDamageSource() != null && prey.getLastDamageSource().is(ApocTags.DamageTypes.BLUNT), "it struck with " + prey.getLastDamageSource());
        });
    }

    /** It does not turn while the arm goes up: whoever steps to its side is not there when it comes down. */
    @GameTest(template = MobsGameTests.ARENA, timeoutTicks = 100)
    public static void aStepAsideIsEnough(GameTestHelper h) {
        Infected t = h.spawn(InfectedTypes.BREAKER.get(), new Vec3(8.5, 0, 8.5));
        IronGolem prey = golem(h, new Vec3(8.5, 0, 6.3));
        t.setTarget(prey);
        h.onEachTick(() -> {
            if (t.act() == 20 && t.actProgress(0) > 0.5F) prey.moveTo(t.position().add(2.2, 0, 0.4));
        });
        h.succeedWhen(() -> {
            h.assertTrue(t.act() < 0, "it has not come down (yet)");
            h.assertTrue(prey.getHealth() == prey.getMaxHealth(), "it struck one beside it");
        });
    }

    /** Stone does not stop it, as it does the others: shut in with walls of it, it comes out. */
    @GameTest(template = MobsGameTests.ARENA, batch = "breaker-wall", timeoutTicks = 500)
    public static void itTakesDownAWall(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Breaking.resetBudget();
        for (int x = 6; x <= 10; x++) {
            for (int z = 9; z <= 13; z++) {
                for (int y = 0; y <= 2; y++) if (x == 6 || x == 10 || z == 9 || z == 13 || y == 2) h.setBlock(new BlockPos(x, y, z), Blocks.STONE_BRICKS);
            }
        }
        Infected t = h.spawn(InfectedTypes.BREAKER.get(), new Vec3(8.5, 0, 11.5));
        IronGolem prey = golem(h, new Vec3(8.5, 0, 3.5));
        h.runAfterDelay(2, () -> t.setTarget(prey));
        h.succeedWhen(() -> h.assertTrue(h.relativeVec(t.position()).z < 9, "it is still inside, at " + h.relativeVec(t.position())));
    }

    /** What its arm may take down: anything that can be broken, but what holds something and what is spared; for the rest it is as the others. */
    @GameTest(template = MobsGameTests.ARENA, batch = "breaker-allowed")
    public static void whatItMayTakeDown(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Infected t = h.spawn(InfectedTypes.BREAKER.get(), new Vec3(8.5, 0, 8.5)), other = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 6.5));
        t.setNoAi(true);
        other.setNoAi(true);
        other.abilities().add(Ability.BREACH);
        BlockPos at = new BlockPos(4, 0, 4);
        for (Block block : new Block[] {Blocks.STONE, Blocks.BRICKS, Blocks.IRON_BLOCK, Blocks.OAK_PLANKS}) h.assertTrue(may(h, t, at, block), "it may not take down " + block);
        for (Block block : new Block[] {Blocks.BEDROCK, Blocks.CHEST, Blocks.REINFORCED_DEEPSLATE}) h.assertFalse(may(h, t, at, block), "it may take down " + block);
        h.assertFalse(may(h, other, at, Blocks.STONE), "a shambler may take down stone");
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 5.5));
        other.discard();
        try {
            // Three iron-axe blows are enough for an arm of 16; the left one stays.
            TestPlayers.wield(p, new ItemStack(Items.IRON_AXE));
            for (int i = 0; i < 3 && t.hasSmashingArm(); i++) {
                t.setYBodyRot(180);
                t.setYHeadRot(180);
                t.invulnerableTime = 0;
                TestPlayers.charge(p, true);
                TestPlayers.aim(p, AnatomyGameTests.onBody(t, 0.4, 1.1, 0.4));
                p.attack(t);
            }
        } finally {
            TestPlayers.leave(p);
        }
        h.assertTrue(t.isAlive() && t.limb(Limb.RIGHT_ARM) == Limb.State.SEVERED && t.limb(Limb.LEFT_ARM) == Limb.State.INTACT, "its arms are " + t.limb(Limb.RIGHT_ARM) + " and " + t.limb(Limb.LEFT_ARM));
        h.assertFalse(may(h, t, at, Blocks.STONE), "without its arm it may take down stone");
        h.succeed();
    }

    private static boolean may(GameTestHelper h, Infected t, BlockPos at, Block block) {
        h.setBlock(at, block);
        return Breaking.allowed(t, h.absolutePos(at), h.getBlockState(at));
    }

    private static IronGolem golem(GameTestHelper h, Vec3 at) {
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, at);
        golem.setNoAi(true);
        return golem;
    }
}
