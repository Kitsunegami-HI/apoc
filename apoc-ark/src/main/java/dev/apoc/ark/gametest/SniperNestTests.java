package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.camp.SniperNestSites;
import dev.apoc.ark.camp.SniperNests;
import dev.apoc.ark.camp.StallSites;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.protect.FreeBuildZone;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.service.SafehouseQuery;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.structures.DesertPyramidPiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The moving high-ground sniper nest in the landing area ({@link SniperNests}, {@link SniperNestSites}), including the
 * shipped {@code apoc_ark:camp/sniper_nest} template, siting rules, downhill orientation, and epoch + voyage relocation.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class SniperNestTests {
    private static final String ROOM = "gametest/room";
    static final String NEST_BATCH = "apoc_ark.sniper_nest";
    private static final ResourceLocation SHIPPED = ApocArk.id("camp/sniper_nest");
    private static final int GRASS = -61;
    private static final int TIMEOUT = 12000;
    private static final int RADIUS = 200, DISTANCE = 128;
    /** How far from the nest's middle the occupants and summoned ones out of its reach are put: past what is loaded round it. */
    private static final int AWAY = SniperNests.OCCUPANT_REACH + 64;
    private static final AtomicLong TEST_EPOCH = new AtomicLong(0);

    private SniperNestTests() {}

    private static ServerLevel surface(GameTestHelper h) {
        return h.getLevel().getServer().getLevel(Level.OVERWORLD);
    }

    private record Ground(LandingArea area, StallSites.Site site) {}

    private static Ground ground(GameTestHelper h, Rotation rotation) {
        ServerLevel level = surface(h);
        StructureTemplate template = level.getStructureManager().getOrCreate(SHIPPED);
        RandomSource random = h.getLevel().getRandom();
        for (int tries = 0; ; tries++) {
            int x = 1_500_000 + random.nextInt(2_000_000), z = 1_500_000 + random.nextInt(2_000_000);
            LandingArea area = new LandingArea(Level.OVERWORLD, x, z, RADIUS);
            StallSites.Site site = StallSites.site(template, x + 150, GRASS + 1, z, rotation);
            site.chunks().forEach(c -> level.getChunk(c.x, c.z));
            // Preload lookout samples too so high-ground checks never cross unloaded chunks.
            for (Direction d : Direction.Plane.HORIZONTAL) {
                level.getChunk((site.centerX() + d.getStepX() * SniperNestSites.FAR_LOOKOUT) >> 4,
                        (site.centerZ() + d.getStepZ() * SniperNestSites.FAR_LOOKOUT) >> 4);
            }
            Ground g = new Ground(area, site);
            if (why(h, null, g, false).isEmpty() || tries == 8) return g;
        }
    }

    private static SniperNestSites.Rules rules(boolean eased) {
        return new SniperNestSites.Rules(DISTANCE, eased);
    }

    private static Optional<String> why(GameTestHelper h, @Nullable ArkState.Stall stall, Ground g, boolean eased) {
        return SniperNestSites.far(surface(h), g.area(), stall, g.site(), rules(eased))
                .or(() -> SniperNestSites.ground(surface(h), g.site(), rules(eased)));
    }

    private static void expect(GameTestHelper h, @Nullable ArkState.Stall stall, Ground g, @Nullable String reason, boolean eased, String what) {
        Optional<String> why = why(h, stall, g, eased);
        h.assertTrue(reason == null ? why.isEmpty() : why.equals(Optional.of(reason)),
                what + ": the site " + (reason == null ? "will not do: " + why : "will do, or for another reason: " + why));
    }

    /** The shipped apoc_ark:camp/sniper_nest template exists (7x4x7), holds Alpha Wolf & block markers, and falls back cleanly. */
    @GameTest(template = ROOM)
    public static void shippedTemplateHasBossAndLootMarkers(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        StructureTemplate template = level.getStructureManager().get(SHIPPED).orElse(null);
        h.assertTrue(template != null, "missing template " + SHIPPED);
        h.assertTrue(template.getSize().getX() == 7 && template.getSize().getY() == 4 && template.getSize().getZ() == 7,
                "unexpected size " + template.getSize());
        List<StructureTemplate.StructureBlockInfo> markers = template.filterBlocks(BlockPos.ZERO,
                new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(), Blocks.STRUCTURE_BLOCK);
        boolean hasAlphaWolf = markers.stream().anyMatch(m -> m.nbt() != null
                && m.nbt().getString("metadata").contains("apoc_ark:entity apoc_mobs:boss")
                && m.nbt().getString("metadata").contains("apoc_mobs:alpha_wolf"));
        long blockMarkers = markers.stream().filter(m -> m.nbt() != null && m.nbt().getString("metadata").startsWith("apoc_ark:block ")).count();
        h.assertTrue(hasAlphaWolf, "template lacks Alpha Wolf entity marker");
        h.assertTrue(blockMarkers >= 10, "template lacks block markers: " + blockMarkers);
        h.succeed();
    }

    /** Level plains ground far from anchor, safehouse, stall, and structures works in all four rotations. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void levelPlainsGroundWillDo(GameTestHelper h) {
        for (Rotation r : Rotation.values()) {
            Ground g = ground(h, r);
            expect(h, null, g, null, false, "rotation " + r);
        }
        h.succeed();
    }

    /** Rejects sites too near anchor (128), safehouse (128), or 千両屋 stall (96). */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void notNearAnchorSafehouseOrStall(GameTestHelper h) {
        Ground g = ground(h, Rotation.NONE);
        LandingArea nearAnchor = new LandingArea(Level.OVERWORLD, g.site().centerX() - DISTANCE + 2, g.site().centerZ(), RADIUS);
        expect(h, null, new Ground(nearAnchor, g.site()), "anchor", false, "near anchor");
        ArkState.Stall nearbyStall = new ArkState.Stall(g.area().key(), Level.OVERWORLD,
                new BlockPos(g.site().centerX(), GRASS, g.site().centerZ() + SniperNestSites.STALL_GAP - 4),
                Rotation.NONE, new BoundingBox(g.site().centerX(), GRASS, g.site().centerZ() + SniperNestSites.STALL_GAP - 4,
                        g.site().centerX() + 2, GRASS + 3, g.site().centerZ() + SniperNestSites.STALL_GAP - 2), List.of());
        expect(h, nearbyStall, g, "stall", false, "near stall");
        ArkState.Stall farStall = new ArkState.Stall(g.area().key(), Level.OVERWORLD,
                new BlockPos(g.site().centerX(), GRASS, g.site().centerZ() + SniperNestSites.STALL_GAP + 6),
                Rotation.NONE, new BoundingBox(g.site().centerX(), GRASS, g.site().centerZ() + SniperNestSites.STALL_GAP + 6,
                        g.site().centerX() + 2, GRASS + 3, g.site().centerZ() + SniperNestSites.STALL_GAP + 8), List.of());
        expect(h, farStall, g, null, false, "far from stall");
        try {
            Safehouses.setTestQuery(new SafehouseQuery() {
                @Override
                public List<Safehouse> active(ServerLevel level) {
                    return List.of(new Safehouse(new BlockPos(g.site().centerX(), GRASS, g.site().centerZ() + DISTANCE - 2), 16));
                }

                @Override
                public boolean hit(ServerLevel level, BlockPos at, float damage, @Nullable Entity by) {
                    return false;
                }
            });
            expect(h, null, g, "safehouse", false, "near safehouse");
        } finally {
            Safehouses.setTestQuery(null);
        }
        h.succeed();
    }

    /** Rejects sites near surface structures (within 32 blocks) while ignoring underground structures. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void notNearAStructure(GameTestHelper h) {
        ServerLevel level = surface(h);
        Ground g = ground(h, Rotation.NONE);
        Structure village = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.VILLAGE_PLAINS);
        Structure mineshaft = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.MINESHAFT);
        int gap = SniperNestSites.STRUCTURE_GAP;
        withStart(level, village, g.site().pad().maxX() + gap - 1, g.site().centerZ(),
                () -> expect(h, null, g, "structure", false, "near village"));
        withStart(level, mineshaft, g.site().pad().maxX() + gap - 1, g.site().centerZ(),
                () -> expect(h, null, g, null, false, "near mineshaft"));
        h.succeed();
    }

    private static void withStart(ServerLevel level, Structure structure, int x, int z, Runnable check) {
        DesertPyramidPiece probe = new DesertPyramidPiece(RandomSource.create(1), 0, 0);
        BoundingBox grown = structure.adjustBoundingBox(probe.getBoundingBox());
        DesertPyramidPiece piece = new DesertPyramidPiece(RandomSource.create(1), x - grown.minX(), z - grown.minZ());
        BoundingBox box = structure.adjustBoundingBox(piece.getBoundingBox());
        ChunkPos start = new ChunkPos(new BlockPos(piece.getBoundingBox().minX(), 0, piece.getBoundingBox().minZ()));
        List<ChunkPos> touched = ChunkPos.rangeClosed(new ChunkPos(new BlockPos(box.minX(), 0, box.minZ())),
                new ChunkPos(new BlockPos(box.maxX(), 0, box.maxZ()))).toList();
        java.util.Map<ChunkPos, java.util.Map<Structure, it.unimi.dsi.fastutil.longs.LongSet>> refs = new java.util.HashMap<>();
        LevelChunk startChunk = level.getChunk(start.x, start.z);
        java.util.Map<Structure, StructureStart> starts = java.util.Map.copyOf(startChunk.getAllStarts());
        try {
            StructureStart made = new StructureStart(structure, start, 0, new PiecesContainer(List.of(piece)));
            startChunk.setStartForStructure(structure, made);
            for (ChunkPos c : touched) {
                LevelChunk chunk = level.getChunk(c.x, c.z);
                java.util.Map<Structure, it.unimi.dsi.fastutil.longs.LongSet> had = new java.util.HashMap<>();
                chunk.getAllReferences().forEach((s, set) -> had.put(s, new it.unimi.dsi.fastutil.longs.LongOpenHashSet(set)));
                refs.put(c, had);
                chunk.addReferenceForStructure(structure, start.toLong());
            }
            check.run();
        } finally {
            startChunk.setAllStarts(starts);
            refs.forEach((c, had) -> level.getChunk(c.x, c.z).setAllReferences(had));
        }
    }

    /** Rejects hollows and uphill orientations, and rotates the front downhill toward lower terrain. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void prefersHighGroundAndFacesDownhill(GameTestHelper h) {
        ServerLevel level = surface(h);
        Ground g = ground(h, Rotation.NONE);
        int cx = g.site().centerX(), cz = g.site().centerZ();
        int look = SniperNestSites.LOOKOUT;

        // Build a tall hill 12 blocks north of the flat site: facing north is uphill; eased allows it.
        BlockPos hill = new BlockPos(cx, GRASS + 3, cz - look);
        level.setBlock(hill.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(hill, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        try {
            expect(h, null, g, "uphill", false, "facing north toward hill");
            expect(h, null, g, null, true, "eased ignores uphill");
            // On a raised mound on the south flank while north is lower, rotationsDownhill must not pick SOUTH (uphill).
            List<Rotation> order = SniperNestSites.rotationsDownhill(level, cx, cz, true, level.getRandom());
            h.assertTrue(!order.getFirst().rotate(Direction.NORTH).equals(Direction.NORTH),
                    "rotationsDownhill put uphill first: " + order);

            // Add hills to the east and south too: now the site sits in a hollow.
            for (Direction d : new Direction[] {Direction.EAST, Direction.SOUTH}) {
                BlockPos sideHill = new BlockPos(cx + d.getStepX() * look, GRASS + 3, cz + d.getStepZ() * look);
                level.setBlock(sideHill.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(sideHill, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            Ground facingWest = new Ground(g.area(), StallSites.site(level.getStructureManager().getOrCreate(SHIPPED), cx, GRASS + 1, cz, Rotation.COUNTERCLOCKWISE_90));
            expect(h, null, facingWest, "hollow", false, "surrounded by higher terrain");
            h.assertTrue(SniperNestSites.rotationsDownhill(level, cx, cz, true, level.getRandom()).getFirst() == Rotation.COUNTERCLOCKWISE_90,
                    "rotationsDownhill should pick west when N/E/S are higher");
        } finally {
            for (Direction d : new Direction[] {Direction.NORTH, Direction.EAST, Direction.SOUTH}) {
                for (int dy = 1; dy <= 3; dy++) {
                    level.setBlock(new BlockPos(cx + d.getStepX() * look, GRASS + dy, cz + d.getStepZ() * look),
                            Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        h.succeed();
    }

    /** Rejects biomes outside #apoc_ark:sniper_nest_biomes under strict rules, allowing them when eased. */
    @GameTest(template = ROOM, timeoutTicks = TIMEOUT)
    public static void notInWrongBiomeUnlessEased(GameTestHelper h) {
        ServerLevel level = surface(h);
        Ground g = ground(h, Rotation.NONE);
        int cx = g.site().centerX() >> 4, cz = g.site().centerZ() >> 4;
        Holder<Biome> desert = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.DESERT);
        Holder<Biome> plains = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        var sampler = level.getChunkSource().randomState().sampler();
        try {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    level.getChunk(cx + dx, cz + dz).fillBiomesFromNoise((bx, by, bz, s) -> desert, sampler);
                }
            }
            expect(h, null, g, "biome", false, "desert strict");
            expect(h, null, g, null, true, "desert eased");
        } finally {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    level.getChunk(cx + dx, cz + dz).fillBiomesFromNoise((bx, by, bz, s) -> plains, sampler);
                }
            }
        }
        h.succeed();
    }

    /** Sniper nest record and cycle survive ArkState NBT round-trips, and so do who the nests taken away had put in. */
    @GameTest(template = ROOM)
    public static void theSniperNestIsKept(GameTestHelper h) {
        ArkState state = ArkState.load(new CompoundTag(), h.getLevel().registryAccess());
        ArkState.SniperNest nest = new ArkState.SniperNest("minecraft:overworld 100 200 256 @2", Level.OVERWORLD,
                new BlockPos(330, 64, 210), Rotation.CLOCKWISE_180, new BoundingBox(330, 64, 210, 336, 67, 216),
                List.of(UUID.randomUUID()));
        state.noteSniperNest(nest.cycle(), nest);
        UUID gone = UUID.randomUUID();
        state.noteSniperNestGone(List.of(gone));
        ArkState again = ArkState.load(state.save(new CompoundTag(), h.getLevel().registryAccess()), h.getLevel().registryAccess());
        h.assertTrue(again.sniperNest().equals(Optional.of(nest)) && again.sniperNestCycle().equals(Optional.of(nest.cycle())),
                "read back: " + again.sniperNest());
        h.assertTrue(again.sniperNestGone(gone) && !again.sniperNestGone(nest.occupants().getFirst()), "who went is not read back as it was");
        h.succeed();
    }

    // ---- Automatic placement & relocation on epoch advance and ark voyage.

    @BeforeBatch(batch = NEST_BATCH)
    public static void arkWithSniperNest(ServerLevel level) {
        RandomSource random = level.getRandom();
        int x = -4_000_000 - random.nextInt(2_000_000), z = 4_000_000 + random.nextInt(2_000_000);
        TEST_EPOCH.set(0);
        SniperNests.setTestEpoch(TEST_EPOCH::get);
        ArkConfig.override(new ArkConfig.Rules(Set.of(Level.NETHER), false, true, List.of(new FreeBuildZone(Level.NETHER, 0, 0, 20))));
        ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER).over(Level.OVERWORLD, x, z, RADIUS));
        ArkConfig.overridePregen(ArkConfig.Pregen.OFF);
        ArkConfig.overrideStall(new ArkConfig.Stall(Optional.empty(), DISTANCE));
        ArkConfig.overrideSniperNest(new ArkConfig.SniperNest(Optional.of(SHIPPED), DISTANCE));
    }

    @AfterBatch(batch = NEST_BATCH)
    public static void afterSniperNest(ServerLevel level) {
        SniperNests.setTestEpoch(null);
        TEST_EPOCH.set(0);
        ArkConfig.overrideSniperNest(null);
        ArkConfig.overrideStall(null);
        ArkConfig.overridePregen(null);
        ArkConfig.overrideShip(null);
        ArkConfig.override(null);
    }

    private static Optional<ArkState.SniperNest> nest(MinecraftServer server) {
        return ArkState.get(server).sniperNest();
    }

    private static void stands(GameTestHelper h, LandingArea area, ArkState.SniperNest n) {
        ServerLevel level = surface(h);
        BoundingBox box = n.box();
        long dx = (box.minX() + box.maxX()) / 2 - area.centerX(), dz = (box.minZ() + box.maxZ()) / 2 - area.centerZ();
        h.assertTrue(dx * dx + dz * dz >= (long) (DISTANCE - 2) * (DISTANCE - 2), "too close to anchor: " + box);
        h.assertTrue(area.contains(box.minX(), box.minZ()) && area.contains(box.maxX(), box.maxZ()), "outside landing area: " + box);
        int barrels = 0, lecterns = 0;
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            h.assertFalse(level.getBlockState(p).is(Blocks.STRUCTURE_BLOCK), "leftover structure_block at " + p);
            if (level.getBlockState(p).is(Blocks.BARREL)) barrels++;
            if (level.getBlockState(p).is(Blocks.LECTERN)) lecterns++;
        }
        h.assertTrue(barrels == 2 && lecterns == 1, "expected fallback barrels=2 lectern=1, got " + barrels + "/" + lecterns);
    }

    /**
     * One sniper nest is placed in a ready landing area; incrementing the region epoch relocates it within the same
     * area (discarding its occupant + summoned child while sparing bystanders), and moving the ark 5000 blocks relocates
     * it to the new area cleanly. An occupant out past the chunks loaded round the nest as it goes (Alpha Wolf keeps far
     * wider round it), and what it summoned, do not come back as their chunk loads again; what an occupant summoned that
     * is loaded but as far goes with the nest. With the template emptied, the nest goes at the next cycle and none comes.
     */
    @GameTest(template = ROOM, batch = NEST_BATCH, timeoutTicks = TIMEOUT)
    public static void oneSniperNestMovesWithArkAndEpoch(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        ServerLevel level = surface(h);
        LandingArea first = LandingArea.current(server).orElseThrow();
        ArkState.SniperNest[] placed = new ArkState.SniperNest[3];
        UUID[] companionIds = new UUID[2]; // [0] synthetic occupant, [1] its summoned child; bystander spared
        // [0] an occupant away from the nest, [1] what it summoned, [2] a bystander there; [3] what [0] of companionIds
        // summoned, loaded but as far away.
        UUID[] away = new UUID[4];
        ChunkPos[] awayChunks = new ChunkPos[2]; // [0] where the away ones unload, [1] where the loaded one stays
        BlockPos[] middle = new BlockPos[1];

        h.startSequence()
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(nest(server).filter(n -> n.cycle().equals(first.key())).isPresent()
                        && !SniperNests.busy(), "no sniper nest in initial area")))
                .thenExecute(() -> {
                    placed[0] = nest(server).orElseThrow();
                    stands(h, first, placed[0]);
                    middle[0] = new BlockPos((placed[0].box().minX() + placed[0].box().maxX()) / 2, placed[0].box().minY(),
                            (placed[0].box().minZ() + placed[0].box().maxZ()) / 2);
                    awayChunks[0] = new ChunkPos(middle[0].offset(AWAY, 0, 0));
                    awayChunks[1] = new ChunkPos(middle[0].offset(0, 0, AWAY));
                    for (ChunkPos c : awayChunks) {
                        level.getChunk(c.x, c.z);
                        level.setChunkForced(c.x, c.z, true);
                    }
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(Stream.of(awayChunks).allMatch(c -> level.areEntitiesLoaded(c.toLong())),
                        "the chunks away from the nest did not load")))
                .thenExecute(() -> {
                    // Spawn a synthetic occupant, a SpawnOrigin.SUMMONED child linked to it, and an unrelated bystander.
                    ArmorStand occupant = armorStand(level, middle[0], null);
                    ArmorStand summoned = armorStand(level, middle[0].offset(2, 0, 0), occupant.getUUID());
                    armorStand(level, middle[0].offset(-2, 0, 0), null);
                    companionIds[0] = occupant.getUUID();
                    companionIds[1] = summoned.getUUID();
                    // An occupant away from the nest, what it summoned and a bystander, left to unload; and what the first
                    // occupant summoned, as far the other way, kept loaded.
                    BlockPos there = middle[0].offset(AWAY, 0, 0);
                    ArmorStand awayOccupant = armorStand(level, there, null);
                    away[0] = awayOccupant.getUUID();
                    away[1] = armorStand(level, there.offset(2, 0, 0), awayOccupant.getUUID()).getUUID();
                    away[2] = armorStand(level, there.offset(-2, 0, 0), null).getUUID();
                    away[3] = armorStand(level, middle[0].offset(0, 0, AWAY), occupant.getUUID()).getUUID();
                    level.setChunkForced(awayChunks[0].x, awayChunks[0].z, false);
                    // Add the synthetic occupants into ArkState.SniperNest so SniperNests.take clears them & their summoned children.
                    ArkState.get(server).noteSniperNest(placed[0].cycle(), new ArkState.SniperNest(placed[0].cycle(), placed[0].dimension(),
                            placed[0].origin(), placed[0].rotation(), placed[0].box(), List.of(occupant.getUUID(), awayOccupant.getUUID())));
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(level.getEntity(away[0]) == null && level.getEntity(away[1]) == null
                        && level.getEntity(away[2]) == null, "the ones away from the nest did not unload")))
                .thenExecute(() -> TEST_EPOCH.set(1))
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(nest(server).filter(n -> n.cycle().equals(first.key() + " @1")).isPresent()
                        && !SniperNests.busy(), "sniper nest did not move on region epoch advance")))
                .thenExecute(() -> {
                    placed[1] = nest(server).orElseThrow();
                    stands(h, first, placed[1]);
                    h.assertFalse(placed[1].origin().equals(placed[0].origin()), "sniper nest picked exact same origin on epoch refresh");
                    h.assertTrue(level.getEntity(away[3]) == null, "what the occupant summoned, loaded away from the nest, stayed");
                    level.setChunkForced(awayChunks[1].x, awayChunks[1].z, false);
                    level.setChunkForced(awayChunks[0].x, awayChunks[0].z, true);
                    keep(level, placed[0].box(), true);
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(entitiesIn(level, placed[0].box()) && level.areEntitiesLoaded(awayChunks[0].toLong())
                        && level.getEntity(away[2]) != null, "old epoch nest entities not loaded")))
                .thenExecute(() -> {
                    BoundingBox oldBox = placed[0].box();
                    for (BlockPos p : BlockPos.betweenClosed(oldBox.minX(), oldBox.minY(), oldBox.minZ(), oldBox.maxX(), oldBox.maxY(), oldBox.maxZ())) {
                        h.assertTrue(level.getBlockState(p).isAir(), "old epoch nest left block at " + p);
                    }
                    h.assertTrue(level.getEntity(companionIds[0]) == null, "old occupant remained after epoch refresh");
                    h.assertTrue(level.getEntity(companionIds[1]) == null, "old summoned child remained after epoch refresh");
                    List<ArmorStand> spared = level.getEntitiesOfClass(ArmorStand.class, AABB.of(oldBox).inflate(4));
                    h.assertTrue(spared.size() == 1, "bystander should remain near old nest, found " + spared.size());
                    h.assertTrue(level.getEntity(away[0]) == null, "the occupant away from the nest came back as its chunk loaded");
                    h.assertTrue(level.getEntity(away[1]) == null, "what the occupant away from the nest summoned came back");
                    keep(level, oldBox, false);
                    level.setChunkForced(awayChunks[0].x, awayChunks[0].z, false);
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertFalse(level.getChunkSource().hasChunk(placed[1].origin().getX() >> 4,
                        placed[1].origin().getZ() >> 4), "old epoch nest chunk still loaded")))
                .thenExecute(() -> {
                    ArkConfig.overrideShip(ArkConfig.Ship.DEFAULT.inDimension(Level.NETHER)
                            .over(Level.OVERWORLD, first.centerX() + 5000, first.centerZ(), RADIUS));
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(nest(server).filter(n -> !n.cycle().startsWith(first.key())).isPresent()
                        && !SniperNests.busy(), "sniper nest did not move with the ark")))
                .thenExecute(() -> {
                    stands(h, LandingArea.current(server).orElseThrow(), nest(server).orElseThrow());
                    BoundingBox oldBox = placed[1].box();
                    for (BlockPos p : BlockPos.betweenClosed(oldBox.minX(), oldBox.minY(), oldBox.minZ(), oldBox.maxX(), oldBox.maxY(), oldBox.maxZ())) {
                        h.assertTrue(level.getBlockState(p).isAir(), "voyage left old nest block at " + p);
                    }
                    // No template: the nest goes as the cycle turns, and none comes.
                    placed[2] = nest(server).orElseThrow();
                    ArkConfig.overrideSniperNest(new ArkConfig.SniperNest(Optional.empty(), DISTANCE));
                    TEST_EPOCH.set(2);
                })
                .thenWaitUntil(Waits.eachTick(() -> h.assertTrue(nest(server).isEmpty()
                        && ArkState.get(server).sniperNestCycle().filter(c -> c.endsWith(" @2")).isPresent() && !SniperNests.busy(),
                        "the sniper nest stayed with no template")))
                .thenExecute(() -> {
                    BoundingBox oldBox = placed[2].box();
                    for (BlockPos p : BlockPos.betweenClosed(oldBox.minX(), oldBox.minY(), oldBox.minZ(), oldBox.maxX(), oldBox.maxY(), oldBox.maxZ())) {
                        h.assertTrue(level.getBlockState(p).isAir(), "with no template the old nest left a block at " + p);
                    }
                })
                .thenSucceed();
    }

    /** An armour stand at {@code at}, summoned by {@code parent} if one is given. */
    private static ArmorStand armorStand(ServerLevel level, BlockPos at, @Nullable UUID parent) {
        ArmorStand stand = EntityType.ARMOR_STAND.create(level);
        stand.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        if (parent != null) SpawnOrigin.mark(stand, SpawnOrigin.of(SpawnOrigin.Kind.SUMMONED, ApocArk.id("test"), parent));
        level.addFreshEntity(stand);
        return stand;
    }

    private static void keep(ServerLevel level, BoundingBox box, boolean on) {
        for (ChunkPos c : ChunkPos.rangeClosed(new ChunkPos(new BlockPos(box.minX() - 4, 0, box.minZ() - 4)),
                new ChunkPos(new BlockPos(box.maxX() + 4, 0, box.maxZ() + 4))).toList()) {
            level.setChunkForced(c.x, c.z, on);
        }
    }

    private static boolean entitiesIn(ServerLevel level, BoundingBox box) {
        return ChunkPos.rangeClosed(new ChunkPos(new BlockPos(box.minX() - 4, 0, box.minZ() - 4)),
                new ChunkPos(new BlockPos(box.maxX() + 4, 0, box.maxZ() + 4))).allMatch(c -> level.areEntitiesLoaded(c.toLong()));
    }
}
