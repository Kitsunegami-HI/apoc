package dev.apoc.mobs.gametest;

import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.anatomy.Anatomies;
import dev.apoc.mobs.anatomy.AnatomyState;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Ladders and the human ladder: up to whoever is above, over a wall on each other's backs, and neither with no player about.
 * A player anywhere within 64 blocks counts, so each has a batch to itself. All stand on the arena's ground (y 0), with
 * the arena's lid off: it is five high.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class ClimbGameTests {
    private ClimbGameTests() {}

    /** Someone stands on a tower four high with a ladder up it: a shambler climbs the ladder and stands beside them. */
    @GameTest(template = MobsGameTests.ARENA, batch = "climb-ladder", skyAccess = true, timeoutTicks = 400)
    public static void aLadderIsClimbed(GameTestHelper h) {
        ServerPlayer looking = onlooker(h);
        IronGolem prey = tower(h);
        Infected t = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(9.5, 0, 3.5));
        h.runAfterDelay(2, () -> t.setTarget(prey));
        h.succeedWhen(() -> {
            Vec3 at = h.relativeVec(t.position());
            h.assertTrue(at.y > 3.9 && t.onGround(), "it is at " + at + ", target " + (t.getTarget() == prey));
            TestPlayers.leave(looking);
        });
    }

    /** Up a ladder through a floor, the wall it hangs on going on above: it steps off to a side it can stand on. */
    @GameTest(template = MobsGameTests.ARENA, batch = "climb-hatch", timeoutTicks = 400, skyAccess = true)
    public static void itStepsOffWhereThereIsAFloor(GameTestHelper h) {
        ServerPlayer looking = onlooker(h);
        for (int x = 4; x <= 14; x++) for (int z = 8; z <= 14; z++) h.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
        for (int y = 0; y <= 6; y++) h.setBlock(new BlockPos(9, y, 10), Blocks.STONE);
        for (int y = 0; y <= 3; y++) h.setBlock(new BlockPos(9, y, 9), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH));
        IronGolem prey = golem(h, new Vec3(12.5, 4, 12.5));
        Infected t = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(9.5, 0, 3.5));
        h.runAfterDelay(2, () -> t.setTarget(prey));
        h.succeedWhen(() -> {
            Vec3 at = h.relativeVec(t.position());
            h.assertTrue(at.y > 3.9 && t.onGround(), "it is at " + at);
            TestPlayers.leave(looking);
        });
    }

    /** With nobody to see it, it does not. */
    @GameTest(template = MobsGameTests.ARENA, batch = "climb-nobody", skyAccess = true, timeoutTicks = 300)
    public static void withNobodyNearTheyStayBelow(GameTestHelper h) {
        IronGolem prey = tower(h);
        Infected t = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(9.5, 0, 6.5));
        h.runAfterDelay(2, () -> t.setTarget(prey));
        h.onEachTick(() -> h.assertTrue(h.relativeVec(t.position()).y < 2, "it climbed with no player within 64 blocks"));
        h.runAfterDelay(200, h::succeed);
    }

    /** Six shamblers before a wall three high, all round their prey: some get over on the others' backs. */
    @GameTest(template = MobsGameTests.ARENA, batch = "climb-wall", skyAccess = true, timeoutTicks = 900)
    public static void theyGoOverAWallTogether(GameTestHelper h) {
        ServerPlayer looking = onlooker(h);
        IronGolem prey = ring(h, 3);
        List<Infected> all = new ArrayList<>();
        for (int i = 0; i < 6; i++) all.add(h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(5.5 + i, 0, 1.5)));
        h.runAfterDelay(2, () -> all.forEach(t -> t.setTarget(prey)));
        h.succeedWhen(() -> {
            List<Vec3> at = all.stream().map(t -> h.relativeVec(t.position())).toList();
            h.assertTrue(at.stream().anyMatch(p -> p.y < 0.5 && inside(p)), "none is inside; they are at " + at);
            TestPlayers.leave(looking);
        });
    }

    /** With both arms off it does not go up a ladder. */
    @GameTest(template = MobsGameTests.ARENA, batch = "climb-armless", timeoutTicks = 300, skyAccess = true)
    public static void withNoArmsItDoesNotClimb(GameTestHelper h) {
        ServerPlayer looking = onlooker(h);
        IronGolem prey = tower(h);
        Infected t = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(9.5, 0, 6.5));
        CompoundTag limbs = new CompoundTag();
        limbs.putIntArray("limb_states", new int[] {2, 2, 0, 0});
        AnatomyState state = AnatomyState.CODEC.parse(NbtOps.INSTANCE, limbs).getOrThrow();
        t.setData(Anatomies.STATE, state);
        t.anatomyChanged(Anatomies.of(t.getType()), state, null);
        h.assertTrue(t.isArmless(), "it has arms");
        h.runAfterDelay(2, () -> t.setTarget(prey));
        h.onEachTick(() -> h.assertTrue(h.relativeVec(t.position()).y < 1.5, "it climbed with no arms"));
        h.runAfterDelay(200, () -> {
            TestPlayers.leave(looking);
            h.succeed();
        });
    }

    /** One alone does not get over it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "climb-alone", skyAccess = true, timeoutTicks = 400)
    public static void oneAloneDoesNot(GameTestHelper h) {
        ServerPlayer looking = onlooker(h);
        IronGolem prey = ring(h, 3);
        Infected t = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 1.5));
        h.runAfterDelay(2, () -> t.setTarget(prey));
        h.onEachTick(() -> h.assertTrue(h.relativeVec(t.position()).y < 1.5 && !inside(h.relativeVec(t.position())), "alone, it is at " + h.relativeVec(t.position())));
        h.runAfterDelay(300, () -> {
            TestPlayers.leave(looking);
            h.succeed();
        });
    }

    private static boolean inside(Vec3 at) {
        return at.x > 6 && at.x < 12 && at.z > 7 && at.z < 13;
    }

    /** Someone the infected do not hunt, looking on. */
    private static ServerPlayer onlooker(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(1.5, 0, 15.5));
        p.setGameMode(GameType.CREATIVE);
        return p;
    }

    /** A solid tower, its top four blocks up, a ladder on its north side, and someone standing on it. */
    private static IronGolem tower(GameTestHelper h) {
        for (int x = 8; x <= 10; x++) for (int z = 10; z <= 12; z++) for (int y = 0; y <= 3; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        for (int y = 0; y <= 3; y++) h.setBlock(new BlockPos(9, y, 9), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH));
        return golem(h, new Vec3(9.5, 4, 12));
    }

    /** A closed ring of wall seven across and {@code high} high, someone in the middle of it. */
    private static IronGolem ring(GameTestHelper h, int high) {
        for (int x = 5; x <= 12; x++) {
            for (int z = 6; z <= 13; z++) {
                if (x == 5 || x == 12 || z == 6 || z == 13) for (int y = 0; y < high; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE_BRICKS);
            }
        }
        return golem(h, new Vec3(9, 0, 10));
    }

    private static IronGolem golem(GameTestHelper h, Vec3 at) {
        IronGolem golem = h.spawn(EntityType.IRON_GOLEM, at);
        golem.setNoAi(true);
        return golem;
    }
}
