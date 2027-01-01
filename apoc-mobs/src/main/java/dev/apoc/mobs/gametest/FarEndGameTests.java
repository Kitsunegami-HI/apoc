package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.block.AshClot;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.threat.Ability;
import dev.apoc.mobs.threat.Peril;
import dev.apoc.mobs.threat.Threat;
import java.util.EnumSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What the infected are at the far end ({@link Peril}), and on the way there. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class FarEndGameTests {
    private static final Set<Ability> FAR = EnumSet.of(Ability.RUN, Ability.SLEEPLESS, Ability.RELENTLESS, Ability.MERCILESS, Ability.DIG, Ability.FIREPROOF);

    private FarEndGameTests() {}

    /** One that spawned in a region of {@code tier}, as the director has them spawn. */
    private static Infected at(GameTestHelper h, int tier, EntityType<Infected> type, Vec3 at, MobSpawnType how) {
        Integer was = Peril.everywhere(tier);
        try {
            Infected mob = h.spawn(type, at);
            mob.finalizeSpawn(h.getLevel(), h.getLevel().getCurrentDifficultyAt(mob.blockPosition()), how, null);
            return mob;
        } finally {
            Peril.everywhere(was);
        }
    }

    /** Near the origin nothing is other than it was; each tier out is as much worse as the one before; and a save keeps it. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void itGrowsWithTheDistance(GameTestHelper h) {
        Vec3 at = new Vec3(0.5, 1, 0.5);
        double[] health = new double[6];
        for (int tier = 1; tier <= 5; tier++) {
            Infected mob = at(h, tier, InfectedTypes.SHAMBLER.get(), at, MobSpawnType.NATURAL);
            float peril = (tier - 1) / 4F;
            h.assertTrue(mob.peril() == peril && mob.threat() >= peril * 100, "at tier " + tier + " it is " + mob.peril() + " far out, at T " + mob.threat());
            health[tier] = mob.getMaxHealth() / (1 + mob.threat() * MobsConfig.healthPerLevel());
            h.assertTrue(Math.abs(health[tier] - 30 * (1 + peril * (MobsConfig.farHealth() - 1))) < 0.01, "at tier " + tier + " its health, T aside, is " + health[tier]);
            h.assertTrue(mob.getHealth() == mob.getMaxHealth(), "it is not whole");
            if (tier == 1) h.assertTrue(FAR.stream().noneMatch(mob::has) && mob.isDormant() && mob.getArmorValue() == 0, "near the origin it has " + mob.abilities());
            if (tier == 5) {
                h.assertTrue(mob.abilities().containsAll(FAR) && !mob.isDormant() && mob.fireImmune(), "at the far end it has only " + mob.abilities());
                CompoundTag saved = mob.saveWithoutId(new CompoundTag());
                Infected copy = InfectedTypes.SHAMBLER.get().create(h.getLevel());
                copy.load(saved);
                h.assertTrue(copy.peril() == 1 && copy.getMaxHealth() == mob.getMaxHealth() && copy.abilities().equals(mob.abilities()), "the copy is another");
            }
            mob.discard();
        }
        h.assertTrue(Threat.forSpawn(h.getLevel(), h.absolutePos(BlockPos.ZERO)) < 10, "the tier did not go back");
        h.succeed();
    }

    /** Stone does not stop one of the far end: it is through a wall two thick while one from near the origin has not scratched it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "far-dig", timeoutTicks = 400)
    public static void itDigsThroughStone(GameTestHelper h) {
        TestPlayers.onlooker(h);
        // How much they may break is by the place, which is none of the far end: here it is not what is asked.
        h.onEachTick(Breaking::resetBudget);
        for (int x = -6; x <= 22; x++) for (int y = 0; y < 4; y++) for (int z = 8; z < 10; z++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        Villager prey = still(h, new Vec3(8.5, 0, 13.5));
        Infected near = at(h, 1, InfectedTypes.SHAMBLER.get(), new Vec3(4.5, 0, 4.5), MobSpawnType.EVENT);
        Infected far = at(h, 5, InfectedTypes.SHAMBLER.get(), new Vec3(10.5, 0, 4.5), MobSpawnType.EVENT);
        far.abilities().remove(Ability.BUILD);
        h.runAfterDelay(2, () -> {
            near.setTarget(prey);
            far.setTarget(prey);
        });
        h.succeedWhen(() -> h.assertTrue(h.relativeVec(far.position()).z > 10 && h.relativeVec(near.position()).z < 8, "it is not through (yet)"));
    }

    /** Down to one in a cellar with a floor of stone over it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "far-down", timeoutTicks = 500)
    public static void itDigsDown(GameTestHelper h) {
        TestPlayers.onlooker(h);
        // How much they may break is by the place, which is none of the far end: here it is not what is asked.
        h.onEachTick(Breaking::resetBudget);
        open(h);
        for (int x = 4; x <= 12; x++) for (int y = 0; y < 5; y++) for (int z = 4; z <= 12; z++) {
            h.setBlock(new BlockPos(x, y, z), y == 4 || x == 4 || x == 12 || z == 4 || z == 12 ? Blocks.STONE : Blocks.AIR);
        }
        Villager prey = still(h, new Vec3(8.5, 0, 8.5));
        Infected far = at(h, 5, InfectedTypes.SHAMBLER.get(), new Vec3(6.5, 5, 6.5), MobSpawnType.EVENT);
        h.runAfterDelay(2, () -> far.setTarget(prey));
        h.succeedWhen(() -> h.assertTrue(h.relativeVec(far.position()).y < 1, "it is still at " + h.relativeVec(far.position()) + " on "
                + h.getLevel().getBlockState(far.blockPosition().below()) + ", " + far.getNavigation().getPath() + ", after " + far.getTarget() + " " + far.goalSelector.getAvailableGoals().stream().filter(g -> g.isRunning()).map(g -> g.getGoal().getClass().getSimpleName()).toList()));
    }

    /** Up to one on a pillar nothing leads to, by steps it grows itself; and they fall apart again by themselves. */
    @GameTest(template = MobsGameTests.ARENA, batch = "far-build", timeoutTicks = 600)
    public static void itBuildsItsWayUp(GameTestHelper h) {
        TestPlayers.onlooker(h);
        // How much they may break is by the place, which is none of the far end: here it is not what is asked.
        h.onEachTick(Breaking::resetBudget);
        open(h);
        for (int y = 0; y < 5; y++) h.setBlock(new BlockPos(8, y, 12), Blocks.BEDROCK);
        Villager prey = still(h, new Vec3(8.5, 5, 12.5));
        Infected far = at(h, 5, InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 3.5), MobSpawnType.EVENT);
        far.abilities().add(Ability.BUILD);
        h.runAfterDelay(2, () -> far.setTarget(prey));
        h.succeedWhen(() -> {
            h.assertTrue(prey.getHealth() < prey.getMaxHealth() || !prey.isAlive(), "it has not got at them (yet), at " + h.relativeVec(far.position()));
            h.assertTrue(count(h, AshClot.BLOCK.get()) >= 3, "it got there without building");
        });
    }

    /** Over lava: it bridges it, or wades it unharmed. */
    @GameTest(template = MobsGameTests.ARENA, batch = "far-lava", timeoutTicks = 500)
    public static void lavaDoesNotStopIt(GameTestHelper h) {
        TestPlayers.onlooker(h);
        // How much they may break is by the place, which is none of the far end: here it is not what is asked.
        h.onEachTick(Breaking::resetBudget);
        for (int x = -6; x <= 22; x++) for (int z = 7; z < 11; z++) h.setBlock(new BlockPos(x, -1, z), Blocks.LAVA);
        Villager prey = still(h, new Vec3(8.5, 0, 14.5));
        Infected far = at(h, 5, InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 3.5), MobSpawnType.EVENT);
        far.abilities().add(Ability.BUILD);
        h.runAfterDelay(2, () -> far.setTarget(prey));
        h.succeedWhen(() -> {
            h.assertTrue(h.relativeVec(far.position()).z > 11, "it is not over (yet)");
            h.assertTrue(far.getHealth() == far.getMaxHealth(), "it was burnt");
        });
    }

    /** Many about one are many times as bad: near the origin vanilla's half second lets one blow in two through. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void aCrowdOfThemIsWorseThanOne(GameTestHelper h) {
        IronGolem prey = h.spawn(EntityType.IRON_GOLEM, new Vec3(0.5, 1, 0.5));
        prey.setNoAi(true);
        Infected near = at(h, 1, InfectedTypes.SHAMBLER.get(), new Vec3(1.5, 1, 0.5), MobSpawnType.EVENT), far = at(h, 5, InfectedTypes.SHAMBLER.get(), new Vec3(1.5, 1, 0.5), MobSpawnType.EVENT);
        near.setNoAi(true);
        far.setNoAi(true);
        near.doHurtTarget(prey);
        h.assertTrue(prey.invulnerableTime == 20, "near the origin who was struck is safe for " + (prey.invulnerableTime - 10));
        prey.invulnerableTime = 0;
        far.doHurtTarget(prey);
        h.assertTrue(prey.invulnerableTime == 10 + MobsConfig.breather(1) && MobsConfig.breather(1) < 10, "at the far end for " + (prey.invulnerableTime - 10));
        h.succeed();
    }

    /** On open ground it catches whoever runs: a player's sprint is 5.6 blocks a second. */
    @GameTest(template = MobsGameTests.ARENA, batch = "far-pace", timeoutTicks = 200)
    public static void itRunsAsFastAsAPlayer(GameTestHelper h) {
        TestPlayers.onlooker(h);
        Villager prey = still(h, new Vec3(8.5, 0, 15.5));
        Infected far = at(h, 5, InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 0.5), MobSpawnType.EVENT);
        double[] best = {0}, last = {0};
        h.runAfterDelay(2, () -> far.setTarget(prey));
        h.onEachTick(() -> {
            double z = h.relativeVec(far.position()).z;
            if (far.tickCount > 2) best[0] = Math.max(best[0], far.onGround() ? (z - last[0]) * 20 : 0);
            last[0] = z;
        });
        h.succeedWhen(() -> {
            h.assertTrue(far.canStrike(prey), "it is not there (yet)");
            ApocMobs.LOG.info("A shambler at the far end runs {} blocks a second", best[0]);
            h.assertTrue(best[0] > 4.5 && best[0] < 7.5, "it ran " + best[0] + " blocks a second");
        });
    }

    /** The arena has a ceiling nobody sees. */
    private static void open(GameTestHelper h) {
        for (BlockPos at : BlockPos.betweenClosed(0, 4, 0, 16, 12, 16)) h.setBlock(at, Blocks.AIR);
    }

    private static Villager still(GameTestHelper h, Vec3 at) {
        Villager prey = h.spawn(EntityType.VILLAGER, at);
        prey.setNoAi(true);
        prey.setPersistenceRequired();
        prey.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        return prey;
    }

    private static int count(GameTestHelper h, Block block) {
        int n = 0;
        for (int x = 0; x < 17; x++) for (int y = 0; y < 8; y++) for (int z = 0; z < 17; z++) if (h.getBlockState(new BlockPos(x, y, z)).is(block)) n++;
        return n;
    }
}
