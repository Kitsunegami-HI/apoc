package dev.apoc.mobs.gametest;

import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.Breaking;
import dev.apoc.mobs.ai.GeneratorGoal;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The infected in a safehouse (#185): with no one they can get at they smash its generator. apoc-facility is not here, so
 * an iron block and a {@link House} stand in for it. Each test is a batch of its own: the stand-in is global, and who is
 * within 64 blocks matters.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class GeneratorGameTests {
    private static final BlockPos GENERATOR = new BlockPos(8, 0, 12);
    /** Inside, across the room from the generator. */
    private static final Vec3 ACROSS = new Vec3(8.5, 0, 6.5);

    private GeneratorGameTests() {}

    /** With no target it walks up to the generator and hits it, for its claw's damage, as often as it would a target. */
    @GameTest(template = MobsGameTests.ARENA, batch = "generator-smash", timeoutTicks = 400)
    public static void itSmashesTheGenerator(GameTestHelper h) {
        House house = new House(h, 10);
        ServerPlayer player = bystander(h);
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), ACROSS);
        h.succeedWhen(() -> {
            h.assertTrue(house.hits.size() >= 3, "it hit the generator " + house.hits.size() + " times");
            for (int i = 0; i < house.hits.size(); i++) {
                Hit hit = house.hits.get(i);
                h.assertTrue(hit.by == s && hit.at.equals(house.generator), "the hit was not its, on the generator");
                h.assertTrue(hit.damage == s.blow(false), "it hit for " + hit.damage + ", not " + s.blow(false));
                h.assertTrue(i == 0 || hit.time - house.hits.get(i - 1).time >= 20, "it hit twice within a second");
            }
            over(player);
        });
    }

    /** Nobody within 64 blocks: it leaves the generator alone. */
    @GameTest(template = MobsGameTests.ARENA, batch = "generator-alone")
    public static void withNobodyNearItLeavesItAlone(GameTestHelper h) {
        House house = new House(h, 10);
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), ACROSS);
        h.runAfterDelay(60, () -> {
            h.assertTrue(s.generator() == null && house.hits.isEmpty(), "with no player near it went for the generator");
            over(null);
            h.succeed();
        });
    }

    /** Dormant, it stays so; from outside, it does not come for the generator. */
    @GameTest(template = MobsGameTests.ARENA, batch = "generator-outside")
    public static void theDormantAndThoseOutsideLeaveItAlone(GameTestHelper h) {
        House house = new House(h, 6);
        ServerPlayer player = bystander(h);
        Infected outside = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 2.5));
        Infected dormant = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 9.5));
        dormant.fallDormant();
        // Two looks' time; much longer and the one outside might wander in.
        h.runAfterDelay(25, () -> {
            h.assertTrue(outside.generator() == null, "one outside goes for the generator");
            h.assertTrue(dormant.isDormant() && dormant.generator() == null && house.hits.isEmpty(), "a dormant one goes for the generator");
            over(player);
            h.succeed();
        });
    }

    /** A player it sees but cannot get at (up a pillar) sends it to the generator; down within reach, it goes for them. */
    @GameTest(template = MobsGameTests.ARENA, batch = "generator-player", timeoutTicks = 600)
    public static void aPlayerItCanGetAtComesFirst(GameTestHelper h) {
        House house = new House(h, 10);
        for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(5, y, 8), Blocks.STONE);
        ServerPlayer player = TestPlayers.fighter(h, new Vec3(5.5, 3, 8.5));
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), ACROSS);
        h.startSequence()
                .thenWaitUntil(() -> {
                    h.assertTrue(s.getTarget() == player, "it has not seen the player");
                    h.assertTrue(!house.hits.isEmpty(), "with the player out of reach it has not hit the generator");
                })
                .thenExecute(() -> {
                    Vec3 down = h.absoluteVec(new Vec3(8.5, 0, 9.5));
                    player.teleportTo(down.x, down.y, down.z);
                })
                .thenWaitUntil(() -> {
                    h.assertTrue(s.generator() == null, "with the player within reach it is still at the generator");
                    h.assertTrue(player.getLastHurtByMob() == s, "it has not struck the player");
                })
                .thenExecute(() -> over(player))
                .thenSucceed();
    }

    /** A door in the way to the generator it breaks, with no target behind it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "generator-door", timeoutTicks = 600)
    public static void itBreaksTheDoorToTheGenerator(GameTestHelper h) {
        Breaking.resetBudget();
        House house = new House(h, 10);
        ServerPlayer player = bystander(h);
        BlockPos door = ThreatGameTests.wall(h, Blocks.STONE.defaultBlockState(), true);
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), ACROSS);
        h.succeedWhen(() -> {
            h.assertBlockNotPresent(Blocks.OAK_DOOR, door);
            h.assertTrue(!house.hits.isEmpty() && s.getTarget() == null, "it has not reached the generator");
            over(player);
        });
    }

    /** A creative player in the arena: someone within 64 blocks, whom it does not hunt. */
    private static ServerPlayer bystander(GameTestHelper h) {
        ServerPlayer player = TestPlayers.fighter(h, new Vec3(2.5, 0, 2.5));
        player.setGameMode(GameType.CREATIVE);
        return player;
    }

    private static void over(@Nullable ServerPlayer player) {
        GeneratorGoal.setSafehousesForTests(null);
        if (player != null) TestPlayers.leave(player);
    }

    private record Hit(BlockPos at, float damage, @Nullable Entity by, long time) {}

    /** A safehouse round an iron block at {@link #GENERATOR}, always on, that keeps count of the hits. */
    private static final class House implements SafehouseQuery {
        final BlockPos generator;
        final int radius;
        final List<Hit> hits = new ArrayList<>();

        House(GameTestHelper h, int radius) {
            h.setBlock(GENERATOR, Blocks.IRON_BLOCK);
            this.generator = h.absolutePos(GENERATOR);
            this.radius = radius;
            GeneratorGoal.setSafehousesForTests(this);
        }

        @Override
        public List<Safehouse> active(ServerLevel level) {
            return List.of(new Safehouse(generator, radius));
        }

        @Override
        public boolean hit(ServerLevel level, BlockPos at, float damage, @Nullable Entity by) {
            hits.add(new Hit(at, damage, by, level.getGameTime()));
            return true;
        }
    }
}
