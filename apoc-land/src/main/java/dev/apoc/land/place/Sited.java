package dev.apoc.land.place;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToIntFunction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/**
 * What the buildings of other structure sets really are, where they stand before a chunk of them is made. What they could be
 * is no use: a neighbour that may reach 48 blocks closes two thirds of the land. So each cell of such a set is sited here just
 * as {@code ChunkGenerator.createStructures} sites it in its chunk, which goes by the seed alone; and kept for good.
 */
public final class Sited {
    /** No structure is built further than this from the chunk it starts in ({@code ChunkGenerator.createReferences}). */
    private static final int REACH = 8;
    /** Buildings look for their place in the chunks beside theirs as well; their middle, whose biome counts, is no further from it than this. */
    private static final int ROUND = 48;
    /** No building shapes the land further round it than this. */
    static final int BANK = 32;

    /**
     * One building.
     *
     * @param bank how far round it the land is made to meet it
     */
    public record Building(ResourceLocation id, ChunkPos start, BoundingBox box, List<BoundingBox> pieces, int bank) {}

    private record Cell(int set, int x, int z) {}

    private final Source source;
    private final List<StructureSet> sets = new ArrayList<>();
    private final Map<Cell, Optional<Building>> known = new ConcurrentHashMap<>();

    /** @param keepOff structure sets, those that are not there left out; each a {@code minecraft:random_spread} */
    public Sited(Source source, List<ResourceLocation> keepOff) {
        this.source = source;
        Registry<StructureSet> all = source.access().registryOrThrow(Registries.STRUCTURE_SET);
        for (ResourceLocation id : keepOff) {
            StructureSet set = all.get(id);
            if (set == null) continue;
            if (!(set.placement() instanceof RandomSpreadStructurePlacement)) throw new IllegalStateException("keep off " + id + ": it is no structure set spread at random");
            sets.add(set);
        }
    }

    /** All that may have a piece within {@code apart} blocks of {@code box}, across. */
    public List<Building> near(BoundingBox box, int apart) {
        List<Building> near = new ArrayList<>();
        int west = SectionPos.blockToSectionCoord(box.minX() - apart) - REACH, east = SectionPos.blockToSectionCoord(box.maxX() + apart) + REACH,
                north = SectionPos.blockToSectionCoord(box.minZ() - apart) - REACH, south = SectionPos.blockToSectionCoord(box.maxZ() + apart) + REACH;
        for (int i = 0; i < sets.size(); i++) {
            int spacing = grid(i).spacing();
            for (int x = Math.floorDiv(west, spacing); x <= Math.floorDiv(east, spacing); x++) for (int z = Math.floorDiv(north, spacing); z <= Math.floorDiv(south, spacing); z++) {
                ChunkPos start = grid(i).getPotentialStructureChunk(source.seed(), x * spacing, z * spacing);
                if (start.x < west || start.x > east || start.z < north || start.z > south) continue;
                of(i, x, z).filter(b -> b.box().intersects(box.minX() - apart, box.minZ() - apart, box.maxX() + apart, box.maxZ() + apart)).ifPresent(near::add);
            }
        }
        return near;
    }

    /** Whether one stands nearer to {@code box}, across, than {@code most}: that says it of each, 8 more than {@link #BANK} at most. */
    boolean nearer(BoundingBox box, ToIntFunction<Building> most) {
        return near(box, BANK + 8).stream().anyMatch(b -> Plan.across(Plan.around(b.box(), most.applyAsInt(b)), box));
    }

    private RandomSpreadStructurePlacement grid(int set) {
        return (RandomSpreadStructurePlacement) sets.get(set).placement();
    }

    /** The building of one cell of a set. */
    public Optional<Building> of(int set, int x, int z) {
        Cell cell = new Cell(set, x, z);
        Optional<Building> its = known.get(cell);
        if (its != null) return its;
        its = site(set, x, z);
        // Two threads may work out the same one: it is the same.
        Optional<Building> first = known.putIfAbsent(cell, its);
        return first == null ? its : first;
    }

    /** What biomes there are where a building tried from {@code chunk} may stand: one of none of them is not tried at all, and most are not. */
    private Set<Holder<Biome>> land(ChunkPos chunk) {
        Set<Holder<Biome>> all = new HashSet<>();
        for (int x = chunk.getMinBlockX() - ROUND; x <= chunk.getMaxBlockX() + ROUND; x += 8) for (int z = chunk.getMinBlockZ() - ROUND; z <= chunk.getMaxBlockZ() + ROUND; z += 8) all.add(source.biome(x, z));
        return all;
    }

    private Optional<Building> site(int set, int x, int z) {
        Heights heights = source.lend();
        try {
            return site(set, x, z, Quick.of(source, heights));
        } finally {
            source.back(heights);
        }
    }

    private Optional<Building> site(int set, int x, int z, ChunkGenerator generator) {
        RandomSpreadStructurePlacement grid = grid(set);
        ChunkPos chunk = grid.getPotentialStructureChunk(source.seed(), x * grid.spacing(), z * grid.spacing());
        if (!grid.applyAdditionalChunkRestrictions(chunk.x, chunk.z, source.seed())) return Optional.empty();
        List<StructureSet.StructureSelectionEntry> left = new ArrayList<>(sets.get(set).structures());
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0));
        random.setLargeFeatureSeed(source.seed(), chunk.x, chunk.z);
        int weight = left.stream().mapToInt(StructureSet.StructureSelectionEntry::weight).sum();
        Set<Holder<Biome>> land = land(chunk);
        while (!left.isEmpty()) {
            // One alone is not drawn for: then nothing goes by the dice any more.
            int roll = left.size() == 1 ? 0 : random.nextInt(weight), i = 0;
            while (i < left.size() - 1 && (roll -= left.get(i).weight()) >= 0) i++;
            StructureSet.StructureSelectionEntry drawn = left.remove(i);
            weight -= drawn.weight();
            Structure structure = drawn.structure().value();
            if (structure.biomes().stream().noneMatch(land::contains)) continue;
            StructureStart start = structure.generate(source.access(), generator, generator.getBiomeSource(), source.noise(), source.templates(), source.seed(), chunk, 0, source.heights(), structure.biomes()::contains);
            if (!start.isValid()) continue;
            List<BoundingBox> pieces = start.getPieces().stream().map(StructurePiece::getBoundingBox).toList();
            BoundingBox box = BoundingBox.encapsulatingBoxes(pieces).orElseThrow();
            return Optional.of(new Building(drawn.structure().unwrapKey().orElseThrow().location(), chunk, box, pieces, box.minX() - start.getBoundingBox().minX()));
        }
        return Optional.empty();
    }
}
