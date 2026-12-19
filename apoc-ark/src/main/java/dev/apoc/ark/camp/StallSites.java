package dev.apoc.ark.camp;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.chart.ChartStructures;
import dev.apoc.ark.landing.LandingArea;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.lib.service.SafehouseQuery;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Where the stall may stand ({@link Stalls}). A site is its template's footprint, turned one of the four ways, and a
 * block all round it, its pad: the customers' side and the room the truck's rear doors swing out into are in that ring
 * whichever way it is turned. A site will do when:
 * <ol>
 *   <li>its pad, and the ground sloped round it, is inside the landing area and the world border;</li>
 *   <li>its middle is {@code [ark] stallDistance} at least from the anchor (where the camp is) and from every safehouse,
 *   measured flat: those that are on ({@link SafehouseQuery}), and the safehouse buildings the chart has noted, which
 *   are the structures in {@code #apoc_ark:far_from_stall};</li>
 *   <li>no structure's bounding box comes within {@value #STRUCTURE_GAP} blocks of its pad, along x and along z; those
 *   underground ({@code #apoc_ark:not_charted}) do not count;</li>
 *   <li>its pad and the ring round that are dry ground: no water, no lava;</li>
 *   <li>the ground under its pad rises and falls by {@value #STEP} blocks at most;</li>
 *   <li>no tree stands on its pad.</li>
 * </ol>
 * The first three are looked at with nothing loaded ({@link #far}); the rest read the ground, whose chunks must be
 * loaded ({@link #ground}). Where a landing area has no such place the last two are eased ({@link Rules#eased}): up to
 * {@value #STEP_EASED} blocks, and trees are cut down.
 */
public final class StallSites {
    /** How near the stall's pad may come to a structure's bounding box, in blocks. */
    public static final int STRUCTURE_GAP = 32;
    /** How far out the ground round the pad is sloped to it. */
    static final int SLOPE = 3;
    /** How much the ground under the pad may rise and fall, and how much if a landing area has no better. */
    static final int STEP = 2, STEP_EASED = 4;
    /** The structures the stall keeps {@code stallDistance} from, as from a safehouse that is on: the safehouses. */
    public static final TagKey<Structure> FAR_FROM_STALL = TagKey.create(Registries.STRUCTURE, ApocArk.id("far_from_stall"));

    private StallSites() {}

    /**
     * What a site must have.
     *
     * @param distance how far its middle keeps from the anchor and from safehouses
     * @param eased    whether steeper ground and trees will do
     */
    public record Rules(int distance, boolean eased) {}

    /**
     * A place for the stall: its template placed from {@code origin}, turned {@code rotation}, fills {@code box}; its
     * {@code pad} is the ground under that and a block round it, one layer, under the template's bottom layer.
     */
    public record Site(BlockPos origin, Rotation rotation, BoundingBox box, BoundingBox pad) {
        public Site {
            origin = origin.immutable();
        }

        public StructurePlaceSettings settings() {
            return new StructurePlaceSettings().setRotation(rotation);
        }

        public int centerX() {
            return (pad.minX() + pad.maxX()) / 2;
        }

        public int centerZ() {
            return (pad.minZ() + pad.maxZ()) / 2;
        }

        /** The same site with the template's bottom layer at {@code y}, its pad under it. */
        public Site at(int y) {
            int dy = y - box.minY();
            return new Site(origin.above(dy), rotation, box.moved(0, dy, 0), pad.moved(0, dy, 0));
        }

        /** The chunks its pad, and the ground round it as far as a structure counts, reach into. */
        public List<ChunkPos> chunks() {
            int reach = Math.max(STRUCTURE_GAP, SLOPE + 1);
            return ChunkPos.rangeClosed(new ChunkPos(new BlockPos(pad.minX() - reach, 0, pad.minZ() - reach)),
                    new ChunkPos(new BlockPos(pad.maxX() + reach, 0, pad.maxZ() + reach))).toList();
        }
    }

    /** The site of {@code template} turned {@code rotation}, its footprint's middle at {@code x, z}, its bottom layer at {@code y}. */
    public static Site site(StructureTemplate template, int x, int y, int z, Rotation rotation) {
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation);
        BoundingBox from = template.getBoundingBox(settings, BlockPos.ZERO);
        BlockPos origin = new BlockPos(x - from.getXSpan() / 2 - from.minX(), y - from.minY(), z - from.getZSpan() / 2 - from.minZ());
        BoundingBox box = template.getBoundingBox(settings, origin);
        BoundingBox pad = new BoundingBox(box.minX() - 1, box.minY() - 1, box.minZ() - 1, box.maxX() + 1, box.minY() - 1, box.maxZ() + 1);
        return new Site(origin, rotation, box, pad);
    }

    /** Why {@code site} will not do, by where it is (nothing needs to be loaded): empty if it may. */
    public static Optional<String> far(ServerLevel level, LandingArea area, Site site, Rules rules) {
        BoundingBox pad = site.pad();
        int out = SLOPE;
        WorldBorder border = level.getWorldBorder();
        if (!area.contains(pad.minX() - out, pad.minZ() - out) || !area.contains(pad.maxX() + out, pad.maxZ() + out)
                || !border.isWithinBounds(pad.minX() - out, pad.minZ() - out) || !border.isWithinBounds(pad.maxX() + out, pad.maxZ() + out)) {
            return Optional.of("outside");
        }
        long d = rules.distance(), far = d * d;
        if (flat(site, area.centerX(), area.centerZ()) < far) return Optional.of("anchor");
        for (SafehouseQuery.Safehouse s : Safehouses.query().active(level)) {
            if (flat(site, s.generator().getX(), s.generator().getZ()) < far) return Optional.of("safehouse");
        }
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (ChartStructures.Mark m : ChartStructures.of(level).near(site.centerX(), site.centerZ(), rules.distance())) {
            boolean safehouse = registry.getHolder(ResourceKey.create(Registries.STRUCTURE, m.structure())).map(h -> h.is(FAR_FROM_STALL)).orElse(false);
            if (safehouse && flat(site, m.x(), m.z()) < far) return Optional.of("safehouse");
        }
        return Optional.empty();
    }

    static long flat(Site site, int x, int z) {
        long dx = site.centerX() - x, dz = site.centerZ() - z;
        return dx * dx + dz * dz;
    }

    /** Result of inspecting loaded chunks round a site: rejection reason (if any) and the pad's median ground floor. */
    record GroundCheck(Optional<String> reason, int medianFloor) {}

    /** Why {@code site}'s ground will not do: the chunks round it ({@link Site#chunks}) must be loaded. Empty if it will. */
    public static Optional<String> ground(ServerLevel level, Site site, Rules rules) {
        return checkGround(level, site, rules.eased() ? STEP_EASED : STEP, rules.eased()).reason();
    }

    /** Checks structures, dry ground, trees, and slope (at most {@code maxStep}); shares logic with {@link SniperNestSites}. */
    static GroundCheck checkGround(ServerLevel level, Site site, int maxStep, boolean eased) {
        BoundingBox pad = site.pad();
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        BoundingBox near = new BoundingBox(pad.minX() - STRUCTURE_GAP, level.getMinBuildHeight(), pad.minZ() - STRUCTURE_GAP,
                pad.maxX() + STRUCTURE_GAP, level.getMaxBuildHeight(), pad.maxZ() + STRUCTURE_GAP);
        for (ChunkPos c : ChunkPos.rangeClosed(new ChunkPos(new BlockPos(near.minX(), 0, near.minZ())), new ChunkPos(new BlockPos(near.maxX(), 0, near.maxZ()))).toList()) {
            for (StructureStart start : level.structureManager().startsForStructure(c, s -> !registry.wrapAsHolder(s).is(ChartStructures.NOT_CHARTED))) {
                BoundingBox b = start.getBoundingBox();
                if (b.maxX() >= near.minX() && b.minX() <= near.maxX() && b.maxZ() >= near.minZ() && b.minZ() <= near.maxZ()) {
                    return new GroundCheck(Optional.of("structure"), 0);
                }
            }
        }
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        int[] floors = new int[pad.getXSpan() * pad.getZSpan()];
        int fi = 0;
        for (int x = pad.minX() - 1; x <= pad.maxX() + 1; x++) {
            for (int z = pad.minZ() - 1; z <= pad.maxZ() + 1; z++) {
                CampGround.Ground ground = CampGround.ground(level, x, z);
                if (ground.wet()) return new GroundCheck(Optional.of("water"), 0);
                if (x < pad.minX() || x > pad.maxX() || z < pad.minZ() || z > pad.maxZ()) continue;
                int floor = ground.floor();
                floors[fi++] = floor;
                low = Math.min(low, ground.y());
                high = Math.max(high, ground.y());
                if (!eased) {
                    for (int y = ground.y() + 1; y <= ground.y() + site.box().getYSpan() + 2; y++) {
                        if (level.getBlockState(new BlockPos(x, y, z)).is(BlockTags.LOGS)) return new GroundCheck(Optional.of("trees"), 0);
                    }
                }
            }
        }
        java.util.Arrays.sort(floors);
        int median = floors[floors.length / 2];
        return new GroundCheck(high - low > maxStep ? Optional.of("steep") : Optional.empty(), median);
    }
}
