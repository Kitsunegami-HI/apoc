package dev.apoc.facility.gametest;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.military.BulkheadDoorBlock;
import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.worldgen.OtherModsProcessor;
import dev.apoc.facility.worldgen.RuinProcessor;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A bunker is whole or a ruin all through, one in three whole: its structure's {@code pool_aliases} send every one of its
 * pools to the ruined copy at once, or none. A ruined one has every tile ruined and its four locked rooms just as they
 * were, shut; raid's spawn markers have a floor under them in either.
 */
@GameTestHolder(ApocFacility.MODID)
@PrefixGameTestTemplate(false)
public final class BunkerRuinGameTests {
    private static final String AREA = "gametest/empty_48", BATCH = "structures";
    /** The tests' own world seed, so that the same bunkers come out every time. */
    private static final long SEED = 20261212L;
    private static final List<String> TILES = List.of("tile_0_3_0",
            "tile_0_2_0", "tile_1_2_0", "tile_0_2_1", "tile_1_2_1",
            "tile_0_1_0", "tile_1_1_0", "tile_0_1_1", "tile_1_1_1",
            "tile_0_0_0", "tile_1_0_0", "tile_0_0_1", "tile_1_0_1");

    /** A locked room: a cell in it, and the box its walls are in, in the bunker's own frame (ground level is 0). */
    private record Vault(String name, BlockPos inside, BlockPos low, BlockPos high) {}

    private static final List<Vault> VAULTS = List.of(
            new Vault("the storeroom on B1", new BlockPos(14, -8, 52), new BlockPos(6, -10, 46), new BlockPos(22, -4, 60)),
            new Vault("the armoury on B3", new BlockPos(14, -22, 52), new BlockPos(6, -24, 46), new BlockPos(24, -18, 60)),
            new Vault("the red card core on B4", new BlockPos(44, -30, 13), new BlockPos(36, -32, 5), new BlockPos(58, -25, 21)),
            new Vault("the purple card containment on B5", new BlockPos(46, -40, 47), new BlockPos(37, -42, 38), new BlockPos(55, -33, 56)));

    private BunkerRuinGameTests() {}

    /** Of many bunkers, each is whole or ruined in all its tiles; about one in three is whole. */
    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void aBunkerIsWholeOrARuinThroughout(GameTestHelper h) {
        Land land = new Land(h);
        for (String variant : List.of("woodland", "desert")) {
            String structure = structure(variant);
            Map<StructurePoolElement, String> whole = elements(h, variant, false), ruined = elements(h, variant, true);
            int wholes = 0, ruins = 0;
            for (int i = 0; i < 1000 && wholes + ruins < 60; i++) {
                ChunkPos chunk = new ChunkPos(i % 32 * 23 - 360, i / 32 * 23 - 360);
                StructureStart start = land.generate(h, structure, chunk);
                if (!start.isValid()) continue; // not on level ground
                List<StructurePiece> pieces = start.getPieces();
                long r = pieces.stream().filter(p -> ruined.containsKey(element(p))).count();
                long w = pieces.stream().filter(p -> whole.containsKey(element(p))).count();
                h.assertTrue(pieces.size() == TILES.size() && r + w == pieces.size() && (r == 0 || w == 0),
                        structure + " at " + chunk + " has " + pieces.size() + " tiles, " + r + " of them ruined and " + w + " whole");
                if (r == 0) wholes++;
                else ruins++;
            }
            // About 20 of 60; the seed is fixed, so this is the same every time.
            h.assertTrue(wholes + ruins == 60 && wholes >= 10 && wholes <= 30, structure + ": " + wholes + " whole, " + ruins + " ruined");
        }
        h.succeed();
    }

    /** As it is generated: a ruined woodland bunker, and a whole one. */
    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void aRuinedWoodlandBunkerKeepsItsLockedRoomsShut(GameTestHelper h) {
        ruinedAndWhole(h, "woodland", new BlockPos(2400, 40, 2600));
        h.succeed();
    }

    @GameTest(template = AREA, batch = BATCH, timeoutTicks = 400)
    public static void aRuinedDesertBunkerKeepsItsLockedRoomsShut(GameTestHelper h) {
        ruinedAndWhole(h, "desert", new BlockPos(2400, 40, 2800));
        h.succeed();
    }

