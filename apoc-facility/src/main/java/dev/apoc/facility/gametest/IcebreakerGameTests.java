package dev.apoc.facility.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityItems;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.radiation.RadiationSourceBlockEntity;
import dev.apoc.facility.sea.SeaBlocks;
import dev.apoc.facility.sea.ThinIceBlock;
import dev.apoc.facility.security.SecurityLockBlockEntity;
import dev.apoc.facility.site.Site;
import dev.apoc.facility.site.SiteKeys;
import dev.apoc.facility.site.Sites;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import dev.apoc.facility.worldgen.SeaStructure;
import dev.apoc.lib.service.RadiationQuery;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.Logger;

/**
 * The icebreaker (tools/structures/build_icebreaker.py, whose numbers these are: X from her stem aft, Y over the sea ice's layer, Z to port), where the ordinary world's own
 * frozen sea has a place for her, made by the game with all that grows there after her. What a script can see of her it checks itself: that all of her can be got at, that
 * she is tight as drawn, where no dose reaches.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class IcebreakerGameTests {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String EMPTY = "gametest/empty";
    private static final int ICE = TestSea.LEVEL - 1;
    /** The north-west corner of the piece she starts with, in her own numbers. */
    private static final BlockPos ROOT = new BlockPos(76, -11, -17);
    private static @Nullable Ship made;

    private IcebreakerGameTests() {}

    /** One in the world, and how her numbers are turned into the world's. */
    record Ship(ServerLevel level, ChunkPos start, BoundingBox box, BlockPos corner, Rotation turned, List<ChunkPos> chunks) {
        BlockPos at(int x, int y, int z) {
            return StructureTemplate.transform(new BlockPos(x, y, z).subtract(ROOT), Mirror.NONE, turned, BlockPos.ZERO).offset(corner);
        }

        /** The same of a point. */
        Vec3 exactly(double[] at) {
            return StructureTemplate.transform(new Vec3(at[0] - ROOT.getX(), at[1] - ROOT.getY(), at[2] - ROOT.getZ()), Mirror.NONE, turned, BlockPos.ZERO).add(Vec3.atLowerCornerOf(corner));
        }

        BlockState state(int x, int y, int z) {
            return level.getBlockState(at(x, y, z));
        }

        /** The dose for who stands there, in the middle of the block. */
        double dose(int x, int y, int z) {
            return RadiationQuery.get().at(level, Vec3.atBottomCenterOf(at(x, y, z)));
        }

        double most(int x, int y, int z) {
            return RadiationQuery.get().most(level, Vec3.atBottomCenterOf(at(x, y, z)));
        }

        void load(boolean on) {
            chunks.forEach(c -> level.setChunkForced(c.x, c.z, on));
            if (on) chunks.forEach(c -> level.getChunk(c.x, c.z));
        }

        boolean ticks() {
            return chunks.stream().allMatch(c -> level.isPositionEntityTicking(c.getMiddleBlockPosition(ICE)));
        }
    }

    private static SeaStructure structure(GameTestHelper h) {
        return (SeaStructure) h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(ResourceKey.create(Registries.STRUCTURE, ApocFacility.id("icebreaker")));
    }

    /** She lies where icebergs were: the first place near the middle of the level that has some in her square, though no more than she takes. Made once for all of these tests. */
    static Ship ship(GameTestHelper h) {
        if (made != null && made.level.getServer() == h.getLevel().getServer()) return made;
        SeaStructure structure = structure(h);
        Registry<Structure> all = h.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        Holder<Structure> holder = all.wrapAsHolder(structure);
        RandomSpreadStructurePlacement grid = new RandomSpreadStructurePlacement(20, 14, RandomSpreadType.LINEAR, 5);
        ServerLevel level = TestSea.level(h.getLevel().getServer(), "icebreakers", Holder.direct(new StructureSet(holder, grid)));
        Biome frozen = level.registryAccess().registryOrThrow(Registries.BIOME).get(Biomes.FROZEN_OCEAN);
        for (int ring = 0; ring < 90; ring++) {
            for (int x = -ring; x <= ring; x++) {
                for (int z = -ring; z <= ring; z += Math.abs(x) == ring ? 1 : Math.max(1, 2 * ring)) {
                    ChunkPos at = grid.getPotentialStructureChunk(level.getSeed(), x * grid.spacing(), z * grid.spacing());
                    StructureStart start = start(level, structure, at);
                    if (!start.isValid()) continue;
                    BoundingBox box = TestSea.box(start);
                    int bergs = 0;
                    for (BlockPos p : BlockPos.betweenClosed(box.minX() + 24, 0, box.minZ() + 24, box.maxX() - 24, 0, box.maxZ() - 24)) if (SeaStructure.iceberg(level.getChunkSource().randomState(), frozen, p.getX(), p.getZ()) > 3) bergs++;
                    if (bergs < 150) continue;
                    PoolElementStructurePiece root = (PoolElementStructurePiece) start.getPieces().getFirst();
                    List<ChunkPos> chunks = ChunkPos.rangeClosed(at, 9).filter(c -> box.inflatedBy(14).intersects(c.getMinBlockX(), c.getMinBlockZ(), c.getMaxBlockX(), c.getMaxBlockZ())).toList();
                    TestSea.make(level, chunks);
                    made = new Ship(level, at, box, root.getPosition(), root.getRotation(), chunks);
                    LOG.info("An icebreaker at {}, turned {}, with {} columns of icebergs in the middle of her square", box.getCenter().toShortString(), root.getRotation(), bergs);
                    return made;
                }
            }
        }
        throw new AssertionError("no icebreaker anywhere near");
    }

    private static StructureStart start(ServerLevel level, Structure structure, ChunkPos at) {
        var land = level.getChunkSource().getGenerator();
        return structure.generate(level.registryAccess(), land, land.getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(), level.getSeed(), at, 0, LevelHeightAccessor.create(-64, 384),
                structure.biomes()::contains);
    }

    static List<TestSea.Cell> drawn(GameTestHelper h, Ship ship) {
        StructureStart start = ship.level.getChunk(ship.start.x, ship.start.z).getStartForStructure(structure(h));
        h.assertTrue(start != null && start.isValid() && TestSea.box(start).equals(ship.box), "the game did not put her at " + ship.start);
        return TestSea.drawn(ship.level, start);
    }

    /** She is of the large set, afloat in the frozen seas alone, and wants twelve blocks of water under all of her square. */
    @GameTest(template = EMPTY, batch = "icebreaker_site", timeoutTicks = 200)
    public static void onlyInTheFrozenSeas(GameTestHelper h) {
        StructureTestHelper.assertWorldgenRegistered(h, ApocFacility.id("icebreaker"), ApocFacility.id("sea"));
        SeaStructure structure = structure(h);
        RegistryAccess registries = h.getLevel().registryAccess();
        Map<String, Integer> stand = new HashMap<>();
        for (int k = 0; k < 24; k++) {
            ChunkPos at = new ChunkPos(20 * k, 7 * k);
            for (int depth : new int[] {11, 12, 40, 41}) {
                for (ResourceKey<Biome> biome : List.of(Biomes.FROZEN_OCEAN, Biomes.DEEP_FROZEN_OCEAN, Biomes.COLD_OCEAN)) {
                    StructureStart start = new TestSea.Shaped(registries, biome, (x, z) -> depth).start(structure, at);
                    if (!start.isValid()) continue;
                    stand.merge(biome.location().getPath() + " " + depth, 1, Integer::sum);
                    h.assertTrue(LevelGroundStructure.groundFloor(start.getPieces()) == ICE && start.getPieces().size() == 9, "she floats at " + LevelGroundStructure.groundFloor(start.getPieces()) + ", in " + start.getPieces().size() + " pieces");
                    BoundingBox box = TestSea.box(start);
                    h.assertTrue(Math.max(box.getXSpan(), box.getZSpan()) == 176 && Math.min(box.getXSpan(), box.getZSpan()) == 69, "she takes up " + box);
                }
            }
        }
        h.assertTrue(stand.keySet().equals(Set.of("frozen_ocean 12", "frozen_ocean 40", "deep_frozen_ocean 12", "deep_frozen_ocean 40")), "she stands in " + stand);
        h.succeed();
    }

    /**
     * As drawn, to the last block, where she was made among icebergs: none of them is left over or under what she writes. She is dry where she is to be, after everything in
     * her stirred, after her chunks were let go of and read again, and with a plate gone beside the pump room's well and the grating out from under the bell.
     */
    @GameTest(template = EMPTY, batch = "icebreaker_dry", timeoutTicks = 8000)
    public static void sheLiesDryInTheIce(GameTestHelper h) {
        Ship ship = ship(h);
        ship.load(true);
        ServerLevel level = ship.level;
        List<TestSea.Cell> drawn = drawn(h, ship);
        List<String> wrong = new ArrayList<>();
        for (TestSea.Cell c : drawn) {
            BlockState there = level.getBlockState(c.at());
            // Nothing keeps the water over hot stone open but apoc-land; and other mods' blocks are not here.
            if (there != c.state() && !(c.state().is(Blocks.WATER) && there.is(Blocks.ICE) && c.at().getY() == ICE)) wrong.add(c.state() + " is " + there + " at " + c.at().toShortString());
        }
        h.assertTrue(wrong.isEmpty(), wrong.size() + " of " + drawn.size() + " cells are not as drawn: " + wrong.stream().limit(6).toList());
        Set<BlockPos> hers = new HashSet<>();
        drawn.forEach(c -> hers.add(c.at()));
        int columns = 0;
        for (TestSea.Cell c : drawn) {
            if (c.at().getY() != ICE) continue;
            columns++;
            for (BlockPos p : BlockPos.betweenClosed(c.at().below(24), c.at().above(70))) {
                if (!hers.contains(p)) h.assertTrue(!level.getBlockState(p).is(BlockTags.ICE) && !level.getBlockState(p).is(Blocks.SNOW_BLOCK), "an iceberg stands in her at " + p.toShortString() + ": " + level.getBlockState(p));
            }
        }
        LOG.info("The icebreaker: {} cells as drawn, no ice of the sea's in {} columns", drawn.size(), columns);
        List<TestSea.Cell> dry = drawn.stream().filter(c -> c.state().getFluidState().isEmpty()).toList();
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet"))
                .thenExecute(() -> stir(level, ship.box))
                .thenIdle(200)
                .thenExecute(() -> isDry(h, level, dry, "after everything stirred"))
                .thenExecute(() -> h.assertTrue(level.getFluidState(ship.at(98, 0, 0)).isSource() || level.getBlockState(ship.at(98, 0, 0)).is(Blocks.ICE), "the hall's water has gone"))
                .thenExecute(() -> ship.load(false))
                .thenWaitUntil(() -> h.assertTrue(ship.chunks.stream().allMatch(c -> level.getChunkSource().getChunkNow(c.x, c.z) == null), "her chunks are still there"))
                .thenExecute(() -> ship.load(true))
                .thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet"))
                .thenExecute(() -> {
                    level.destroyBlock(ship.at(114, -7, -4), false);
                    level.destroyBlock(ship.at(113, -9, -20), false);
                    level.destroyBlock(ship.at(117, -5, -2), false);
                })
                .thenIdle(200)
                .thenExecute(() -> {
                    Set<BlockPos> dug = Set.of(ship.at(114, -7, -4), ship.at(113, -9, -20), ship.at(117, -5, -2));
                    isDry(h, level, dry.stream().filter(c -> !dug.contains(c.at())).toList(), "with plates gone beside the wells");
                    ship.load(false);
                })
                .thenSucceed();
    }

    private static void isDry(GameTestHelper h, ServerLevel level, List<TestSea.Cell> dry, String when) {
        List<String> wet = dry.stream().filter(c -> !level.getFluidState(c.at()).isEmpty()).map(c -> c.state() + " at " + c.at().toShortString()).toList();
        h.assertTrue(wet.isEmpty(), when + " " + wet.size() + " of " + dry.size() + " cells have water: " + wet.stream().limit(6).toList());
    }

    private static void stir(ServerLevel level, BoundingBox box) {
        for (BlockPos p : BlockPos.betweenClosed(box.minX() - 1, box.minY() - 1, box.minZ() - 1, box.maxX() + 1, ICE + 12, box.maxZ() + 1)) {
            BlockState there = level.getBlockState(p);
            level.updateNeighborsAt(p, there.getBlock());
            if (!there.getFluidState().isEmpty()) level.scheduleTick(p, Fluids.WATER, 1);
        }
    }

    /**
     * Where the plan says one is safe the dose is none, wherever in the block one stands, and in the hall it is not; it flares every four minutes to three times as much. And
     * the line is drawn by snow: an hour of it leaves none on her deck where the dose reaches, and all of the rest white.
     */
    @GameTest(template = EMPTY, batch = "icebreaker_dose", timeoutTicks = 2000)
    public static void whereNoSnowLiesTheDoseReaches(GameTestHelper h) {
        Ship ship = ship(h);
        ship.load(true);
        ServerLevel level = ship.level;
        h.startSequence().thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet")).thenExecute(() -> {
            for (int x = 72; x <= 111; x++) for (int z = -13; z <= -11; z++) clean(h, ship, x, 4, z, "in the starboard passage");
            for (int x = 77; x <= 111; x++) for (int z = -13; z <= -6; z++) clean(h, ship, x, 9, z, "along the starboard rail");
            for (int x = 111; x <= 117; x++) for (int z = -10; z <= -3; z++) clean(h, ship, x, -6, z, "in the pump room");
            for (int[] at : new int[][] {{105, 4, -7}, {105, 4, -8}, {145, 13, 0}, {57, 9, -10}, {107, 16, 5}}) clean(h, ship, at[0], at[1], at[2], "at " + at[0] + ", " + at[1] + ", " + at[2]);
            for (int[] at : new int[][] {{86, 4, 0}, {94, 4, 0}, {106, 4, 7}, {91, 9, 5}, {94, 4, 12}, {100, -9, -1}}) {
                double most = ship.most(at[0], at[1], at[2]), now = ship.dose(at[0], at[1], at[2]);
                h.assertTrue(most > 5 && now >= most / 3 - 1e-6 && now <= most + 1e-6, "at " + at[0] + ", " + at[1] + ", " + at[2] + " the dose is " + now + ", at most " + most);
            }
            CompoundTag source = ((RadiationSourceBlockEntity) level.getBlockEntity(ship.at(94, -5, 5))).saveCustomOnly(level.registryAccess()), flare = source.getCompound("flare");
            h.assertTrue(flare.getInt("quiet") == 3300 && flare.getInt("rise") == 300 && flare.getInt("bright") == 900 && flare.getInt("fall") == 300 && flare.getDouble("strength") == 3 * source.getDouble("strength")
                    && !source.getCompound("glow").isEmpty(), "she flares as " + source);
            level.setRainLevel(1);
            try {
                int bare = 0, white = 0;
                for (int x = 38; x <= 150; x++) {
                    for (int z = -13; z <= 13; z++) {
                        BlockPos column = ship.at(x, 0, z);
                        for (int k = 0; k < 3; k++) level.tickPrecipitation(column);
                        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ());
                        BlockPos over = column.atY(top);
                        boolean snow = level.getBlockState(over).is(Blocks.SNOW) || level.getBlockState(over.below()).is(LandBlocks.SNOW_DRIFT.get()) || level.getBlockState(over).is(LandBlocks.SNOW_DRIFT.get());
                        if (ship.most(x, top - ICE, z) > 0) {
                            h.assertFalse(snow, "snow lies at " + x + ", " + (top - ICE) + ", " + z + ", where the dose reaches, on " + level.getBlockState(over.below()));
                            bare++;
                        } else if (snow) white++;
                    }
                }
                LOG.info("After the snow {} columns of her are bare where the dose reaches, {} white", bare, white);
                h.assertTrue(bare > 250 && white > 1800, bare + " columns are bare, " + white + " white");
            } finally {
                level.setRainLevel(0);
                ship.load(false);
            }
        }).thenSucceed();
    }

    private static void clean(GameTestHelper h, Ship ship, int x, int y, int z, String where) {
        for (double a : new double[] {-0.45, 0.45}) {
            for (double b : new double[] {-0.45, 0.45}) {
                double dose = RadiationQuery.get().most(ship.level, Vec3.atBottomCenterOf(ship.at(x, y, z)).add(a, 0, b));
                h.assertTrue(dose == 0, where + " the dose may be " + dose);
            }
        }
    }

    /** Where the six stand, round what light comes out of her: under her, wherever the bed is. Each has room there. */
    static final int[][] SIX = {{99, -4}, {97, 3}, {103, 5}, {106, 2}, {106, -2}, {102, -5}};

    /** The first block of water over the bed there. */
    static BlockPos bed(Ship ship, int x, int z) {
        BlockPos at = ship.at(x, -11, z);
        while (ship.level.getFluidState(at.below()).is(Fluids.WATER)) at = at.below();
        return at;
    }

    @GameTest(template = EMPTY, batch = "icebreaker_six", timeoutTicks = 2000)
    public static void thereIsRoomForTheSix(GameTestHelper h) {
        Ship ship = ship(h);
        ship.load(true);
        try {
            for (int[] one : SIX) {
                BlockPos at = bed(ship, one[0], one[1]);
                h.assertTrue(ship.level.getFluidState(at).is(Fluids.WATER) && ship.level.getFluidState(at.above()).is(Fluids.WATER) && ship.level.getBlockState(at.below()).isFaceSturdy(ship.level, at.below(), Direction.UP),
                        "at " + one[0] + ", " + one[1] + " nobody can stand: " + ship.level.getBlockState(at) + " on " + ship.level.getBlockState(at.below()));
            }
        } finally {
            ship.load(false);
        }
        h.succeed();
    }

    /** Who is two blocks tall and climbs no ladder comes up over the drift to her side door; and from the house over the stack of ice to the after house. */
    @GameTest(template = EMPTY, batch = "icebreaker_walk", timeoutTicks = 2000)
    public static void upTheDriftAndAft(GameTestHelper h) {
        Ship ship = ship(h);
        ship.load(true);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet")).thenExecute(() -> {
            try {
                walks(h, ship, new BlockPos(100, 1, -34), new BlockPos(57, 9, -15), "from the ice to her side door");
                walks(h, ship, new BlockPos(79, 9, -10), new BlockPos(111, 9, -6), "over her deck to the after house");
                walks(h, ship, new BlockPos(25, 1, 22), new BlockPos(26, 9, 9), "over the heap by the port bow to the foredeck");
            } finally {
                ship.load(false);
            }
        }).thenSucceed();
    }

    static void walks(GameTestHelper h, Ship ship, BlockPos from, BlockPos to, String way) {
        Zombie zombie = EntityType.ZOMBIE.create(ship.level);
        zombie.moveTo(Vec3.atBottomCenterOf(ship.at(from.getX(), from.getY(), from.getZ())).add(0, 0.3, 0));
        zombie.setOnGround(true);
        zombie.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(160);
        ((GroundPathNavigation) zombie.getNavigation()).setCanOpenDoors(false);
        zombie.getNavigation().setMaxVisitedNodesMultiplier(20);
        BlockPos end = ship.at(to.getX(), to.getY(), to.getZ());
        Path path = zombie.getNavigation().createPath(end, 1);
        h.assertTrue(path != null && path.canReach(), "no way " + way + ": " + (path == null ? "none" : "it ends " + path.getDistToTarget() + " short, at " + path.getEndNode()));
        zombie.discard();
    }

    /** The clean passage is bolted from aft: neither her keys nor any card opens it, and the button there does. Her own key opens the captain's cabin and the store, and she has no other. */
    @GameTest(template = EMPTY, batch = "icebreaker_locks", timeoutTicks = 2000)
    public static void boltAndKeys(GameTestHelper h) {
        Ship ship = ship(h);
        ship.load(true);
        ServerLevel level = ship.level;
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        BlockPos bolt = ship.at(110, 4, -12), store = ship.at(127, 4, -3), cabin = ship.at(45, 25, -2);
        try {
            Site site = Sites.at(level, bolt).orElseThrow(() -> new AssertionError("she is no place"));
            h.assertTrue(SiteKeys.rooms(level, site).equals(Set.of(ApocFacility.id("ship_stores"))), "she has keys to " + SiteKeys.rooms(level, site));
            ItemStack key = SiteKeys.key(site, ApocFacility.id("ship_stores"));
            for (ItemStack with : List.of(key, new ItemStack(FacilityItems.INDUSTRIAL_MASTER_CARD.get()), new ItemStack(FacilityItems.INDUSTRIAL_CUSTOMS_CARD.get()), ItemStack.EMPTY)) {
                use(level, player, bolt, with.copy());
                h.assertFalse(open(level, bolt), "the bolt opens to " + with);
            }
            use(level, player, ship.at(111, 5, -13), ItemStack.EMPTY);
            h.assertTrue(open(level, bolt), "the bolt does not open from aft");
            for (BlockPos door : List.of(store, cabin)) {
                h.assertTrue(level.getBlockEntity(door) instanceof SecurityLockBlockEntity, "no lock at " + door);
                use(level, player, door, ItemStack.EMPTY);
                h.assertFalse(open(level, door), "the door at " + door + " is not locked");
                use(level, player, door, key.copy());
                h.assertTrue(open(level, door), "her key does not open the door at " + door);
            }
            // The badges' rooms: the central control room and the fuel store.
            for (var lock : Map.of(ship.at(53, 5, -1), FacilityItems.INDUSTRIAL_CUSTOMS_CARD, ship.at(105, 5, -2), FacilityItems.INDUSTRIAL_MASTER_CARD).entrySet()) {
                use(level, player, lock.getKey(), key.copy());
                BlockPos door = lock.getKey().equals(ship.at(53, 5, -1)) ? ship.at(52, 4, -2) : ship.at(104, 4, -3);
                h.assertFalse(open(level, door), "her key opens the badge's door at " + door);
                use(level, player, lock.getKey(), new ItemStack(lock.getValue().get()));
                h.assertTrue(open(level, door), "the badge does not open the door at " + door);
            }
        } finally {
            ship.load(false);
        }
        h.succeed();
    }

    private static boolean open(ServerLevel level, BlockPos door) {
        return level.getBlockState(door).getValue(DoorBlock.OPEN);
    }

    private static void use(ServerLevel level, Player player, BlockPos at, ItemStack with) {
        player.setItemInHand(InteractionHand.MAIN_HAND, with);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.NORTH, at, false);
        BlockState state = level.getBlockState(at);
        if (!state.useItemOn(with, level, player, InteractionHand.MAIN_HAND, hit).consumesAction()) state.useWithoutItem(level, player, hit);
    }

    /**
     * The way he went: from the hole to the bell, from there up into the pump room, from there through the sea cock into the hall. Swum by a player, as fast as he can and
     * without hurrying: on one breath each, and that is fifteen seconds.
     */
    @GameTest(template = EMPTY, batch = "icebreaker_swim", timeoutTicks = 2000)
    public static void onOneBreathEach(GameTestHelper h) {
        Ship ship = ship(h);
        ship.load(true);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet")).thenExecute(() -> {
            try {
                for (int x = 113; x <= 114; x++) for (int z = -21; z <= -20; z++) ship.level.setBlock(ship.at(x, 0, z), Blocks.WATER.defaultBlockState(), Block.UPDATE_CLIENTS);
                double[][][] legs = {
                        {{114.4, -0.5, -20}, {114.4, -2.5, -20}, {114.4, -2.5, -16.4}, {114.4, -9.8, -16.4}, {113.5, -9.8, -18.4}, {113.5, -8.2, -18.4}},
                        {{113.5, -8.2, -18.4}, {113.5, -9.6, -17.5}, {113, -9.8, -4}, {113, -6.5, -4}},
                        {{113, -7, -4}, {112, -9.8, -4}, {105, -9.8, -2.6}, {102.5, -9.8, -1.6}, {102.4, -8.5, -0.5}, {101.6, -5, -0.6}, {98.5, 0.2, -0.5}}};
                String[] names = {"hole to bell", "bell to pump room", "pump room to hall"};
                for (int i = 0; i < legs.length; i++) {
                    double fast = swims(h, ship, legs[i], true, names[i]), slow = swims(h, ship, legs[i], false, names[i]);
                    LOG.info("Under the icebreaker, {}: {} s, or {} s without hurrying", names[i], fast, slow);
                    h.assertTrue(fast < 9 && slow < 15, names[i] + " takes " + fast + " s, or " + slow);
                }
            } finally {
                BlockState thin = SeaBlocks.THIN_ICE.get().defaultBlockState().setValue(ThinIceBlock.CRACKS, 2);
                for (int x = 113; x <= 114; x++) for (int z = -21; z <= -20; z++) ship.level.setBlock(ship.at(x, 0, z), thin, Block.UPDATE_CLIENTS);
                ship.load(false);
            }
        }).thenSucceed();
    }

    private static double swims(GameTestHelper h, Ship ship, double[][] way, boolean hurries, String name) {
        Player player = new Player(ship.level, BlockPos.ZERO, 0, new GameProfile(UUID.randomUUID(), "swimmer")) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return false;
            }
        };
        player.setPos(ship.exactly(way[0]));
        int next = 1, ticks = 0;
        for (; next < way.length && ticks < 600; ticks++) {
            Vec3 to = ship.exactly(way[next]).subtract(player.position());
            if (to.length() < 0.7) {
                next++;
                continue;
            }
            player.setYRot((float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90);
            player.setXRot((float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
            player.setSprinting(hurries);
            player.zza = hurries || to.horizontalDistance() > 0.3 ? 1 : 0;
            // Who does not hurry goes up and down by jumping and crouching, and so does one whose head is out of the water.
            player.setJumping(!hurries && to.y > 0.3);
            if (!player.isSwimming() && to.y < -0.3) player.setDeltaMovement(player.getDeltaMovement().add(0, -0.04, 0));
            player.tick();
        }
        h.assertTrue(next == way.length, name + (hurries ? ", in a hurry" : "") + ": he is stuck before point " + next + ", at " + player.position() + ", which is to be " + ship.exactly(way[Math.min(next, way.length - 1)]));
        return ticks / 20.0;
    }

    /** What burns in her is where it should be, and one can count on it: no block of it changes. */
    @GameTest(template = EMPTY, batch = "icebreaker_core", timeoutTicks = 2000)
    public static void theCoreLightsTheWay(GameTestHelper h) {
        Ship ship = ship(h);
        ship.load(true);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(ship.ticks(), "her chunks do not tick yet")).thenIdle(40).thenExecute(() -> {
            try {
                int fuel = 0;
                for (int x = 90; x <= 102; x++) for (int y = -11; y <= 1; y++) for (int z = -1; z <= 9; z++) if (ship.state(x, y, z).is(SeaBlocks.FUEL_LATTICE.get())) fuel++;
                h.assertTrue(fuel == 89, "of the fuel there are " + fuel + " blocks");
                Map<String, Integer> light = new HashMap<>();
                light.put("the pit", block(ship, 95, 1, 4));
                light.put("the gangway", block(ship, 94, 4, 0));
                light.put("the sea cock", block(ship, 102, -9, 0));
                light.put("the bed", block(ship, 102, -13, 1));
                LOG.info("The core's light: {}", light);
                h.assertTrue(light.get("the pit") >= 9 && light.get("the gangway") >= 4 && light.get("the sea cock") >= 10, "the core's light is " + light);
            } finally {
                ship.load(false);
            }
        }).thenSucceed();
    }

    private static int block(Ship ship, int x, int y, int z) {
        return ship.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, ship.at(x, y, z));
    }
}
