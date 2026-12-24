package dev.apoc.land.look;

import dev.apoc.land.ApocLand;
import dev.apoc.land.place.Contour;
import dev.apoc.land.place.Fan;
import dev.apoc.land.place.Place;
import dev.apoc.land.place.PlaceStructure;
import dev.apoc.land.place.Plan;
import dev.apoc.land.place.Sited;
import dev.apoc.land.place.Track;
import dev.apoc.land.place.TrackPiece;
import dev.apoc.lib.service.TownQuery;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * What is built on and round a chunk's land, or will be: no tree is to stand in it or to reach into its rooms. The world's
 * structures are known before any of them is there, and so are the towns and the places of the wild ({@link Plan}); anything
 * else is seen once it stands.
 */
final class Built {
    /** What nature has on top of the land. A column with anything else on top has something built on it. */
    static final TagKey<Block> NATURAL = TagKey.create(Registries.BLOCK, ApocLand.id("natural"));
    /** Structures that change the land round them once it is there; and those crowns may go over, besides the places that say so themselves. */
    private static final TagKey<Structure> SHAPING = TagKey.create(Registries.STRUCTURE, ApocLand.id("shaping")), UNDER_TREES = TagKey.create(Registries.STRUCTURE, ApocLand.id("under_trees"));
    /** How far beyond a place what one is to see of it is kept free, in blocks. */
    private static final int SEEN = 64;

    private record Piece(BoundingBox box, boolean underTrees) {}

    private final WorldGenLevel level;
    private final List<Piece> pieces = new ArrayList<>();
    /** Where nobody can tell how high the land is but by looking: in buildings of others, and as far round them as they shape it. */
    private final List<BoundingBox> shaped = new ArrayList<>();
    /** The places of the wild near enough to reach in or to be seen from here. */
    private final List<Contour> places = new ArrayList<>();
    private final List<Fan> views = new ArrayList<>();
    private final Map<ChunkPos, Boolean> towns = new HashMap<>(), roads = new HashMap<>();

    Built(WorldGenLevel level, ChunkPos chunk) {
        this.level = level;
        if (!(level instanceof WorldGenRegion region)) return;
        ChunkPos.rangeClosed(chunk, 1).filter(c -> region.hasChunk(c.x, c.z)).forEach(c -> region.getChunk(c.x, c.z, ChunkStatus.STRUCTURE_REFERENCES).getAllReferences().forEach((structure, starts) -> {
            for (long from : starts) look(region, c, structure, new ChunkPos(from));
        }));
        for (Plan.Placed placed : Plan.of(level.getLevel()).near(across(chunk), SEEN)) {
            places.add(placed.contour());
            views.addAll(placed.views());
        }
    }

    private static BoundingBox across(ChunkPos chunk) {
        return new BoundingBox(chunk.getMinBlockX(), 0, chunk.getMinBlockZ(), chunk.getMaxBlockX(), 0, chunk.getMaxBlockZ());
    }

    /** At a structure that begins in {@code from} and reaches into {@code chunk}. */
    private void look(WorldGenRegion region, ChunkPos chunk, Structure structure, ChunkPos from) {
        boolean surface = structure.step() == GenerationStep.Decoration.SURFACE_STRUCTURES, ours = structure instanceof PlaceStructure;
        Holder<Structure> its = region.registryAccess().registryOrThrow(Registries.STRUCTURE).wrapAsHolder(structure);
        BoundingBox here = across(chunk);
        boolean under = its.is(UNDER_TREES) || structure instanceof PlaceStructure s && Plan.of(level.getLevel()).trees(s.place()) == Place.Trees.UNDER;
        if (!region.hasChunk(from.x, from.z)) {
            // It is seen once it stands; until then its box is told by the plan, or nothing is known of all the chunk.
            if (!surface || ours) return;
            List<Sited.Building> sited = Plan.of(level.getLevel()).sited().near(here, 0).stream().filter(b -> b.start().equals(from)).toList();
            if (sited.isEmpty()) shape(here);
            for (Sited.Building b : sited) (its.is(SHAPING) ? List.of(b.box().inflatedBy(b.bank())) : b.pieces()).forEach(this::shape);
            return;
        }
        StructureStart start = region.getChunk(from.x, from.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure);
        if (start == null || !start.isValid()) return;
        for (StructurePiece piece : start.getPieces()) {
            BoundingBox box = piece.getBoundingBox();
            // The game's mines lie open where a slope cuts into them. The ways of a place go by their own middle line.
            if (!surface) {
                if (box.intersects(here.minX(), here.minZ(), here.maxX(), here.maxZ())) shaped.add(box);
            } else if (!(piece instanceof TrackPiece)) {
                Piece one = new Piece(box, under);
                if (!pieces.contains(one)) pieces.add(one);
                // What the game fits to a building it has done before it keeps the heights.
                if (!ours && !its.is(SHAPING)) shape(box);
            }
        }
        if (surface && !ours && its.is(SHAPING)) shape(start.getBoundingBox());
    }

    /** All of a column there, however high. */
    private void shape(BoundingBox box) {
        shaped.add(new BoundingBox(box.minX(), level.getMinBuildHeight(), box.minZ(), box.maxX(), level.getMaxBuildHeight(), box.maxZ()));
    }