    /**
     * The spawn markers: 3 or 4 on each underground level (18 in all) plus 1 outdoors at the north entry for boss Andrei,
     * the same in a whole bunker and a ruined one, each where its tile has air with air over it.
     */
    @GameTest(template = AREA, batch = BATCH)
    public static void theBunkersSpawnMarkersHaveRoom(GameTestHelper h) {
        for (String variant : List.of("woodland", "desert")) {
            Map<String, Set<BlockPos>> whole = markers(h, variant, false), ruined = markers(h, variant, true);
            h.assertTrue(whole.equals(ruined), variant + ": the whole bunker has its markers at " + whole + ", the ruined one at " + ruined);
            Map<Integer, Integer> levels = new TreeMap<>();
            whole.forEach((tile, places) -> {
                StructureTemplate template = h.getLevel().getStructureManager().get(ApocFacility.id("bunker/" + variant + "/" + tile)).orElseThrow();
                Set<BlockPos> air = new HashSet<>();
                template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.AIR).forEach(b -> air.add(b.pos()));
                for (BlockPos at : places) {
                    h.assertTrue(air.contains(at) && air.contains(at.above()), variant + " " + tile + ": no room at " + at);
                    levels.merge(at.getY() + bottom(tile), 1, Integer::sum);
                }
            });
            List<Integer> underground = levels.entrySet().stream().filter(e -> e.getKey() < 0).map(Map.Entry::getValue).toList();
            h.assertTrue(levels.getOrDefault(1, 0) == 1 && underground.size() == 5
                    && underground.stream().allMatch(n -> n >= 3 && n <= 4)
                    && underground.stream().mapToInt(Integer::intValue).sum() == 18, variant + ": markers by level " + levels);
            for (boolean isRuined : new boolean[] {false, true}) {
                List<OtherModsProcessor.Swap> entry = elements(h, variant, isRuined).entrySet().stream()
                        .filter(e -> e.getValue().equals("tile_0_3_0"))
                        .map(Map.Entry::getKey)
                        .flatMap(el -> swaps(processors(h, el)).stream())
                        .distinct()
                        .toList();
                h.assertTrue(entry.size() == 1, variant + " ruined=" + isRuined + " tile_0_3_0 markers: " + entry);
                var nbt = entry.getFirst().nbt().orElseThrow();
                h.assertTrue(nbt.getString("pool").equals("apoc_mobs:bosses/andrei")
                        && nbt.getInt("count") == 1 && nbt.getFloat("chance") == 0.5F && nbt.getInt("reach") == 96,
                        variant + " tile_0_3_0 nbt: " + nbt);
                StructureTemplate topTile = h.getLevel().getStructureManager().get(ApocFacility.id("bunker/" + variant + "/tile_0_3_0")).orElseThrow();
                BlockPos at = entry.getFirst().at();
                Set<BlockPos> topAir = new HashSet<>();
                topTile.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.AIR).forEach(b -> topAir.add(b.pos()));
                for (int dy = 0; dy <= 8; dy++) {
                    h.assertTrue(topAir.contains(at.above(dy)), variant + " bunker entry marker blocked at +" + dy + " above " + at);
                }
            }
        }
        h.succeed();
    }

    private static String structure(String variant) {
        return variant.equals("woodland") ? "bunker" : "bunker_desert";
    }

    /** What the bunker's pools hold, as built or ruined, by the tile each puts in. */
    private static Map<StructurePoolElement, String> elements(GameTestHelper h, String variant, boolean ruined) {
        var pools = h.getLevel().registryAccess().registryOrThrow(Registries.TEMPLATE_POOL);
        Map<StructurePoolElement, String> tiles = new HashMap<>();
        for (String pool : Stream.concat(Stream.of("start"), TILES.stream()).toList()) {
            ResourceLocation id = ApocFacility.id("bunker/" + variant + "/" + (ruined ? "ruined/" : "") + pool);
            StructureTemplatePool p = pools.get(id);
            h.assertTrue(p != null, "there is no pool " + id);
            for (StructurePoolElement e : p.getShuffledTemplates(RandomSource.create(0))) tiles.put(e, pool.equals("start") ? "tile_0_3_0" : pool);
        }
        return tiles;
    }

    private static StructurePoolElement element(StructurePiece piece) {
        return ((PoolElementStructurePiece) piece).getElement();
    }

    /** What is done to an element as it is placed. */
    static List<StructureProcessor> processors(GameTestHelper h, StructurePoolElement element) {
        RegistryAccess registries = h.getLevel().registryAccess();
        JsonElement json = StructurePoolElement.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), element).getOrThrow();
        ResourceLocation list = ResourceLocation.parse(json.getAsJsonObject().get("processors").getAsString());
        return registries.registryOrThrow(Registries.PROCESSOR_LIST).getOptional(list).orElseThrow().list();
    }

    private static List<OtherModsProcessor.Swap> swaps(List<StructureProcessor> processors) {
        return processors.stream().filter(OtherModsProcessor.class::isInstance).flatMap(p -> ((OtherModsProcessor) p).swaps().stream()).toList();
    }

    /** The spawn markers the bunker's pools put in, by tile; the ruined ones are ruined, the others not. */
    private static Map<String, Set<BlockPos>> markers(GameTestHelper h, String variant, boolean ruined) {
        Map<String, Set<BlockPos>> markers = new HashMap<>();
        elements(h, variant, ruined).forEach((element, tile) -> {
            List<StructureProcessor> processors = processors(h, element);
            long ruins = processors.stream().filter(RuinProcessor.class::isInstance).count();
            h.assertTrue(ruins == (ruined ? 1 : 0), variant + " " + tile + (ruined ? " ruined" : "") + " is ruined " + ruins + " times");
            for (OtherModsProcessor.Swap swap : swaps(processors)) {
                h.assertTrue(swap.state().getString("Name").equals("apoc_raid:spawn_marker"), variant + " " + tile + " puts in " + swap.state());
                markers.computeIfAbsent(tile, t -> new HashSet<>()).add(swap.at());
            }
        });
        return markers;
    }

    /** The lowest level of a tile, in the bunker's frame. */
    private static int bottom(String tile) {
        return switch (tile.charAt(7)) {
            case '3' -> -2;
            case '2' -> -17;
            case '1' -> -32;
            default -> -43;
        };
    }

    /**
     * The ordinary world's land, from the tests' seed. The test world's is flat at its very bottom, where a bunker,
     * which goes 43 blocks down, would not fit.
     */
    record Land(ChunkGenerator generator, RandomState random) {
        Land(GameTestHelper h) {
            this(h.getLevel().registryAccess().registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.NORMAL).value().overworld().orElseThrow().generator(), h);
        }

        private Land(ChunkGenerator generator, GameTestHelper h) {
            this(generator, RandomState.create(((NoiseBasedChunkGenerator) generator).generatorSettings().value(),
                    h.getLevel().registryAccess().lookupOrThrow(Registries.NOISE), SEED));
        }

        StructureStart generate(GameTestHelper h, String structure, ChunkPos chunk) {
            RegistryAccess registries = h.getLevel().registryAccess();
            Structure s = registries.registryOrThrow(Registries.STRUCTURE).get(ApocFacility.id(structure));
            return s.generate(registries, generator, generator.getBiomeSource(), random, h.getLevel().getStructureManager(), SEED, chunk, 0,
                    LevelHeightAccessor.create(-64, 384), biome -> true);
        }
    }

    /** A bunker put in the world as the world's generation puts it: its tiles, by name, and the box round them. */
    private record Bunker(String variant, boolean ruined, Map<String, PoolElementStructurePiece> tiles, BoundingBox box) {
        /** Where a place in the bunker's frame is in the world. */
        BlockPos at(BlockPos inBunker) {
            String tile = "tile_" + inBunker.getX() / 32 + "_" + (inBunker.getY() >= -2 ? 3 : inBunker.getY() >= -17 ? 2 : inBunker.getY() >= -32 ? 1 : 0)
                    + "_" + inBunker.getZ() / 32;
            return at(tile, inBunker.offset(-inBunker.getX() / 32 * 32, -bottom(tile), -inBunker.getZ() / 32 * 32));
        }

        /** Where a place in a tile's template is in the world. */
        BlockPos at(String tile, BlockPos inTile) {
            PoolElementStructurePiece piece = tiles.get(tile);
            return piece.getPosition().offset(StructureTemplate.transform(inTile, Mirror.NONE, piece.getRotation(), BlockPos.ZERO));
        }

        void fill(ServerLevel level, BlockState with) {
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                level.setBlock(p, with, Block.UPDATE_CLIENTS);
            }
        }

        void clear(ServerLevel level) {
            fill(level, Blocks.AIR.defaultBlockState());
        }
    }

    /** A ruined bunker and a whole one, each the first the seed makes, generated with its lowest corner at {@code at}. */
    private static void ruinedAndWhole(GameTestHelper h, String variant, BlockPos at) {
        Map<StructurePoolElement, String> whole = elements(h, variant, false), ruined = elements(h, variant, true);
        Land land = new Land(h);
        StructureStart aRuin = null, aWhole = null;
        for (int i = 0; i < 400 && (aRuin == null || aWhole == null); i++) {
            StructureStart start = land.generate(h, structure(variant), new ChunkPos(i * 23, 100));
            if (!start.isValid()) continue;
            if (ruined.containsKey(element(start.getPieces().getFirst()))) {
                if (aRuin == null) aRuin = start;
            } else if (aWhole == null) {
                aWhole = start;
            }
        }
        h.assertTrue(aRuin != null && aWhole != null, variant + ": no ruined bunker and whole one to look at");
        Bunker r = place(h, variant, true, aRuin, ruined, at), w = place(h, variant, false, aWhole, whole, at.offset(120, 0, 0));
        try {
            check(h, r);
            check(h, w);
        } finally {
            r.clear(h.getLevel());
            w.clear(h.getLevel());
        }
    }

    private static Bunker place(GameTestHelper h, String variant, boolean ruined, StructureStart start, Map<StructurePoolElement, String> tiles, BlockPos at) {
        ServerLevel level = h.getLevel();
        List<PoolElementStructurePiece> pieces = start.getPieces().stream().map(PoolElementStructurePiece.class::cast).toList();
        BoundingBox box = BoundingBox.encapsulatingBoxes(pieces.stream().map(StructurePiece::getBoundingBox).toList()).orElseThrow();
        int dx = at.getX() - box.minX(), dy = at.getY() - box.minY(), dz = at.getZ() - box.minZ();
        for (PoolElementStructurePiece piece : pieces) piece.move(dx, dy, dz);
        BoundingBox moved = box.moved(dx, dy, dz);
        for (int cx = moved.minX() >> 4; cx <= moved.maxX() >> 4; cx++) {
            for (int cz = moved.minZ() >> 4; cz <= moved.maxZ() >> 4; cz++) level.getChunk(cx, cz);
        }
        Bunker bunker = new Bunker(variant, ruined, new HashMap<>(), moved);
        // Ground full of water, as it may be so deep: none of it is to stay in the bunker's blocks.
        bunker.fill(level, Blocks.WATER.defaultBlockState());
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        BlockPos pivot = new BlockPos(moved.getCenter().getX(), moved.minY(), moved.getCenter().getZ());
        for (PoolElementStructurePiece piece : pieces) {
            piece.postProcess(level, level.structureManager(), generator, RandomSource.create(0), moved, new ChunkPos(pivot), pivot);
            bunker.tiles().put(tiles.get(piece.getElement()), piece);
        }
        h.assertTrue(bunker.tiles().keySet().equals(Set.copyOf(TILES)), variant + " came out as " + bunker.tiles().keySet());
        return bunker;
    }

    /**
     * Its locked rooms are shut by what cannot be broken, and they and what shuts them are as in its templates; no door
     * is left in part; none of its blocks holds the water that was there; the markers have a floor; and, laid over with
     * its templates, every tile of a ruined one changes, of a whole one none.
     */
    private static void check(GameTestHelper h, Bunker b) {
        ServerLevel level = h.getLevel();
        String what = (b.ruined() ? "the ruined " : "the whole ") + b.variant() + " bunker";
        Set<BlockPos> locked = new HashSet<>(), kept = new HashSet<>();
        for (Vault vault : VAULTS) shut(h, b, vault, locked, kept, what);

        int lit = 0;
        for (BlockPos p : BlockPos.betweenClosed(b.box().minX(), b.box().minY(), b.box().minZ(), b.box().maxX(), b.box().maxY(), b.box().maxZ())) {
            BlockState state = level.getBlockState(p);
            h.assertFalse(state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED),
                    what + " has water in " + state + " at " + p.toShortString());
            if (state.getBlock() instanceof BulkheadDoorBlock door) {
                h.assertTrue(door.isWhole(level, p, state), what + ": part of a door at " + p.toShortString() + ": " + state);
            } else if (state.getBlock() instanceof DoorBlock) {
                boolean lower = state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
                BlockState other = level.getBlockState(lower ? p.above() : p.below());
                h.assertTrue(other.is(state.getBlock()) && other.getValue(DoorBlock.HALF) != state.getValue(DoorBlock.HALF),
                        what + ": half a door at " + p.toShortString() + ": " + state);
            }
            if (!locked.contains(p) && state.hasProperty(PowerState.STATE) && state.getValue(PowerState.STATE) == PowerState.ON) lit++;
        }
        h.assertTrue(b.ruined() ? lit == 0 : lit > 0, what + " has " + lit + " lamps and instruments on outside its locked rooms");

        // Where the marker goes, raid puts it before the ruin is made, which leaves it be; without raid, rubble may lie there.
        int markers = 0;
        for (Map.Entry<String, PoolElementStructurePiece> tile : b.tiles().entrySet()) {
            for (OtherModsProcessor.Swap swap : swaps(processors(h, tile.getValue().getElement()))) {
                BlockPos p = b.at(tile.getKey(), swap.at());
                h.assertTrue(level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
                                && (b.ruined() || level.getBlockState(p).getCollisionShape(level, p).isEmpty())
                                && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty(),
                        what + ": the spawn marker of " + tile.getKey() + " at " + swap.at() + " has no floor or no room: "
                                + level.getBlockState(p.below()) + " under " + level.getBlockState(p) + ", " + level.getBlockState(p.above()));
                markers++;
            }
        }
        h.assertTrue(markers == 19, what + " has " + markers + " spawn markers");

        Map<BlockPos, BlockState> before = new HashMap<>();
        for (BlockPos p : kept) before.put(p, level.getBlockState(p));
        List<String> unchanged = new ArrayList<>();
        for (Map.Entry<String, PoolElementStructurePiece> tile : b.tiles().entrySet()) {
            PoolElementStructurePiece piece = tile.getValue();
            BoundingBox box = piece.getBoundingBox();
            Map<BlockPos, BlockState> was = new HashMap<>();
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) was.put(p.immutable(), level.getBlockState(p));
            StructureTemplate template = level.getStructureManager().get(ApocFacility.id("bunker/" + b.variant() + "/" + tile.getKey())).orElseThrow();
            // As its pool puts it, but for the ruin: other mods' blocks too, should there be any, and no water kept.
            StructurePlaceSettings asBuilt = new StructurePlaceSettings().setRotation(piece.getRotation()).setKnownShape(true)
                    .setLiquidSettings(LiquidSettings.IGNORE_WATERLOGGING)
                    .addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK).addProcessor(JigsawReplacementProcessor.INSTANCE);
            processors(h, piece.getElement()).stream().filter(OtherModsProcessor.class::isInstance).forEach(asBuilt::addProcessor);
            template.placeInWorld(level, piece.getPosition(), piece.getPosition(), asBuilt, RandomSource.create(0), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            int changed = 0;
            for (Map.Entry<BlockPos, BlockState> cell : was.entrySet()) if (level.getBlockState(cell.getKey()) != cell.getValue()) changed++;
            if (b.ruined() ? changed < 10 : changed > 0) unchanged.add(tile.getKey() + ": " + changed);
        }
        h.assertTrue(unchanged.isEmpty(), what + ", blocks its ruin changed by tile: " + unchanged);
        for (BlockPos p : kept) {
            h.assertTrue(level.getBlockState(p) == before.get(p), what + ": in or round a locked room, " + p.toShortString() + " is "
                    + before.get(p) + " and was built as " + level.getBlockState(p));
        }
    }

    /** From inside a locked room, out through what can be broken: that stays within its walls. */
    private static void shut(GameTestHelper h, Bunker b, Vault vault, Set<BlockPos> locked, Set<BlockPos> kept, String what) {
        ServerLevel level = h.getLevel();
        BoundingBox walls = BoundingBox.fromCorners(b.at(vault.low()), b.at(vault.high()));
        BlockPos start = b.at(vault.inside());
        Set<BlockPos> room = new HashSet<>(Set.of(start));
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(room);
        while (!todo.isEmpty()) {
            BlockPos p = todo.remove();
            h.assertTrue(walls.isInside(p), what + ": " + vault.name() + " is open at " + p.toShortString());
            for (Direction to : Direction.values()) {
                BlockPos next = p.relative(to);
                if (level.getBlockState(next).getDestroySpeed(level, next) < 0) kept.add(next);
                else if (room.add(next)) todo.add(next);
            }
        }
        locked.addAll(room);
        kept.addAll(room);
    }
}
