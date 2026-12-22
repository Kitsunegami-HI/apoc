package dev.apoc.raid.gametest;

import dev.apoc.lib.event.BuildingRenewedEvent;
import dev.apoc.lib.region.RegionPos;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.director.PlacedBlocks;
import dev.apoc.raid.director.SpawnMarkerBlockEntity;
import dev.apoc.raid.director.SpawnMarkers;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.loot.LootContainerBlockEntity;
import dev.apoc.raid.loot.world.SearchableBlocks;
import dev.apoc.raid.nest.Nesting;
import dev.apoc.raid.region.Regions;
import dev.apoc.raid.renewal.Buildings;
import dev.apoc.raid.renewal.Renewals;
import dev.apoc.raid.renewal.RenewedChunk;
import dev.apoc.raid.search.SearchState;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Fixed buildings put back with each refresh of the map ({@link Renewals}): a hut of stone in the arena, whose time is told
 * in a region far off. Each test has a batch of its own, for nobody else's players to be near.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class RenewalGameTests {
    private static final String ARENA = "gametest/arena";
    private static final int LOW = 3, HIGH = 9;
    private static final BlockPos DOOR = new BlockPos(6, 0, LOW), GLASS = new BlockPos(LOW, 1, 6), HOLE = new BlockPos(HIGH, 0, 6), CRATE = new BlockPos(4, 0, 8),
            MARKER = new BlockPos(8, 0, 8), CHEST = new BlockPos(5, 0, 5), BARREL = new BlockPos(7, 0, 5), BESIDE = new BlockPos(11, 0, 11);
    private static final ResourceLocation CRATES = ApocRaid.id("gametest/fixed"), POOL = ApocRaid.id("gametest/marker");
    /** Long enough for whatever is due to have been put back: it is looked at every second. */
    private static final int WHILE = 45;

    private RenewalGameTests() {}

    private static BoundingBox hut(GameTestHelper h) {
        return BoundingBox.fromCorners(h.absolutePos(new BlockPos(LOW, 0, LOW)), h.absolutePos(new BlockPos(HIGH, 3, HIGH)));
    }

    /** Builds the hut, a window, a door, a crate and a spawn marker in it, as it was made with the world: what is where. */
    private static Map<BlockPos, BlockState> build(GameTestHelper h) {
        RaidTestPlayers.leaveAll();
        ServerLevel level = h.getLevel();
        StandInBuildings.clear(level, hut(h));
        for (BlockPos p : BlockPos.betweenClosed(LOW, 0, LOW, HIGH, 3, HIGH)) {
            boolean wall = p.getX() == LOW || p.getX() == HIGH || p.getZ() == LOW || p.getZ() == HIGH || p.getY() == 3;
            put(h, p, (wall ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }
        put(h, GLASS, Blocks.GLASS.defaultBlockState());
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.SOUTH);
        put(h, DOOR, door);
        put(h, DOOR.above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        put(h, CRATE, Loot.BLOCK.get().defaultBlockState());
        h.<LootContainerBlockEntity>getBlockEntity(CRATE).setType(CRATES);
        put(h, MARKER, SpawnMarkers.BLOCK.get().defaultBlockState());
        CompoundTag data = new CompoundTag();
        data.putString("pool", POOL.toString());
        h.<SpawnMarkerBlockEntity>getBlockEntity(MARKER).loadCustomOnly(data, level.registryAccess());
        put(h, BARREL, Blocks.BARREL.defaultBlockState());
        put(h, BESIDE, Blocks.STONE.defaultBlockState());
        return blocks(h);
    }

    private static void put(GameTestHelper h, BlockPos pos, BlockState state) {
        h.getLevel().setBlock(h.absolutePos(pos), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static Map<BlockPos, BlockState> blocks(GameTestHelper h) {
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        BlockPos.betweenClosedStream(hut(h)).forEach(p -> blocks.put(p.immutable(), h.getLevel().getBlockState(p)));
        return blocks;
    }

    /** How many places are noted as changed in the hut's chunks. */
    private static int worn(GameTestHelper h) {
        return StandInBuildings.chunks(h.getLevel(), hut(h)).stream().filter(c -> c.hasData(Renewals.WEAR)).mapToInt(c -> c.getData(Renewals.WEAR).size()).sum();
    }

    private static void is(GameTestHelper h, BlockPos pos, Block block, String when) {
        BlockState state = h.getBlockState(pos);
        h.assertTrue(state.is(block), when + ", at " + pos.toShortString() + " there is " + state);
    }

    /** What a test goes on with, once the chunks round the hut have come in: before that nothing is put back there. */
    private static GameTestSequence onceLoaded(GameTestHelper h) {
        return onceLoaded(h, hut(h));
    }

    private static GameTestSequence onceLoaded(GameTestHelper h, BoundingBox box) {
        ServerLevel level = h.getLevel();
        return h.startSequence().thenWaitUntil(TestWaits.resting(() -> {
            StandInBuildings.chunks(level, box.inflatedBy(16)); // asked for, they come
            for (LevelChunk chunk : StandInBuildings.chunks(level, box)) h.assertTrue(level.areEntitiesLoaded(chunk.getPos().toLong()), "its chunks are not loaded");
        }));
    }

    private static void over(GameTestHelper h) {
        StandInBuildings.clear(h.getLevel(), hut(h));
        RaidTestPlayers.leaveAll();
    }

    /**
     * Whatever is done to a building stays done until the epoch at its home changes, and then all of it is as it was
     * built: a crate broken, a door left open, a window, a hole in a wall, a spawn marker built over. What was built in it
     * is gone with what was in that, and so is whose it was: a barrel somebody has set in the place of the building's is the
     * building's. A crate back in its place is one nobody has opened. Whoever stood in the hole is out of the wall. Beside
     * the building everything stays.
     */
    @GameTest(template = ARENA, batch = "renewal_whole", timeoutTicks = TestWaits.TIMEOUT)
    public static void aBuildingIsPutBackAsItWasBuilt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Map<BlockPos, BlockState> built = build(h);
        BlockPos home = StandInBuildings.stand(level, hut(h), true);
        LootContainerBlockEntity crate = h.getBlockEntity(CRATE);
        crate.prepare(Regions.forLoot(level, crate.getBlockPos()), null);
        h.assertTrue(crate.rolled() && !crate.search().isEmpty(), "the crate has nothing in it");

        for (BlockPos p : List.of(CRATE, GLASS, HOLE, HOLE.above(), BESIDE)) level.destroyBlock(h.absolutePos(p), true);
        BlockPos door = h.absolutePos(DOOR);
        ((DoorBlock) Blocks.OAK_DOOR).setOpen(null, level, level.getBlockState(door), door, true);
        h.setBlock(MARKER, Blocks.STONE);
        h.setBlock(CHEST, Blocks.CHEST);
        h.<ChestBlockEntity>getBlockEntity(CHEST).setItem(0, new ItemStack(Items.DIAMOND));
        PlacedBlocks.mark(level, h.absolutePos(MARKER), true);
        level.destroyBlock(h.absolutePos(BARREL), false);
        ServerPlayer player = RaidTestPlayers.at(h, 6.5, 0, 6.5);
        BlockPos floor = h.absolutePos(BARREL).below();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BARREL));
        player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(floor.getCenter().add(0, 0.5, 0), Direction.UP, floor, false)));
        RaidTestPlayers.leave(player);
        h.<BarrelBlockEntity>getBlockEntity(BARREL).setItem(0, new ItemStack(Items.DIAMOND));
        h.assertTrue(SearchableBlocks.kindAt(level, h.absolutePos(BARREL), h.getBlockState(BARREL)).isEmpty(), "a player's barrel is not theirs");
        Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, HOLE);
        Map<BlockPos, BlockState> changed = blocks(h);
        h.assertTrue(worn(h) == 9, "nine blocks have changed, and " + worn(h) + " are noted");

        onceLoaded(h).thenExecuteAfter(WHILE, () -> {
            h.assertTrue(blocks(h).equals(changed) && worn(h) == 9, "in the same epoch some of it was put back");
            Regions.refresh(level, RegionPos.of(h.absolutePos(CRATE)));
        }).thenExecuteAfter(WHILE, () -> {
            h.assertTrue(blocks(h).equals(changed), "it was put back by the epoch where it is, not at its home");
            Regions.refresh(level, RegionPos.of(home));
        }).thenWaitUntil(() -> h.assertTrue(worn(h) == 0, "it is not put back")).thenExecute(() -> {
            blocks(h).forEach((pos, state) -> h.assertTrue(state == built.get(pos), "at " + h.relativePos(pos) + " there is " + state + ", not " + built.get(pos)));
            h.assertTrue(StandInBuildings.chunks(level, hut(h)).stream().noneMatch(c -> c.hasData(Renewals.WEAR)), "its chunks keep notes of nothing");
            LootContainerBlockEntity again = h.getBlockEntity(CRATE);
            h.assertTrue(again.type().equals(CRATES) && again.search().isEmpty(), "the crate is a " + again.type() + " with " + again.search().size() + " slots");
            h.assertTrue(again.prepare(Regions.forLoot(level, again.getBlockPos()), null) && !again.search().isEmpty(), "the crate does not fill anew");
            h.assertTrue(h.<SpawnMarkerBlockEntity>getBlockEntity(MARKER).pool().filter(POOL::equals).isPresent(), "the spawn marker has forgotten its pool");
            h.assertFalse(PlacedBlocks.marked(level, h.absolutePos(MARKER)), "the spawn marker is a player's");
            h.assertTrue(SearchableBlocks.kindAt(level, h.absolutePos(BARREL), h.getBlockState(BARREL)).isPresent(), "the barrel is a player's");
            h.assertTrue(h.<BarrelBlockEntity>getBlockEntity(BARREL).isEmpty(), "what a player put in the barrel is still there");
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, AABB.of(hut(h)), e -> e.getItem().is(Items.DIAMOND)).isEmpty(), "the chest dropped what was in it");
            h.assertTrue(pig.isAlive() && level.noBlockCollision(pig, pig.getBoundingBox().deflate(1.0e-3)), "the pig is in the wall, at " + h.relativeVec(pig.position()));
            is(h, BESIDE, Blocks.AIR, "beside the building");
            over(h);
        }).thenSucceed();
    }

    /** Water let run in it runs dry once it is put back, outside it too. */
    @GameTest(template = ARENA, batch = "renewal_water", timeoutTicks = TestWaits.TIMEOUT)
    public static void whatRanOutOfItDries(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        build(h);
        BlockPos home = StandInBuildings.stand(level, hut(h), true), outside = DOOR.north(2);
        level.destroyBlock(h.absolutePos(DOOR), false);
        h.setBlock(DOOR.south(), Blocks.WATER);
        onceLoaded(h).thenWaitUntil(() -> is(h, outside, Blocks.WATER, "with water let run inside"))
                .thenExecuteAfter(WHILE, () -> Regions.refresh(level, RegionPos.of(home)))
                .thenWaitUntil(() -> {
                    is(h, DOOR.south(), Blocks.AIR, "where the water came from");
                    h.assertTrue(BlockPos.betweenClosedStream(hut(h).inflatedBy(8)).noneMatch(p -> level.getFluidState(p).is(FluidTags.WATER)), "there is water still");
                }).thenExecute(() -> over(h)).thenSucceed();
    }

    /** It is put back only once nobody is within 64 blocks; someone who only watches is nobody. */
    @GameTest(template = ARENA, batch = "renewal_near", timeoutTicks = TestWaits.TIMEOUT)
    public static void notWhileSomeoneIsNear(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        build(h);
        BlockPos home = StandInBuildings.stand(level, hut(h), true);
        ServerPlayer player = RaidTestPlayers.at(h, GLASS.getX() - 60, 1, GLASS.getZ());
        level.destroyBlock(h.absolutePos(GLASS), false);
        Regions.refresh(level, RegionPos.of(home));
        onceLoaded(h).thenExecuteAfter(WHILE, () -> {
            is(h, GLASS, Blocks.AIR, "with someone 60 blocks off");
            player.setPos(player.position().add(-5, 0, 0));
        }).thenExecuteAfter(WHILE, () -> {
            is(h, GLASS, Blocks.GLASS, "with nobody nearer than 65 blocks");
            player.setPos(h.absolutePos(CHEST).getCenter());
            level.destroyBlock(h.absolutePos(GLASS), false);
            Regions.refresh(level, RegionPos.of(home));
        }).thenExecuteAfter(WHILE, () -> {
            is(h, GLASS, Blocks.AIR, "with someone inside");
            player.setGameMode(GameType.SPECTATOR);
        }).thenExecuteAfter(WHILE, () -> {
            is(h, GLASS, Blocks.GLASS, "with someone watching");
            over(h);
        }).thenSucceed();
    }

    /**
     * What is done to a building after a refresh, while it waits for someone in it to leave, is of the new epoch: once they
     * have left, what was done before goes back and that stays, and it goes with the next. So does a barrel opened in the
     * first and broken in the second.
     */
    @GameTest(template = ARENA, batch = "renewal_meanwhile", timeoutTicks = TestWaits.TIMEOUT)
    public static void whatIsDoneAsItWaitsGoesWithTheNext(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Map<BlockPos, BlockState> built = build(h);
        BlockPos home = StandInBuildings.stand(level, hut(h), true);
        ServerPlayer player = RaidTestPlayers.at(h, 6.5, 0, 6.5);
        level.destroyBlock(h.absolutePos(GLASS), false);
        h.setBlock(BARREL, h.getBlockState(BARREL).setValue(BarrelBlock.OPEN, true));
        onceLoaded(h).thenExecute(() -> Regions.refresh(level, RegionPos.of(home))).thenExecuteAfter(WHILE, () -> {
            is(h, GLASS, Blocks.AIR, "with someone inside");
            for (BlockPos p : List.of(HOLE, CRATE, BARREL)) level.destroyBlock(h.absolutePos(p), false);
            h.setBlock(CHEST, Blocks.CHEST);
            h.<ChestBlockEntity>getBlockEntity(CHEST).setItem(0, new ItemStack(Items.DIAMOND));
            RaidTestPlayers.leave(player);
        }).thenExecuteAfter(WHILE, () -> {
            is(h, GLASS, Blocks.GLASS, "of the last epoch");
            for (BlockPos p : List.of(HOLE, CRATE, BARREL)) is(h, p, Blocks.AIR, "broken in this epoch");
            is(h, CHEST, Blocks.CHEST, "set down in this epoch");
            h.assertTrue(h.<ChestBlockEntity>getBlockEntity(CHEST).getItem(0).is(Items.DIAMOND), "the chest set down in this epoch has been emptied");
            Regions.refresh(level, RegionPos.of(home));
        }).thenExecuteAfter(WHILE, () -> {
            blocks(h).forEach((pos, state) -> h.assertTrue(state == built.get(pos), "in the next, at " + h.relativePos(pos) + " there is " + state + ", not " + built.get(pos)));
            h.assertTrue(worn(h) == 0, "its chunks keep notes of nothing");
            over(h);
        }).thenSucceed();
    }

    /**
     * What putting back a chunk's part sets off in the next chunk does not have that forget what is due there: a lamp back in
     * its place may light a hole before it is filled.
     */
    @GameTest(template = ARENA, batch = "renewal_next", timeoutTicks = TestWaits.TIMEOUT)
    public static void aHoleLitByWhatIsBackIsFilled(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RaidTestPlayers.leaveAll();
        BlockPos in = h.absolutePos(new BlockPos(0, 12, 6)), hole = new BlockPos((in.getX() >> 4) + 1 << 4, in.getY(), in.getZ()), lamp = hole.west();
        BoundingBox box = BoundingBox.fromCorners(lamp, hole);
        StandInBuildings.clear(level, box);
        for (BlockPos p : List.of(lamp, hole)) level.setBlock(p, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        BlockPos home = StandInBuildings.stand(level, box, true);
        boolean[] lit = {false};
        Consumer<BuildingRenewedEvent> light = e -> {
            if (!e.places().contains(lamp) || !level.getBlockState(hole).isAir()) return;
            level.setBlock(hole, Nesting.VEINS.get().defaultBlockState().setValue(MultifaceBlock.getFaceProperty(Direction.EAST), true), Block.UPDATE_CLIENTS);
            lit[0] = true;
        };
        NeoForge.EVENT_BUS.addListener(BuildingRenewedEvent.class, light);
        onceLoaded(h, box).thenExecute(() -> {
            // The first to change is the first to be put back.
            for (BlockPos p : List.of(lamp, hole)) level.destroyBlock(p, false);
            Regions.refresh(level, RegionPos.of(home));
        }).thenExecuteAfter(WHILE, () -> {
            NeoForge.EVENT_BUS.unregister(light);
            BlockState there = level.getBlockState(hole);
            boolean back = level.getBlockState(lamp).is(Blocks.STONE), due = StandInBuildings.chunks(level, box).stream().anyMatch(c -> c.hasData(Renewals.WEAR));
            StandInBuildings.clear(level, box);
            for (BlockPos p : List.of(lamp, hole)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            h.assertTrue(back && lit[0], "the lamp is " + (back ? "back, and lit nothing" : "not back"));
            h.assertTrue(there.is(Blocks.STONE) && !due, "where the hole was there is " + there + (due ? ", still due" : ""));
        }).thenSucceed();
    }

    /** One that is not renewed (a safehouse) stays as it is, and so does what is beside one that is, but for the ground right under it. */
    @GameTest(template = ARENA, batch = "renewal_others", timeoutTicks = TestWaits.TIMEOUT)
    public static void otherBuildingsStayAsTheyAre(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        build(h);
        BlockPos kept = StandInBuildings.stand(level, hut(h), false);
        BlockPos other = BESIDE.above(8), ground = other.below(5);
        List<BlockPos> beside = List.of(other.above(), other.east(), ground.below());
        BoundingBox at = new BoundingBox(h.absolutePos(other));
        BlockPos home = StandInBuildings.stand(level, at, true);
        // Their chunks, too, are told of every change.
        for (LevelChunk chunk : StandInBuildings.chunks(level, hut(h))) ((RenewedChunk) chunk).apoc_raid$setRenewed(true);
        for (BlockPos p : List.of(GLASS, HOLE, other, ground, beside.get(0), beside.get(1), beside.get(2))) level.setBlock(h.absolutePos(p), Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        Regions.refresh(level, RegionPos.of(home));
        Regions.refresh(level, RegionPos.of(kept));
        onceLoaded(h).thenExecuteAfter(WHILE, () -> {
            for (BlockPos p : List.of(other, ground)) is(h, p, Blocks.AIR, "in the renewed one, or right under it");
            for (BlockPos p : List.of(GLASS, HOLE)) is(h, p, Blocks.GOLD_BLOCK, "in one that is not renewed");
            for (BlockPos p : beside) {
                is(h, p, Blocks.GOLD_BLOCK, "beside the renewed one");
                h.setBlock(p, Blocks.AIR);
            }
            StandInBuildings.clear(level, at);
            over(h);
        }).thenSucceed();
    }

    /**
     * One over a border of two regions is refreshed as one: its crates, and what else is searched in it, fill anew in the
     * next epoch at its home, not in that of the region they are in.
     */
    @GameTest(template = ARENA, batch = "renewal_border")
    public static void oneOverABorderFillsAsOne(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        build(h);
        BlockPos home = StandInBuildings.stand(level, hut(h), false), barrel = h.absolutePos(BARREL);
        ServerPlayer player = RaidTestPlayers.at(h, 6.5, 0, 6.5);
        LootContainerBlockEntity crate = h.getBlockEntity(CRATE);
        Runnable open = () -> {
            crate.open(player);
            player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, new BlockHitResult(barrel.getCenter(), Direction.UP, barrel, false));
        };
        Supplier<SearchState> pile = () -> level.getChunkAt(barrel).getData(SearchableBlocks.DATA).pile(barrel, level.getBlockState(barrel)).search();
        open.run();
        for (SearchState search : List.of(crate.search(), pile.get())) {
            h.assertFalse(search.isEmpty(), "there is nothing in it");
            for (int i = 0; i < search.size(); i++) search.setItem(i, ItemStack.EMPTY);
        }
        Regions.refresh(level, RegionPos.of(h.absolutePos(CRATE)));
        open.run();
        h.assertTrue(crate.search().isEmpty() && pile.get().isEmpty(), "with a refresh where they are they filled: the crate " + !crate.search().isEmpty() + ", the barrel " + !pile.get().isEmpty());
        Regions.refresh(level, RegionPos.of(home));
        open.run();
        h.assertFalse(crate.search().isEmpty() || pile.get().isEmpty(), "with a refresh at its home there is nothing in: the crate " + crate.search().isEmpty() + ", the barrel " + pile.get().isEmpty());
        over(h);
        h.succeed();
    }

    /**
     * One whose chunk is not loaded as the epoch changes is put back as it loads, even for someone who comes to stand right
     * there with it: nobody has seen it yet. What was noted has been saved with the chunk.
     */
    @GameTest(template = ARENA, batch = "renewal_far", timeoutTicks = TestWaits.TIMEOUT)
    public static void oneFarOffIsPutBackAsItLoads(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        RaidTestPlayers.leaveAll();
        ChunkPos chunk = new ChunkPos(h.absolutePos(BlockPos.ZERO).offset(3000, 0, 1600));
        BlockPos crate = chunk.getMiddleBlockPosition(h.absolutePos(BlockPos.ZERO).getY() + 20), chest = crate.east();
        BoundingBox box = new BoundingBox(crate).inflatedBy(2);
        int[] seen = {0, 0}; // loaded, unloaded
        Consumer<ChunkEvent.Load> loads = e -> {
            if (e.getLevel() == level && e.getChunk().getPos().equals(chunk)) seen[0]++;
        };
        Consumer<ChunkEvent.Unload> unloads = e -> {
            if (e.getLevel() == level && e.getChunk().getPos().equals(chunk)) seen[1]++;
        };
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Load.class, loads);
        NeoForge.EVENT_BUS.addListener(ChunkEvent.Unload.class, unloads);
        StandInBuildings.clear(level, box);
        level.setChunkForced(chunk.x, chunk.z, true);
        BlockPos[] home = {null};
        new TestWaits.Steps(h, () -> {
            NeoForge.EVENT_BUS.unregister(loads);
            NeoForge.EVENT_BUS.unregister(unloads);
            StandInBuildings.clear(level, box);
            level.setChunkForced(chunk.x, chunk.z, false);
            RaidTestPlayers.leaveAll();
        }).then(() -> TestWaits.ticking(level, crate, 0), "its chunk does not tick", () -> {
            level.setBlock(chest, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(crate, Loot.BLOCK.get().defaultBlockState(), Block.UPDATE_CLIENTS);
            ((LootContainerBlockEntity) level.getBlockEntity(crate)).setType(CRATES);
            home[0] = StandInBuildings.stand(level, box, true);
            level.destroyBlock(crate, false);
            level.setBlock(chest, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
            h.assertTrue(level.getChunkAt(crate).getData(Renewals.WEAR).size() == 2, "two blocks have changed, and there are noted " + level.getChunkAt(crate).getData(Renewals.WEAR).size());
            seen[1] = 0;
            level.setChunkForced(chunk.x, chunk.z, false);
        }).then(() -> seen[1] > 0, "its chunk is not unloaded", () -> {
            Regions.refresh(level, RegionPos.of(home[0]));
            seen[0] = 0;
            level.setChunkForced(chunk.x, chunk.z, true);
            RaidTestPlayers.at(h, 0, 0, 0).setPos(crate.above().getBottomCenter());
        }).then(() -> seen[0] > 0 && TestWaits.ticking(level, crate, 0), "its chunk is not loaded again", () -> {})
                .then(() -> !level.getChunkAt(crate).hasData(Renewals.WEAR), "it is not put back", () -> {
            h.assertTrue(level.getBlockState(crate).is(Loot.BLOCK.get()) && level.getBlockState(chest).isAir(), "there are " + level.getBlockState(crate) + " and " + level.getBlockState(chest));
            h.assertTrue(((LootContainerBlockEntity) level.getBlockEntity(crate)).type().equals(CRATES), "the crate has forgotten its kind");
        }).succeed();
    }

    /**
     * What is changed for good is no damage: the last of making a chunk (a fence joining up as it first ticks), and what is
     * put there so in place of a damaged block. Neither is what comes and goes by its own rules, a nest's veins; a wall
     * behind them is.
     */
    @GameTest(template = ARENA, batch = "renewal_good", timeoutTicks = TestWaits.TIMEOUT)
    public static void whatIsChangedForGoodStays(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        build(h);
        BlockPos fence = h.absolutePos(CHEST), vein = h.absolutePos(HOLE).west();
        level.setBlock(fence, Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        level.setBlock(fence.east(), Blocks.OAK_FENCE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        BlockPos home = StandInBuildings.stand(level, hut(h), true);
        LevelChunk chunk = level.getChunkAt(fence);
        chunk.addPackedPostProcess(ProtoChunk.packOffsetCoordinates(fence), chunk.getSectionIndex(fence.getY()));
        chunk.postProcessGeneration();
        h.assertTrue(level.getBlockState(fence).getValue(FenceBlock.EAST), "the fence has not joined up");
        h.assertTrue(worn(h) == 0, "that is noted as damage");

        level.setBlock(vein, Nesting.VEINS.get().defaultBlockState().setValue(MultifaceBlock.getFaceProperty(Direction.EAST), true), Block.UPDATE_CLIENTS);
        h.assertTrue(worn(h) == 0, "a nest's vein is noted as damage");
        level.setBlock(vein, Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        for (BlockPos p : List.of(GLASS, GLASS.above())) level.destroyBlock(h.absolutePos(p), false);
        BuildingQuery.lasting(() -> level.setBlock(h.absolutePos(GLASS), Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS));
        h.assertTrue(worn(h) == 2, "two blocks are damaged, and " + worn(h) + " noted");
        Regions.refresh(level, RegionPos.of(home));
        onceLoaded(h).thenWaitUntil(() -> h.assertTrue(worn(h) == 0, "it is not put back")).thenExecute(() -> {
            is(h, GLASS, Blocks.IRON_BLOCK, "put there for good");
            is(h, GLASS.above(), Blocks.STONE, "beside that");
            h.assertTrue(level.getBlockState(vein).isAir(), "where the vein was there is " + level.getBlockState(vein));
            over(h);
        }).thenSucceed();
    }

    /** The world's structures are buildings: a place is in one if in a piece of it, and those of the tag are renewed. */
    @GameTest(template = ARENA, batch = "renewal_structures")
    public static void theWorldsStructuresAreBuildings(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(BlockPos.ZERO);
        Buildings villages = new Buildings(StructureTags.VILLAGE);
        BlockPos in = LootValueGameTests.stands(level, at.offset(5600, 0, 800), BuiltinStructures.VILLAGE_PLAINS), pyramid = LootValueGameTests.stands(level, at.offset(6400, 0, 800), BuiltinStructures.DESERT_PYRAMID);
        BuildingQuery.Building village = villages.at(level, in).orElseThrow();
        h.assertTrue(village.renewed() && village.type().equals(BuiltinStructures.VILLAGE_PLAINS.location()), "the village is " + village);
        h.assertTrue(village.home().equals(new ChunkPos(in).getMiddleBlockPosition(0)), "its time is told at " + village.home());
        h.assertTrue(villages.at(level, pyramid).filter(b -> !b.renewed()).isPresent(), "the pyramid is " + villages.at(level, pyramid));
        h.assertTrue(villages.at(level, in.above(60)).isEmpty(), "over the village is " + villages.at(level, in.above(60)));
        h.assertTrue(villages.renewedIn(level, level.getChunkAt(in)) && !villages.renewedIn(level, level.getChunkAt(pyramid)), "the chunks do not know what they hold");

        // Both are known to the game, too: it notes what changes in the village, and there alone.
        for (BlockPos p : List.of(in, in.above(60), pyramid)) {
            LevelChunk chunk = level.getChunkAt(p);
            Renewals.look(level, chunk);
            level.setBlock(p, level.getBlockState(p).is(Blocks.GOLD_BLOCK) ? Blocks.IRON_BLOCK.defaultBlockState() : Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            boolean noted = chunk.hasData(Renewals.WEAR) && chunk.getData(Renewals.WEAR).has(p);
            h.assertTrue(noted == p.equals(in), p.equals(in) ? "a block of the village is not noted" : "one of none is noted, at " + p);
        }
        h.succeed();
    }
}
