package dev.apoc.land.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.apoc.land.look.Trees;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/** Whoever walks the land, and raid's director that puts them there, on a slope of banks. By their ids alone: mods do not use each other's classes. */
@PrefixGameTestTemplate(false)
public final class SlopeCompatTests {
    private static final Logger LOG = LogUtils.getLogger();
    /** How many banks one goes up in a row. */
    private static final int BANKS = 5;
    private static final int TRIES = 500;

    private SlopeCompatTests() {}

    private static EntityType<?> type(String id) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse(id)).orElseThrow(() -> new IllegalStateException("there is no " + id));
    }

    /** An infected, a bandit and a companion walk up five banks in a row, a block higher with each. */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = "gametest/empty_48", timeoutTicks = 900)
    public static void allWalkUpASlopeOfBanks(GameTestHelper h) {
        Block bank = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("apoc_facility:turf_bank"));
        for (int x = 1; x <= 24; x++) for (int z = 1; z <= 33; z++) {
            int up = Math.clamp(x - 11, 0, BANKS);
            for (int y = 1; y <= 1 + up; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
            if (x >= 11 && up < BANKS) h.setBlock(new BlockPos(x, 2 + up, z), bank.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST));
            // Each on a lane of its own.
            if (z % 11 == 0) for (int y = 2; y <= 9; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        List<String> who = new ArrayList<>(List.of("apoc_mobs:shambler", "apoc_mobs:bandit"));
        if (ModList.get().isLoaded("apoc_companion")) who.add("apoc_companion:companion");
        List<Mob> mobs = new ArrayList<>();
        for (int i = 0; i < who.size(); i++) {
            Mob mob = (Mob) h.spawn(type(who.get(i)), new BlockPos(7, 2, 5 + 11 * i));
            mob.goalSelector.removeAllGoals(g -> true);
            mob.targetSelector.removeAllGoals(g -> true);
            mob.setPersistenceRequired();
            mobs.add(mob);
        }
        long from = h.getTick();
        h.onEachTick(() -> {
            for (int i = 0; i < mobs.size(); i++) {
                BlockPos to = h.absolutePos(new BlockPos(20, 2 + BANKS, 5 + 11 * i));
                if (mobs.get(i).getNavigation().isDone()) mobs.get(i).getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1);
            }
        });
        h.succeedWhen(() -> {
            for (int i = 0; i < mobs.size(); i++) {
                Vec3 at = h.relativeVec(mobs.get(i).position());
                h.assertTrue(at.x >= 11 + BANKS && at.y == 2 + BANKS, who.get(i) + " is only at " + at + " after " + (h.getTick() - from) + " ticks");
            }
            LOG.info("{} are up a slope of {} banks after {} ticks", who, BANKS, h.getTick() - from);
        });
    }

    /**
     * Raid's director brings as many to a hillside with the banks as without them: in the cell of a bank a monster collides, so
     * it finds fewer columns there to put one on, but it tries a dozen spots for each. Counted where the hills are steepest.
     */
    @GameTest(templateNamespace = CompatTests.NAMESPACE, template = "gametest/empty", timeoutTicks = 6000)
    public static void theDirectorStillFindsSpots(GameTestHelper h) throws ReflectiveOperationException {
        ServerLevel level = TestLand.level(h.getLevel().getServer(), TestLand.ONE);
        ChunkPos middle = TestLand.nearest(level, TestLand.look(level, "mist_wood").biomes()::contains, 48).orElseThrow();
        // As far as it puts anybody from a player, and one more.
        List<ChunkPos> chunks = ChunkPos.rangeClosed(middle, 5).toList();
        chunks.forEach(c -> level.setChunkForced(c.x, c.z, true));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(chunks.stream().allMatch(c -> level.isPositionEntityTicking(c.getMiddleBlockPosition(64))), "the land does not run yet")).thenExecute(() -> {
            try {
                count(h, level, middle, chunks);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            } finally {
                chunks.forEach(c -> level.setChunkForced(c.x, c.z, false));
            }
        }).thenSucceed();
    }

    private static void count(GameTestHelper h, ServerLevel level, ChunkPos middle, List<ChunkPos> chunks) throws ReflectiveOperationException {
        EntityType<?> infected = type("apoc_mobs:shambler");
        Map<Block, Set<Block>> banks = BankGameTests.banks(level);
        List<BlockPos> its = new ArrayList<>();
        for (ChunkPos c : chunks) for (BlockPos p : BlockPos.betweenClosed(c.getBlockAt(0, 0, 0), c.getBlockAt(15, 0, 15))) {
            BlockPos at = ground(level, p);
            if (banks.containsKey(level.getBlockState(at).getBlock())) its.add(at);
        }
        int[] with = found(level, infected, middle, chunks);
        for (BlockPos at : its) level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        int[] without = found(level, infected, middle, chunks);
        LOG.info("{} banks a chunk: an infected could stand on {} columns of a chunk, without the banks on {}; the director finds a spot {} times of {}, without them {}", its.size() / chunks.size(), with[0] / chunks.size(), without[0] / chunks.size(), with[1], TRIES, without[1]);
        h.assertTrue(its.size() > 50 * chunks.size(), "only " + its.size() + " banks lie there");
        h.assertTrue(without[1] * 2 > TRIES && with[1] * 5 >= without[1] * 4, "it finds a spot " + with[1] + " times, without the banks " + without[1]);
    }

    /** On how many columns of the land one can stand; and how often of {@link #TRIES} times the director finds somebody a spot. */
    private static int[] found(ServerLevel level, EntityType<?> type, ChunkPos middle, List<ChunkPos> chunks) throws ReflectiveOperationException {
        Class<?> director = Class.forName("dev.apoc.raid.director.Director"), settings = Class.forName("dev.apoc.raid.director.DirectorSettings");
        Method canStand = director.getDeclaredMethod("canStand", ServerLevel.class, EntityType.class, BlockPos.class);
        Method findSpawnPos = director.getDeclaredMethod("findSpawnPos", ServerLevel.class, List.class, EntityType.class, settings, RandomSource.class, Vec3.class);
        canStand.setAccessible(true);
        int columns = 0, spots = 0;
        for (ChunkPos c : chunks) for (BlockPos p : BlockPos.betweenClosed(c.getBlockAt(0, 0, 0), c.getBlockAt(15, 0, 15))) if ((boolean) canStand.invoke(null, level, type, ground(level, p))) columns++;
        FakePlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.nameUUIDFromBytes(new byte[] {7}), "[Walker]"));
        player.setPos(ground(level, middle.getMiddleBlockPosition(0)).getBottomCenter());
        Object its = settings.getMethod("withSwitches", boolean.class, List.class).invoke(settings.getField("DEFAULT").get(null), true, List.of(level.dimension().location()));
        RandomSource random = RandomSource.create(11);
        for (int i = 0; i < TRIES; i++) if (((Optional<?>) findSpawnPos.invoke(null, level, List.of(player), type, its, random, null)).isPresent()) spots++;
        return new int[] {columns, spots};
    }

    /** The cell over the ground of a column, under trees and plants. */
    private static BlockPos ground(ServerLevel level, BlockPos column) {
        BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        while (level.getBlockState(at.below()).is(Trees.TREES) || !level.getBlockState(at.below()).blocksMotion()) at = at.below();
        return at;
    }
}