    boolean town(ChunkPos chunk) {
        return towns.computeIfAbsent(chunk, c -> TownQuery.get().isTown(level.getLevel(), c));
    }

    /** Whether a highway runs through there. */
    boolean road(ChunkPos chunk) {
        return roads.computeIfAbsent(chunk, c -> TownQuery.get().isRoad(level.getLevel().getChunkSource().getGenerator(), c));
    }

    /** Whether a building that is not of our own plan, or a mine, may have changed how high the land is there, which was {@code y} high. */
    boolean shaped(int x, int y, int z) {
        for (BoundingBox box : shaped) if (x >= box.minX() && x <= box.maxX() && z >= box.minZ() && z <= box.maxZ() && y >= box.minY() - 1 && y <= box.maxY() + 1) return true;
        return false;
    }

    List<Contour> places() {
        return places;
    }

    /** Whether the chunk is made already, and all that grows in it. */
    boolean made(ChunkPos chunk) {
        return level.getChunk(chunk.x, chunk.z).getPersistedStatus().isOrAfter(ChunkStatus.FEATURES);
    }

    /** Whether {@code at} is within a structure, yard and all. */
    boolean holds(BlockPos at) {
        for (Piece piece : pieces) if (piece.box.isInside(at)) return true;
        return false;
    }

    /** Whether a way of a place lies there, or did before it was worn away. */
    boolean trodden(int x, int z) {
        for (Contour place : places) if (place.near(x, z, 0)) return true;
        return false;
    }

    /** Whether nothing may grow there that one does not see over: beside such a way. */
    boolean seen(int x, int z) {
        for (Contour place : places) if (place.seen(x, z)) return true;
        return false;
    }

    /** Whether a stair of such a way is the top of the land there. */
    boolean stair(int x, int z) {
        for (Contour place : places) if (place.stair(x, z) != null) return true;
        return false;
    }

    /** Whether nothing of a tree may be there: in a building whose roofs its crown goes over, or where one walks on a way. */
    boolean shut(BlockPos at) {
        for (Contour place : places) if (place.blocks(at.getX(), at.getY(), at.getZ())) return true;
        return holds(at);
    }

    /** Whether there is room for that by all that is known before anything is built: no building, no way of a place, no town, no highway. */
    boolean open(BlockPos foot, int high, int reach) {
        // On a slope its ground goes down from there.
        BoundingBox its = round(foot.below(reach), high + reach, reach);
        for (Piece piece : pieces) if (piece.box.intersects(its)) return false;
        for (BoundingBox box : shaped) if (box.intersects(its)) return false;
        for (Contour place : places) if (place.near(foot.getX(), foot.getZ(), 1.5 + reach)) return false;
        for (int x = its.minX() >> 4; x <= its.maxX() >> 4; x++) for (int z = its.minZ() >> 4; z <= its.maxZ() >> 4; z++)
            if (town(new ChunkPos(x, z)) || road(new ChunkPos(x, z))) return false;
        return true;
    }

    /** Some columns. */
    interface Columns {
        boolean has(int x, int z);
    }

    /**
     * Whether there is no room for something {@code high} blocks high at {@code foot} that reaches so far each way.
     *
     * @param crown whether it reaches out only high up: over the ways of a place, and over those that stand under trees, that may be
     * @param wild  where no building stands, whatever there is
     */
    boolean near(BlockPos foot, int high, int reach, boolean crown, Columns wild) {
        BoundingBox its = round(foot, high, reach), stem = round(foot, high, 1);
        for (Piece piece : pieces) if (piece.box.intersects(crown && piece.underTrees ? stem : its)) return true;
        for (Contour place : places) if (place.near(foot.getX(), foot.getZ(), crown ? 1.5 : 1.5 + reach)) return true;
        for (int x = its.minX() >> 4; x <= its.maxX() >> 4; x++) for (int z = its.minZ() >> 4; z <= its.maxZ() >> 4; z++)
            if (town(new ChunkPos(x, z))) return true;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = its.minX(); x <= its.maxX(); x++) for (int z = its.minZ(); z <= its.maxZ(); z++)
            if (!level.getBlockState(at.set(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z)).is(NATURAL) && !(crown && under(x, z)) && !wild.has(x, z)) return true;
        return false;
    }

    private static BoundingBox round(BlockPos foot, int high, int reach) {
        return new BoundingBox(foot.getX() - reach, foot.getY(), foot.getZ() - reach, foot.getX() + reach, foot.getY() + high, foot.getZ() + reach);
    }

    /** Whether what stands there is such that crowns go over it. */
    private boolean under(int x, int z) {
        for (Piece piece : pieces) if (piece.underTrees && piece.box.intersects(x, z, x, z)) return true;
        for (Contour place : places) if (place.near(x, z, Track.SHOULDER)) return true;
        return false;
    }

    /** Whether something {@code high} blocks high on that ground would hide what one is to see of a place: what stays below the line of sight does not. */
    boolean hides(BlockPos foot, int high, int reach) {
        for (Fan view : views) for (int x = foot.getX() - reach; x <= foot.getX() + reach; x++) for (int z = foot.getZ() - reach; z <= foot.getZ() + reach; z++)
            // Beside the view it is no number, and nothing is higher than that.
            if (foot.getY() + high > view.line(x, z, SEEN)) return true;
        return false;
    }
}
