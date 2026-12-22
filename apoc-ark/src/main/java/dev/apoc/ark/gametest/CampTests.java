package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.camp.Camps;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.lib.service.BuildingQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StructureBlock;
import net.minecraft.world.level.block.entity.StructureBlockEntity;
import net.minecraft.world.level.block.state.properties.StructureMode;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The camp under the ark (decided item 49), put on the flat overworld, whose grass is at y {@value #GRASS}: each test has
 * ground of its own, far out. Neither apoc-raid nor apoc-trade is here, so the camp comes without its beacon and its
 * merchants.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class CampTests {
    private static final String ROOM = "gametest/room";
    static final String CAMP = "apoc_ark.camp";
    private static final ResourceLocation TEMPLATE = ApocArk.id("camp/placeholder_camp");
    private static final int GRASS = -61;
    /**
     * The GameTest server does not wait between ticks, and the ground has to be generated first: the waits for it rest
     * each tick ({@link Waits#eachTick}), so this is 40 seconds at least (8000 ticks alone ran out once on a busy machine).
     */
    private static final int TIMEOUT = 8000;
    /** How far the camp reaches from its middle, and the ground that is sloped round it. */
    private static final int HALF = 10, REACH = HALF + 12;

    private CampTests() {}

    private static ServerLevel surface(GameTestHelper h) {
        return h.getLevel().getServer().getLevel(Level.OVERWORLD);
    }

    /** Where this test's camp goes: far from anything, and elsewhere each run (the test world is kept). */
    private static BlockPos site(GameTestHelper h) {
        var random = h.getLevel().getRandom();
        return new BlockPos(500_000 + random.nextInt(2_000_000), GRASS, 500_000 + random.nextInt(2_000_000));
    }

    /** Shapes the ground round {@code middle}: the grass of each column {@code dx} east of it goes to the height given. */
    private static void shape(ServerLevel level, BlockPos middle, IntUnaryOperator height) {
        for (int dx = -REACH - 4; dx <= REACH + 4; dx++) {
            for (int dz = -REACH - 4; dz <= REACH + 4; dz++) {
                BlockPos grass = middle.offset(dx, 0, dz);
                for (int up = 1; up <= height.applyAsInt(dx); up++) {
                    level.setBlock(grass.above(up - 1), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                    level.setBlock(grass.above(up), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    private static int top(ServerLevel level, BlockPos column) {
        return level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ()) - 1;
    }

    /** The camp stands, its floor whole at {@code floor}, with ground under it, and the ferry's room free over the pad. */
    private static void stands(GameTestHelper h, BlockPos middle, int floor) {
        ServerLevel level = surface(h);
        BlockPos pad = middle.atY(floor);
        h.assertTrue(level.getBlockState(pad).is(Blocks.LIGHT_GRAY_CONCRETE), "in the middle of the pad is " + level.getBlockState(pad));
        h.assertTrue(level.getBlockState(pad.offset(3, 0, -3)).is(Blocks.YELLOW_CONCRETE), "the pad's edge is not at " + floor);
        h.assertTrue(level.noBlockCollision(null, new AABB(pad.above()).inflate(5, 0, 5).expandTowards(0, 4, 0)), "the ferry has no room");
        for (BlockPos p : BlockPos.betweenClosed(pad.offset(-HALF, 0, -HALF), pad.offset(HALF, 0, HALF))) {
            h.assertTrue(level.getBlockState(p).blocksMotion(), "a hole in the floor at " + p);
            h.assertTrue(level.getBlockState(p.below()).blocksMotion(), "nothing under the floor at " + p);
        }
        boolean machine = BlockPos.betweenClosedStream(pad.offset(-HALF, 1, -HALF), pad.offset(HALF, 5, HALF))
                .anyMatch(p -> level.getBlockState(p).is(ArkBlocks.DELIVERY_MACHINE.get()));
        boolean marker = BlockPos.betweenClosedStream(pad.offset(-HALF, 0, -HALF), pad.offset(HALF, 5, HALF)).anyMatch(p -> level.getBlockState(p).is(Blocks.STRUCTURE_BLOCK));
        h.assertTrue(machine && !marker, "no delivery machine, or a marker left");
    }

    /**
     * The ground leaves the camp gently: no column is as much higher or lower than the floor as it is far from the camp.
     */
    private static void gentle(GameTestHelper h, BlockPos middle, int floor) {
        ServerLevel level = surface(h);
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                int x = Math.max(0, Math.abs(dx) - HALF), z = Math.max(0, Math.abs(dz) - HALF);
                double out = Math.sqrt(x * x + z * z);
                if (out == 0 || out > REACH - HALF) continue;
                BlockPos here = middle.offset(dx, 0, dz);
                h.assertTrue(Math.abs(top(level, here) - floor) <= Math.max(0, out - 0.5), "a cliff at " + dx + " " + dz + " from the camp: " + (top(level, here) - floor));
            }
        }
    }

    /** Puts {@code template} at {@code at}, and once it is there, checks {@code then}. */
    private static void place(GameTestHelper h, ResourceLocation template, BlockPos at, Runnable then) {
        h.assertTrue(Camps.place(surface(h), template, at.getX(), at.getZ()), "there is no such camp");
        h.startSequence()
                .thenWaitUntil(Waits.eachTick(() -> h.assertFalse(Camps.coming(at.getX(), at.getZ()), "it is still on its way")))
                .thenExecute(then)
                .thenSucceed();
    }

    /** Loads the ground a test is about to shape. */
    private static BlockPos ground(GameTestHelper h) {
        BlockPos at = site(h);
        ChunkPos.rangeClosed(new ChunkPos(at.offset(-REACH - 4, 0, -REACH - 4)), new ChunkPos(at.offset(REACH + 4, 0, REACH + 4))).forEach(c -> surface(h).getChunk(c.x, c.z));
        return at;
    }

    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void onLevelGround(GameTestHelper h) {
        BlockPos at = site(h);
        place(h, TEMPLATE, at, () -> stands(h, at, GRASS));
    }

    /** By a cliff, on the low side: what stands in the camp's way is cut off, and sloped beside it. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void underACliff(GameTestHelper h) {
        BlockPos at = ground(h), trunk = at.offset(8, 9, 0);
        ServerLevel level = surface(h);
        shape(level, at, dx -> dx > 4 ? 8 : 0);
        level.setBlock(trunk, Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_CLIENTS);
        place(h, TEMPLATE, at, () -> {
            stands(h, at, GRASS);
            gentle(h, at, GRASS);
            h.assertTrue(level.getBlockState(trunk).isAir(), "a tree is left in the air");
            h.assertTrue(level.getBlockState(at.offset(HALF + 6, 4, 0)).is(Blocks.GRASS_BLOCK), "the slope is bare: " + level.getBlockState(at.offset(HALF + 6, 4, 0)));
        });
    }

    /** By a cliff, on the high side: what is missing under the camp is filled up, and sloped beside it. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void overACliff(GameTestHelper h) {
        BlockPos at = ground(h);
        ServerLevel level = surface(h);
        shape(level, at, dx -> dx > -5 ? 8 : 0);
        place(h, TEMPLATE, at, () -> {
            stands(h, at, GRASS + 8);
            gentle(h, at, GRASS + 8);
            for (int up = 1; up < 8; up++) h.assertTrue(level.getBlockState(at.offset(-HALF, up, 0)).blocksMotion(), "a hollow under the camp");
        });
    }

    /** On a cliff over water: the ground is sloped down to the water, and no further. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void overTheCoast(GameTestHelper h) {
        BlockPos at = ground(h);
        ServerLevel level = surface(h);
        shape(level, at, dx -> dx < 6 ? 8 : 0);
        for (int dx = 6; dx <= REACH + 4; dx++) {
            for (int dz = -REACH - 4; dz <= REACH + 4; dz++) {
                for (int down = 0; down < 2; down++) level.setBlock(at.offset(dx, -down, dz), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        place(h, TEMPLATE, at, () -> {
            stands(h, at, GRASS + 8);
            gentle(h, at, GRASS + 8);
            h.assertTrue(level.getBlockState(at.offset(HALF + 9, 0, 0)).is(Blocks.WATER), "the sea is filled up");
        });
    }

    /** On water: a platform, a block over it; the water round it stays. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void onWater(GameTestHelper h) {
        BlockPos at = ground(h);
        ServerLevel level = surface(h);
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) level.setBlock(at.offset(dx, 0, dz), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        place(h, TEMPLATE, at, () -> {
            stands(h, at, GRASS + 1);
            h.assertTrue(level.getBlockState(at.offset(HALF + 3, 0, 0)).is(Blocks.WATER), "the water beside it is gone");
        });
    }

    /** What its markers name goes in, if its mod is there; put there again, nobody stands there twice. All of it is there for good. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void markersBringWhatIsThere(GameTestHelper h) {
        ServerLevel level = h.getLevel(), surface = surface(h);
        ResourceLocation id = ApocArk.id("gametest/camp_markers");
        List<String> markers = List.of("apoc_ark:block minecraft:diamond_block minecraft:stone", "apoc_ark:block no_such_mod:block minecraft:gold_block",
                "apoc_ark:entity minecraft:armor_stand east {Invulnerable:1b}", "apoc_ark:entity no_such_mod:entity east {}", "apoc_ark:nonsense");
        BlockPos from = h.absolutePos(new BlockPos(1, 1, 1));
        for (int i = 0; i < markers.size(); i++) {
            BlockPos at = from.offset(i, 1, 0);
            level.setBlock(at.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(at, Blocks.STRUCTURE_BLOCK.defaultBlockState().setValue(StructureBlock.MODE, StructureMode.DATA), Block.UPDATE_CLIENTS);
            ((StructureBlockEntity) level.getBlockEntity(at)).setMetaData(markers.get(i));
        }
        level.getStructureManager().getOrCreate(id).fillFromWorld(level, from, new BlockPos(markers.size(), 2, 1), false, null);

        BlockPos at = site(h), first = at.offset(-markers.size() / 2, 1, 0);
        // Kept loaded, to see who stands there.
        List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(at.offset(-8, 0, -8)), new ChunkPos(at.offset(8, 0, 8))).toList();
        chunks.forEach(c -> surface.setChunkForced(c.x, c.z, true));
        List<Boolean> lasting = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> joins = e -> {
            if (e.getLevel() == surface && e.getEntity() instanceof ArmorStand stand && stand.blockPosition().closerThan(at, 16)) lasting.add(BuildingQuery.lasting());
        };
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, joins);
        h.assertTrue(Camps.place(surface, id, at.getX(), at.getZ()), "there is no such camp");
        h.startSequence()
                .thenWaitUntil(Waits.eachTick(() -> h.assertFalse(Camps.coming(at.getX(), at.getZ()), "it is still on its way")))
                .thenExecuteAfter(5, () -> Camps.place(surface, id, at.getX(), at.getZ()))
                .thenWaitUntil(Waits.eachTick(() -> h.assertFalse(Camps.coming(at.getX(), at.getZ()), "it is still on its way again")))
                .thenExecute(() -> {
                    h.assertTrue(surface.getBlockState(first).is(Blocks.DIAMOND_BLOCK), "a block that is there is not put in");
                    h.assertTrue(surface.getBlockState(first.east()).is(Blocks.GOLD_BLOCK), "a block whose mod is missing is " + surface.getBlockState(first.east()));
                    List<ArmorStand> stands = surface.getEntities(EntityType.ARMOR_STAND, new AABB(at).inflate(8), e -> true);
                    h.assertTrue(stands.size() == 1 && stands.getFirst().blockPosition().equals(first.east(2)) && stands.getFirst().getDirection() == Direction.EAST
                            && stands.getFirst().isInvulnerable(), "the one who should stand there: " + stands);
                    for (int i = 2; i < markers.size(); i++) h.assertTrue(surface.getBlockState(first.east(i)).isAir(), "marker " + i + " left " + surface.getBlockState(first.east(i)));
                    NeoForge.EVENT_BUS.unregister(joins);
                    h.assertTrue(!lasting.isEmpty() && !lasting.contains(false), "a building under it would take the camp for damage: " + lasting);
                    level.getStructureManager().remove(id);
                    chunks.forEach(c -> surface.setChunkForced(c.x, c.z, false));
                })
                .thenSucceed();
    }

    // ---- By itself, once.

    @BeforeBatch(batch = CAMP)
    public static void arkWithACamp(ServerLevel level) {
        var random = level.getRandom();
        int x = 3_000_000 + random.nextInt(2_000_000), z = -3_000_000 - random.nextInt(2_000_000);
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, x, z, 32).withCamp(TEMPLATE));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
    }

    @AfterBatch(batch = CAMP)
    public static void afterCamp(ServerLevel level) {
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    /** Where the ark is anchored, on the grass. */
    private static BlockPos anchor() {
        return ArkConfig.ship().anchor().map(a -> new BlockPos(a.x(), GRASS, a.z())).orElseThrow();
    }

    /** Under the ark a camp comes by itself, once; where the ark goes next, another; and one comes again when asked for. */
    @GameTest(template = ROOM, batch = CAMP, timeoutTicks = TIMEOUT)
    public static void oneComesUnderTheArk(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerLevel level = surface(h);
        BlockPos first = anchor(), next = first.offset(5000, 0, 0);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(level.getBlockState(first).is(Blocks.LIGHT_GRAY_CONCRETE), "no camp under the ark"))
                .thenExecute(() -> {
                    stands(h, first, GRASS);
                    level.setBlock(first, Blocks.TNT.defaultBlockState(), Block.UPDATE_CLIENTS);
                })
                .thenExecuteAfter(40, () -> {
                    h.assertTrue(level.getBlockState(first).is(Blocks.TNT), "the camp came back by itself");
                    h.assertTrue(Camps.place(server).equals(Optional.of(new ColumnPos(first.getX(), first.getZ()))), "none comes when asked for");
                })
                .thenWaitUntil(() -> h.assertTrue(level.getBlockState(first).is(Blocks.LIGHT_GRAY_CONCRETE), "none came when asked for"))
                .thenExecute(() -> {
                    ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, next.getX(), next.getZ(), 32).withCamp(TEMPLATE));
                })
                .thenWaitUntil(() -> h.assertTrue(level.getBlockState(next).is(Blocks.LIGHT_GRAY_CONCRETE), "no camp where the ark has gone"))
                .thenExecute(() -> {
                    ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, next.getX() + 5000, next.getZ(), 32));
                    h.assertTrue(Camps.place(server).isEmpty(), "an ark with no camp template got a camp");
                })
                .thenSucceed();
    }
}
