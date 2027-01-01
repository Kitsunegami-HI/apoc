package dev.apoc.instance.gametest;

import com.mojang.logging.LogUtils;
import com.mojang.math.OctahedralGroup;
import dev.apoc.instance.ApocInstance;
import dev.apoc.instance.DeployPoints;
import dev.apoc.instance.Instance;
import dev.apoc.instance.Instance.Phase;
import dev.apoc.instance.InstanceConfig;
import dev.apoc.instance.InstanceKind;
import dev.apoc.instance.InstanceKinds;
import dev.apoc.instance.Instances;
import dev.apoc.instance.Visits;
import dev.apoc.instance.blueprint.Blueprint;
import dev.apoc.instance.blueprint.Canvas;
import dev.apoc.instance.blueprint.Drawing;
import dev.apoc.instance.check.Check;
import dev.apoc.instance.mixin.ServerLevelAccess;
import dev.apoc.instance.world.Plot;
import dev.apoc.instance.world.PlotGenerator;
import dev.apoc.instance.world.SavedChunks;
import dev.apoc.instance.world.Setting;
import dev.apoc.lib.attach.TravelPermit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.entity.Visibility;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * Instances put up in the real dimensions ({@link TestLevels}) and gone from the real save again. The house and the shed are
 * made by {@code tools/gametest_buildings.py}. The tests that count on which plot is given run by themselves, in the
 * batches {@value #ALONE}*; the rest run side by side, and may not have more than {@code mostOpen} instances between them.
 */
@GameTestHolder(ApocInstance.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = ApocInstance.MODID)
public final class InstanceGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String GROUND = "gametest/ground";
    private static final String ALONE = "apoc_instance.alone_";
    private static final ResourceLocation HOUSE = ApocInstance.id("gametest/house"), CELLAR = ApocInstance.id("gametest/cellar"), SHED = ApocInstance.id("gametest/shed");
    /** What of the house the level keeps a list of: four beds, and a smithing, a cartography and a fletching table and a barrel, which villagers work at. */
    private static final long LISTED = 8;
    /** Those who changed to one of the instances' dimensions with leave to. */
    private static final Set<Entity> PERMITTED = new HashSet<>();

    private InstanceGameTests() {}

    // ---- Helpers.

    static Instances instances(GameTestHelper h) {
        return Instances.of(h.getLevel().getServer());
    }

    static ServerLevel level(GameTestHelper h, Instance instance) {
        return instance.setting().level(h.getLevel().getServer());
    }

    static Instance open(GameTestHelper h, ResourceLocation kind) {
        Instances.Opened opened = instances(h).open(kind, null);
        if (opened.instance() == null) h.fail("not opened: " + opened.why().getString());
        return opened.instance();
    }

    private static Drawing drawing(ServerLevel level, Instance instance) {
        return Drawing.of(level, instance.kind().orElseThrow());
    }

    static BlockPos at(Instance instance, int x, int y, int z) {
        return new BlockPos(instance.corner().getMinBlockX() + x, 64 + y, instance.corner().getMinBlockZ() + z);
    }

    static AABB box(Instance instance) {
        return AABB.encapsulatingFullBlocks(at(instance, 0, 0, 0), at(instance, 47, 40, 31));
    }

    /** How many blocks differ from the building as it was drawn. */
    private static int different(ServerLevel level, Instance instance) {
        Drawing drawing = drawing(level, instance);
        Canvas canvas = drawing.canvas();
        BlockPos corner = instance.corner().getWorldPosition();
        int different = 0;
        for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, instance.blueprint().orElseThrow().chunksWide() * 16 - 1, 255, instance.blueprint().orElseThrow().chunksDeep() * 16 - 1)) {
            // Under the stations of the dream, and about them, lies its ground.
            if (instance.setting() == Setting.DREAM && pos.getY() <= Drawing.FOOT && canvas.getBlockState(pos).isAir()) continue;
            if (level.getBlockState(corner.offset(pos)) != canvas.getBlockState(pos)) different++;
        }
        return different;
    }

    /**
     * {@code check}, to wait on, after 5 ms: the GameTest server does not wait between ticks, and chunks are made, saved and
     * struck out by other threads, so a limit in ticks alone may be over before they are.
     */
    static Runnable eachTick(Runnable check) {
        return () -> {
            long until = System.nanoTime() + 5_000_000L;
            for (long left = 5_000_000L; left > 0; left = until - System.nanoTime()) LockSupport.parkNanos(left);
            check.run();
        };
    }

    private static List<ChunkPos> chunksAround(Instance instance, int margin) {
        ChunkPos corner = instance.corner();
        Blueprint building = instance.blueprint().orElseThrow();
        return ChunkPos.rangeClosed(new ChunkPos(corner.x - margin, corner.z - margin),
                new ChunkPos(corner.x + building.chunksWide() - 1 + margin, corner.z + building.chunksDeep() - 1 + margin)).toList();
    }

    /** Fails if the save has anything left of {@code instance}, twelve chunks round it too. */
    private static void nothingSaved(GameTestHelper h, Instance instance) {
        ServerLevel level = level(h, instance);
        SavedChunks saved = new SavedChunks(level);
        List<ChunkPos> left = chunksAround(instance, 12).stream().filter(pos -> saved.saved(pos).join()).toList();
        h.assertTrue(left.isEmpty(), left.size() + " chunks are in the save still: " + left.stream().limit(5).toList());
    }

    static Runnable open(GameTestHelper h, Instance[] instance) {
        return eachTick(() -> h.assertTrue(instance[0] != null && instance[0].phase() == Phase.OPEN, "does not stand yet"));
    }

    static Runnable gone(GameTestHelper h, Instance[] instance) {
        return eachTick(() -> h.assertTrue(instance[0] != null && instances(h).get(instance[0].id()).isEmpty(), "not gone yet"));
    }

    static GameTestSequence closed(GameTestSequence sequence, GameTestHelper h, Instance instance) {
        return sequence.thenExecute(() -> instances(h).close(instance)).thenWaitUntil(eachTick(() -> h.assertTrue(instances(h).get(instance.id()).isEmpty(), "not gone yet: " + instance.phase())));
    }

    static GameTestSequence stands(GameTestHelper h, Instance instance) {
        return h.startSequence().thenWaitUntil(eachTick(() -> h.assertTrue(instance.phase() == Phase.OPEN, "does not stand yet")));
    }

    @SubscribeEvent
    static void onTravel(EntityTravelToDimensionEvent event) {
        if (TravelPermit.holds(event.getEntity(), event.getDimension())) PERMITTED.add(event.getEntity());
    }

    // ---- The dimensions.

    @GameTest(template = GROUND)
    public static void theDimensionsStandStill(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        for (Setting setting : Setting.values()) {
            ServerLevel level = setting.level(server);
            h.assertTrue(level != null && level.getChunkSource().getGenerator() instanceof PlotGenerator, setting + " has not its generator");
            h.assertTrue(level.dimensionType().hasFixedTime(), setting + ": the hour moves");
            h.assertValueEqual(level.dimensionType().hasSkyLight(), setting != Setting.INDOORS, setting + " has a sky");
            h.assertTrue(level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().stream().allMatch(b -> !b.value().hasPrecipitation()
                    && b.value().getMobSettings().getMobs(MobCategory.MONSTER).isEmpty()), setting + ": something spawns, or it rains");
        }
        h.succeed();
    }

    /** It rains and thunders in the overworld; not there. */
    @GameTest(template = GROUND, batch = ALONE + "weather", timeoutTicks = 20000)
    public static void itNeverRainsThere(GameTestHelper h) {
        ServerLevel overworld = h.getLevel(), there = Setting.OPEN_AIR.level(overworld.getServer());
        overworld.setWeatherParameters(0, 6000, true, true);
        h.startSequence().thenIdle(120).thenExecute(() -> {
            h.assertTrue(overworld.isRaining() && overworld.isThundering(), "it does not rain in the overworld");
            h.assertTrue(there.getRainLevel(1) == 0 && there.getThunderLevel(1) == 0, "it rains there too");
            overworld.setWeatherParameters(20000000, 20000000, false, false);
        }).thenSucceed();
    }

    // ---- Putting one up.

    /** Buildings are read on several threads at once, so vanilla's tables have to be full before the first of them ({@link Drawing#fillTables}). */
    @GameTest(template = GROUND)
    public static void vanillasTablesAreFull(GameTestHelper h) {
        for (OctahedralGroup turn : OctahedralGroup.values()) {
            Map<Direction, Direction> table = ObfuscationReflectionHelper.getPrivateValue(OctahedralGroup.class, turn, "rotatedDirections");
            h.assertTrue(table != null && table.size() == Direction.values().length, "how " + turn + " turns is not filled in");
        }
        h.succeed();
    }

    @GameTest(template = GROUND, timeoutTicks = 20000)
    public static void theWholeBuildingStands(GameTestHelper h) {
        Instance house = open(h, HOUSE);
        ServerLevel level = level(h, house);
        closed(stands(h, house).thenExecute(() -> {
            Blueprint building = house.blueprint().orElseThrow();
            h.assertTrue(building.wide() == 40 && building.high() == 13 && building.deep() == 24, "it is " + building.wide() + " by " + building.high() + " by " + building.deep());
            h.assertValueEqual(different(level, house), 0, "blocks that are not as drawn");
            // The jigsaw became the block it says, the markers air.
            h.assertTrue(level.getBlockState(at(house, 23, 1, 10)).is(Blocks.STONE), "the jigsaw is there still");
            h.assertTrue(level.getBlockState(at(house, 4, 2, 4)).isAir(), "the marker is there still");
            h.assertTrue(level.getChunkAt(at(house, 0, 0, 0)).isLightCorrect(), "it is not lit");
            h.assertValueEqual(level.getBrightness(LightLayer.BLOCK, at(house, 6, 3, 20)), 14, "the light over the lantern");
            h.assertValueEqual(level.getBrightness(LightLayer.SKY, at(house, 6, 2, 6)), 15, "the light of the sky");
        }), h, house).thenSucceed();
    }

    @GameTest(template = GROUND, timeoutTicks = 20000)
    public static void whatIsInTheBlocksIsThere(GameTestHelper h) {
        Instance house = open(h, HOUSE);
        ServerLevel level = level(h, house);
        closed(stands(h, house).thenExecute(() -> {
            ChestBlockEntity chest = (ChestBlockEntity) level.getBlockEntity(at(house, 12, 2, 2));
            h.assertTrue(chest != null && chest.getLootTable() != null && chest.getLootTableSeed() == 0, "the chest has no loot, or the same in each instance");
            BarrelBlockEntity barrel = (BarrelBlockEntity) level.getBlockEntity(at(house, 14, 2, 2));
            h.assertTrue(barrel != null && barrel.getItem(0).is(Items.BREAD) && barrel.getItem(0).getCount() == 5, "there is no bread in the barrel");
            SignBlockEntity sign = (SignBlockEntity) level.getBlockEntity(at(house, 16, 3, 1));
            h.assertTrue(sign != null && sign.getFrontText().getMessage(0, false).getString().equals("way out"), "the sign says nothing");
            h.assertTrue(level.getBlockEntity(at(house, 3, 2, 8)) != null, "the bed has no block entity");
            h.assertValueEqual(listed(level, house), LISTED, "beds and benches on the level's list");
        }), h, house).thenSucceed();
    }

    private static long listed(ServerLevel level, Instance instance) {
        return chunksAround(instance, 0).stream().flatMap(pos -> level.getPoiManager().getInChunk(t -> true, pos, PoiManager.Occupancy.ANY)).count();
    }

    /** Two of a kind: each on ground of its own, with entities of its own. */
    @GameTest(template = GROUND, timeoutTicks = 20000)
    public static void twoOfAKindAreApart(GameTestHelper h) {
        Instance one = open(h, HOUSE), other = open(h, HOUSE);
        ServerLevel level = level(h, one);
        h.assertFalse(one.plot().overlaps(other.plot()), "they share their ground");
        GameTestSequence sequence = h.startSequence().thenWaitUntil(eachTick(() -> {
            for (Instance house : List.of(one, other)) {
                h.assertTrue(house.phase() == Phase.OPEN, "does not stand yet");
                h.assertValueEqual(level.getEntitiesOfClass(ArmorStand.class, box(house)).size(), 1, "armour stands");
                h.assertValueEqual(level.getEntitiesOfClass(ItemFrame.class, box(house)).size(), 1, "item frames");
            }
        })).thenExecute(() -> {
            ArmorStand a = level.getEntitiesOfClass(ArmorStand.class, box(one)).getFirst(), b = level.getEntitiesOfClass(ArmorStand.class, box(other)).getFirst();
            h.assertFalse(a.getUUID().equals(b.getUUID()), "one entity for both");
            h.assertTrue(a.hasCustomName() && a.blockPosition().equals(at(one, 8, 2, 12)), "it stands at " + a.blockPosition());
            ItemFrame frame = level.getEntitiesOfClass(ItemFrame.class, box(other)).getFirst();
            h.assertTrue(frame.getItem().is(Items.CLOCK) && frame.getPos().equals(at(other, 32, 3, 1)) && frame.survives(), "the frame hangs at " + frame.getPos() + " with " + frame.getItem());
        });
        closed(closed(sequence, h, one), h, other).thenSucceed();
    }

    @GameTest(template = GROUND, timeoutTicks = 20000)
    public static void theCellarIsDark(GameTestHelper h) {
        Instance cellar = open(h, CELLAR);
        ServerLevel level = level(h, cellar);
        h.assertTrue(level.dimension() == Setting.INDOORS.dimension(), "it is in " + level.dimension());
        closed(stands(h, cellar).thenExecute(() -> {
            h.assertValueEqual(different(level, cellar), 0, "blocks that are not as drawn");
            h.assertValueEqual(level.getMaxLocalRawBrightness(at(cellar, 30, 2, 5)), 0, "the light far from the lantern");
        }), h, cellar).thenSucceed();
    }

    @GameTest(template = GROUND, batch = ALONE + "full", timeoutTicks = 20000)
    public static void fullSaysSo(GameTestHelper h) {
        List<Instance> all = new ArrayList<>();
        while (all.size() < InstanceConfig.mostOpen()) all.add(open(h, SHED));
        Instances.Opened more = instances(h).open(SHED, null);
        h.assertTrue(more.instance() == null && more.why().getString().contains(Integer.toString(InstanceConfig.mostOpen())), "one more was opened");
        h.assertTrue(instances(h).open(ApocInstance.id("gametest/nothing"), null).instance() == null, "opened what there is not");
        GameTestSequence sequence = h.startSequence();
        for (Instance one : all) closed(sequence, h, one);
        sequence.thenSucceed();
    }

    // ---- Going in and out.

    @GameTest(template = GROUND, timeoutTicks = 20000)
    public static void oneGoesInByTheGateAndIsSentOutAtTheEnd(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h.getLevel().getServer());
        Instance house = open(h, HOUSE);
        h.assertFalse(Visits.enter(player, house, "gate"), "went in before it stood");
        closed(stands(h, house).thenExecute(() -> {
            h.assertFalse(Visits.enter(player, house, "nowhere"), "went in where there is no marker");
            h.assertTrue(Visits.enter(player, house, "gate"), "did not get in");
            h.assertTrue(PERMITTED.contains(player), "without leave to: the ark's gate would have kept them out");
            h.assertTrue(player.blockPosition().equals(at(house, 4, 2, 4)) && player.getYRot() == 0, "stands at " + player.blockPosition() + ", facing " + player.getYRot());
            h.assertTrue(instances(h).inside(house).equals(List.of(player)), "is not counted as in it");
            h.assertTrue(Visits.enter(player, house, "yard"), "did not get to the yard");
            // Where the marker is the post stands: beside it.
            h.assertTrue(level(h, house).getBlockState(at(house, 32, 2, 6)).is(DeployPoints.BLOCK.get()), "no post stands in the yard");
            h.assertTrue(player.blockPosition().distManhattan(at(house, 32, 2, 6)) == 1 && player.getYRot() == 90, "stands at " + player.blockPosition() + ", facing " + player.getYRot());
        }).thenIdle(30).thenExecute(() -> h.assertTrue(player.level() == level(h, house), "was thrown out while it was open")), h, house).thenExecute(() -> {
            h.assertTrue(player.level() == h.getLevel(), "is still in " + player.level().dimension());
            nothingSaved(h, house);
            TestPlayers.leave(player);
        }).thenSucceed();
    }

    /** A minute (its data says) with nobody alive in it, and it is over; somebody in it, and the minute begins anew. */
    @GameTest(template = GROUND, timeoutTicks = 20000)
    public static void emptyItCloses(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h.getLevel().getServer());
        Instance house = open(h, HOUSE);
        stands(h, house).thenIdle(700).thenExecute(() -> {
            h.assertTrue(house.emptyTicks() >= 700 && house.phase() == Phase.OPEN, "empty for " + house.emptyTicks());
            Visits.enter(player, house, "gate");
        }).thenIdle(1300).thenExecute(() -> {
            h.assertTrue(house.phase() == Phase.OPEN && house.emptyTicks() == 0, "it closed with somebody in it");
            TestPlayers.leave(player);
        }).thenIdle(1100).thenExecute(() -> h.assertTrue(house.phase() == Phase.OPEN, "it closed too early"))
                .thenWaitUntil(eachTick(() -> h.assertTrue(instances(h).get(house.id()).isEmpty(), "it is still " + house.phase()))).thenSucceed();
    }

    /** Somebody's companion who was left behind does not go with the rest: she is sent out like a player. */
    @GameTest(template = GROUND, timeoutTicks = 20000)
    public static void aCompanionLeftBehindIsSentOut(GameTestHelper h) {
        Instance house = open(h, HOUSE);
        UUID[] her = new UUID[1];
        closed(stands(h, house).thenExecute(() -> {
            her[0] = EntityType.COW.spawn(level(h, house), at(house, 6, 2, 7), MobSpawnType.COMMAND).getUUID();
            if (!ModList.get().isLoaded("apoc_companion")) StandInCompanions.OWNERS.put(her[0], UUID.randomUUID());
        }), h, house).thenExecute(() -> {
            if (!ModList.get().isLoaded("apoc_companion")) h.assertTrue(h.getLevel().getEntity(her[0]) != null, "she went with the house");
            StandInCompanions.OWNERS.remove(her[0]);
            nothingSaved(h, house);
        }).thenSucceed();
    }

    /** One who was offline in one that is over since does not find himself in the next on the same ground. */
    @GameTest(template = GROUND, batch = ALONE + "offline", timeoutTicks = 20000)
    public static void offlineInOneThatIsOver(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h.getLevel().getServer());
        Instance first = open(h, HOUSE);
        Instance[] next = new Instance[1];
        closed(stands(h, first).thenExecute(() -> {
            Visits.enter(player, first, "gate");
            TestPlayers.leave(player);
        }), h, first).thenExecute(() -> next[0] = open(h, HOUSE)).thenWaitUntil(open(h, next)).thenExecute(() -> {
            h.assertValueEqual(next[0].plot(), first.plot(), "the ground of the next");
            ServerPlayer back = TestPlayers.rejoin(player);
            h.assertTrue(back.level() == h.getLevel(), "is in " + back.level().dimension() + " at " + back.blockPosition());
            TestPlayers.leave(back);
            instances(h).close(next[0]);
        }).thenWaitUntil(gone(h, next)).thenSucceed();
    }

    // ---- Taking one away.

    /** Whatever was changed, put in, dropped or let loose in it: nothing is left in the save, and the next on that ground is as new. */
    @GameTest(template = GROUND, batch = ALONE + "again", timeoutTicks = 20000)
    public static void theSameGroundFourTimes(GameTestHelper h) {
        Instance[] before = new Instance[1];
        GameTestSequence sequence = h.startSequence();
        for (int i = 0; i < 4; i++) {
            Instance[] now = new Instance[1];
            sequence.thenExecute(() -> now[0] = open(h, HOUSE)).thenWaitUntil(open(h, now)).thenExecute(() -> {
                Instance house = now[0];
                ServerLevel level = level(h, house);
                if (before[0] != null) h.assertValueEqual(house.plot(), before[0].plot(), "the ground");
                h.assertValueEqual(different(level, house), 0, "blocks that are not as drawn");
                h.assertValueEqual(listed(level, house), LISTED, "beds and benches on the level's list");
                h.assertTrue(level.getEntitiesOfClass(Entity.class, box(house)).size() <= 2, "somebody is left from before: " + level.getEntitiesOfClass(Entity.class, box(house)));
                level.setBlock(at(house, 10, 5, 10), Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
                ((ChestBlockEntity) level.getBlockEntity(at(house, 10, 5, 10))).setItem(3, new ItemStack(Items.DIAMOND, 9));
                level.setBlock(at(house, 11, 2, 10), Blocks.LECTERN.defaultBlockState(), Block.UPDATE_ALL);
                level.setBlock(at(house, 12, 2, 10), Blocks.TNT.defaultBlockState(), Block.UPDATE_ALL);
                level.removeBlock(at(house, 0, 3, 5), false);
                level.addFreshEntity(new ItemEntity(level, at(house, 6, 3, 6).getX(), at(house, 6, 3, 6).getY(), at(house, 6, 3, 6).getZ(), new ItemStack(Items.EMERALD)));
                for (int n = 0; n < 5; n++) EntityType.VILLAGER.spawn(level, at(house, 6 + n, 2, 7), MobSpawnType.COMMAND);
                before[0] = house;
            }).thenIdle(20).thenExecute(() -> instances(h).close(now[0])).thenWaitUntil(gone(h, now)).thenExecute(() -> {
                nothingSaved(h, now[0]);
                h.assertValueEqual(listed(level(h, now[0]), now[0]), 0L, "beds and benches on the level's list");
                h.assertTrue(level(h, now[0]).getEntitiesOfClass(Entity.class, box(now[0])).isEmpty(), "somebody is there still");
            });
        }
        sequence.thenSucceed();
    }

    /** Others keep lists of blocks of theirs, in the save too: as it closes they strike off what was in it. With apoc-raid there, its extraction points. */
    @GameTest(template = GROUND, batch = ALONE + "lists", timeoutTicks = 20000)
    public static void othersStrikeItOffTheirLists(GameTestHelper h) {
        Block marker = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("apoc_raid", "extraction_marker"));
        if (marker == Blocks.AIR) {
            h.succeed();
            return;
        }
        Instance house = open(h, HOUSE);
        closed(stands(h, house).thenExecute(() -> {
            level(h, house).setBlock(at(house, 10, 2, 10), marker.defaultBlockState(), Block.UPDATE_ALL);
            h.assertTrue(extractionPoints(h).contains("apoc_instance:open_air"), "it is not on the list");
        }), h, house).thenExecute(() -> h.assertFalse(extractionPoints(h).contains("apoc_instance:"), "it is on the list still: " + extractionPoints(h))).thenSucceed();
    }

    /** What apoc-raid saves of the extraction points it knows. */
    private static String extractionPoints(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        try {
            SavedData points = (SavedData) Class.forName("dev.apoc.raid.extraction.ExtractionPoints").getMethod("of", MinecraftServer.class).invoke(null, server);
            return points.save(new CompoundTag(), server.registryAccess()).toString();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Someone was there before, when there was nothing: the empty chunks that left in the save do not stay in the building. */
    @GameTest(template = GROUND, batch = ALONE + "seen_before", timeoutTicks = 20000)
    public static void anEmptyChunkFromBeforeIsNoHole(GameTestHelper h) {
        ServerLevel level = Setting.OPEN_AIR.level(h.getLevel().getServer());
        SavedChunks saved = new SavedChunks(level);
        ChunkPos in = new Plot(0, 0, 1, 1).corner(3, 2), empty = new ChunkPos(in.x + 1, in.z);
        level.getChunk(empty.x, empty.z).setUnsaved(true);
        Instance[] house = new Instance[1];
        h.startSequence().thenWaitUntil(eachTick(() -> h.assertTrue(ChunkPos.rangeClosed(in, new ChunkPos(in.x + 2, in.z + 1)).noneMatch(saved::held) && saved.saved(empty).join(), "the empty chunk is not saved")))
                .thenExecute(() -> house[0] = open(h, HOUSE)).thenWaitUntil(open(h, house)).thenExecute(() -> {
                    h.assertValueEqual(house[0].corner(), in, "where it stands");
                    h.assertValueEqual(different(level, house[0]), 0, "blocks that are not as drawn");
                    instances(h).close(house[0]);
                }).thenWaitUntil(gone(h, house)).thenSucceed();
    }

    /** Vanilla may hold a chunk's entities to be there after the chunk itself has gone ({@link SavedChunks#held}): its ground must not stay taken for that. */
    @GameTest(template = GROUND, timeoutTicks = 20000)
    public static void entitiesOfAChunkThatIsGoneGoToo(GameTestHelper h) {
        ServerLevel level = Setting.INDOORS.level(h.getLevel().getServer());
        SavedChunks saved = new SavedChunks(level);
        ChunkPos pos = new Plot(20, 20, 1, 1).corner(1, 1);
        h.assertFalse(saved.held(pos), "somebody is there");
        ((ServerLevelAccess) level).apoc_instance$entities().updateChunkStatus(pos, Visibility.TRACKED);
        h.startSequence().thenWaitUntil(eachTick(() -> h.assertTrue(level.areEntitiesLoaded(pos.toLong()), "its entities are not read in")))
                .thenExecute(() -> h.assertTrue(saved.held(pos), "its entities do not count"))
                .thenWaitUntil(eachTick(() -> h.assertFalse(saved.held(pos), "its entities stay"))).thenSucceed();
    }

    // ---- With the server stopped in between.

    @GameTest(template = GROUND, batch = ALONE + "restart", timeoutTicks = 20000)
    public static void itIsThereAfterARestart(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerPlayer player = TestPlayers.join(server);
        Instance house = open(h, HOUSE);
        int id = house.id();
        // While it is being put up: it is begun again.
        Instances.restart(server);
        h.startSequence().thenWaitUntil(eachTick(() -> h.assertTrue(instances(h).get(id).orElseThrow().phase() == Phase.OPEN, "does not stand yet"))).thenExecute(() -> {
            Instance now = instances(h).get(id).orElseThrow();
            h.assertTrue(now != house && now.plot().equals(house.plot()), "it is somewhere else");
            level(h, now).setBlock(at(now, 10, 2, 10), Blocks.GOLD_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            Visits.enter(player, now, "gate");
            // While it is open: whoever is in it is in it still, and what they did is done.
            Instances.restart(server);
        }).thenIdle(100).thenExecute(() -> {
            Instance now = instances(h).get(id).orElseThrow();
            h.assertTrue(now.phase() == Phase.OPEN && instances(h).inside(now).equals(List.of(player)), "nobody is in it, or it is " + now.phase());
            h.assertTrue(level(h, now).getBlockState(at(now, 10, 2, 10)).is(Blocks.GOLD_BLOCK), "what was done in it is undone");
            h.assertValueEqual(different(level(h, now), now), 1, "blocks that are not as drawn");
            // As it closes, and as it is struck out: it goes on.
            instances(h).close(now);
            Instances.restart(server);
        }).thenWaitUntil(eachTick(() -> h.assertTrue(instances(h).get(id).orElseThrow().phase() == Phase.STRIKING, "it does not close"))).thenExecute(() -> Instances.restart(server))
                .thenWaitUntil(eachTick(() -> h.assertTrue(instances(h).get(id).isEmpty(), "not gone yet"))).thenExecute(() -> {
                    h.assertTrue(player.level() == h.getLevel(), "the player is in it still");
                    nothingSaved(h, house);
                    TestPlayers.leave(player);
                }).thenSucceed();
    }

    // ---- Looking one over.

    private static Set<String> wrong(List<Check.Line> lines) {
        return lines.stream().filter(Check.Line::wrong).map(line -> line.what() + (line.args().length > 0 ? " " + (line.args()[0] instanceof net.minecraft.network.chat.Component side
                ? side.getString().replaceAll(".*\\.", "") : line.args()[0]) : "")).collect(Collectors.toCollection(TreeSet::new));
    }

    @GameTest(template = GROUND)
    public static void theHouseIsSound(GameTestHelper h) {
        ServerLevel level = Setting.OPEN_AIR.level(h.getLevel().getServer());
        List<Check.Line> lines = Check.of(level, InstanceKinds.of(HOUSE).orElseThrow());
        h.assertValueEqual(wrong(lines), Set.of(), "what is wrong with it");
        h.assertTrue(lines.stream().anyMatch(l -> l.what().equals("marker_unused") && l.args()[0].equals("spare")), "nothing is said of the marker no one uses");
        // The same without a sky: the top is open, and over it is nothing.
        h.assertValueEqual(wrong(Check.of(Setting.INDOORS.level(h.getLevel().getServer()), InstanceKinds.of(CELLAR).orElseThrow())), Set.of("digs_out top"), "what is wrong with the cellar");
        h.succeed();
    }

    @GameTest(template = GROUND)
    public static void theShedIsNot(GameTestHelper h) {
        List<Check.Line> lines = Check.of(Setting.INDOORS.level(h.getLevel().getServer()), InstanceKinds.of(SHED).orElseThrow());
        h.assertValueEqual(wrong(lines), new TreeSet<>(Set.of("marker_missing nowhere", "marker_twice both", "no_footing in_the_air", "out_of_reach walled_in",
                "walks_out 4, 1, 8", "digs_out east side", "digs_out south side", "digs_out top")), "what is wrong with it");
        h.succeed();
    }

    /** apoc-facility's container port, if it is there: an ordinary building, so its outside does not hold, but one gets about in it. */
    @GameTest(template = GROUND)
    public static void thePortIsOpenToAllSides(GameTestHelper h) {
        InstanceKinds.of(ApocInstance.id("gametest/port")).ifPresent(port -> {
            List<Check.Line> lines = Check.of(Setting.OPEN_AIR.level(h.getLevel().getServer()), port);
            lines.forEach(line -> LOG.info("The port: {} {}", line.what(), Arrays.toString(line.args())));
            Set<String> wrong = wrong(lines).stream().map(line -> line.split(" ")[0]).collect(Collectors.toCollection(TreeSet::new));
            h.assertValueEqual(wrong, new TreeSet<>(Set.of("digs_out", "walks_out")), "what is wrong with it");
        });
        h.succeed();
    }

    // ---- Those of the mods that are there.

    /** Every kind there is, whoever's: nothing is wrong with it (but with those of the tests), it stands, one can go in by its gate, and it leaves nothing behind. */
    @GameTest(template = GROUND, batch = ALONE + "every_kind", timeoutTicks = 20000)
    public static void everyKindStandsAndGoes(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h.getLevel().getServer());
        GameTestSequence sequence = h.startSequence();
        for (ResourceLocation id : InstanceKinds.ids()) {
            InstanceKind kind = InstanceKinds.of(id).orElseThrow();
            Instance[] now = new Instance[1];
            if (!id.getPath().startsWith("gametest/")) sequence.thenExecute(() -> h.assertValueEqual(wrong(Check.of(kind.setting().level(h.getLevel().getServer()), kind)), Set.of(), "what is wrong with " + id));
            sequence.thenExecute(() -> now[0] = open(h, id)).thenWaitUntil(open(h, now)).thenExecute(() -> {
                h.assertTrue(Visits.enter(player, now[0], kind.gate()), "cannot go into " + id);
                h.assertValueEqual(different(level(h, now[0]), now[0]), 0, id + ": blocks that are not as drawn");
            }).thenIdle(40).thenExecute(() -> instances(h).close(now[0])).thenWaitUntil(gone(h, now))
                    .thenExecute(() -> nothingSaved(h, now[0]));
        }
        sequence.thenExecute(() -> TestPlayers.leave(player)).thenSucceed();
    }
}
