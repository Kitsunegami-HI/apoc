package dev.apoc.land.client.gametest;

import com.mojang.logging.LogUtils;
import dev.apoc.land.ApocLand;
import dev.apoc.land.look.Look;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.slf4j.Logger;

/**
 * How many single things of the land one sees at a time: there are to be stretches with nothing. In each look asked for it stands in 40 places 100 blocks apart, looks
 * for what is told by its first block, and at which of it the eye reaches from there; in a look that lies within another, a wood of old trees, for the god's own and for steps. The log has it, and where each of them is; two of each sort are photographed ({@link LandScenes}).
 */
final class LandCount {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int STANDS = 40, APART = 100, FAR = 80, RINGS = 30;
    /** Cells nearer than this are of one thing: a trunk lies before the stump it broke off. */
    private static final int ONE = 14;
    /** What each is known by. */
    private static final Map<Block, String> KNOWN = new HashMap<>();

    static {
        Map.of("great_roots", "old tree", "great_trunk", "god tree", "shrine_stone_stairs", "steps", "great_log", "lying giant", "boulder", "stones", "jizo", "jizo", "phone_booth", "phone booth").forEach((id, name) ->
                KNOWN.put(BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("apoc_facility", id)), name));
    }

    /** How far off each is looked at for its pictures. */
    private static final Map<String, Integer> OFF = Map.of("old tree", 20, "god tree", 13, "steps", 6, "lying giant", 9, "stones", 7, "jizo", 4, "phone booth", 11);
    private static final int PICTURES = 2;

    private record Thing(String name, BlockPos at, List<BlockPos> cells) {}

    /** What is to be photographed, from where and at what. */
    interface Pictures {
        void take(String name, Vec3 eye, Vec3 look);
    }

    private LandCount() {}

    /** One place in each tick, so that the game lets go of what was made for the last. */
    static void count(ServerLevel level, long seed, String look, BlockPos middle, Pictures pictures, Runnable end) {
        Registry<Look> all = level.registryAccess().registryOrThrow(Look.KEY);
        Look its = all.get(ApocLand.id(look));
        Look.Here here = new Look.Here(level);
        List<BlockPos> from = new ArrayList<>();
        for (int ring = 0; ring < RINGS && from.size() < STANDS; ring++) for (int i = -ring; i <= ring; i++) for (int k = -ring; k <= ring && from.size() < STANDS; k += Math.abs(i) == ring ? 1 : Math.max(1, 2 * ring)) {
            BlockPos at = middle.offset(i * APART, 0, k * APART);
            if (here.at(at.getX(), 100, at.getZ()) == its) from.add(at);
        }
        Map<String, Integer> kinds = new TreeMap<>();
        next(level, seed, look, its, here, from, 0, new int[4], kinds, new HashMap<>(), new HashMap<>(), pictures, end);
    }

    private static void next(ServerLevel level, long seed, String look, Look its, Look.Here here, List<BlockPos> from, int n, int[] seen, Map<String, Integer> kinds, Map<BlockPos, String> known, Map<String, Integer> taken, Pictures pictures, Runnable end) {
        if (n == from.size()) {
            LOG.info("Land scenes {}: {} from {} places {} apart: nothing in {}, one thing in {}, two in {}, more in {}; seen {}", seed, look, n, APART, seen[0], seen[1], seen[2], seen[3], kinds);
            known.forEach((at, name) -> LOG.info("Land scenes {}: {} has {} at {}", seed, look, name, at.toShortString()));
            end.run();
            return;
        }
        BlockPos at = from.get(n);
        long start = System.nanoTime();
        List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(at), FAR >> 4).toList();
        chunks.forEach(c -> level.getChunk(c.x, c.z));
        Vec3 eye = new Vec3(at.getX() + 0.5, LandScenes.ground(level, at.getX(), at.getZ()) + 1.62, at.getZ() + 0.5);
        int count = 0;
        for (Thing thing : things(level, chunks, its.biomes().size() == 0)) {
            if (here.at(thing.at.getX(), thing.at.getY(), thing.at.getZ()) != its) continue;
            known.putIfAbsent(thing.at, thing.name);
            if (thing.at.distToCenterSqr(eye) < 48 * 48 && taken.getOrDefault(thing.name, 0) < PICTURES) {
                Vec3 best = eye(level, thing);
                if (best != null) {
                    String name = look + "-" + thing.name.replace(' ', '_') + taken.merge(thing.name, 1, Integer::sum);
                    LOG.info("Land scenes {}: {} from {} at {}", seed, name, best, middle(thing));
                    pictures.take(name, best, middle(thing));
                }
            }
            // Steps are of a path that goes through the wood, no single thing.
            if (thing.name.equals("steps") || thing.at.distToCenterSqr(eye) > FAR * FAR || !sees(level, eye, thing)) continue;
            count++;
            kinds.merge(thing.name, 1, Integer::sum);
        }
        seen[Math.min(count, 3)]++;
        if (n % 10 == 0) LOG.info(String.format(Locale.ROOT, "Land scenes %d: %s, place %d of %d, %.0f ms", seed, look, n, from.size(), (System.nanoTime() - start) / 1e6));
        level.getServer().tell(new TickTask(level.getServer().getTickCount() + 2, () -> next(level, seed, look, its, here, from, n + 1, seen, kinds, known, taken, pictures, end)));
    }

    private static List<Thing> things(ServerLevel level, List<ChunkPos> chunks, boolean grove) {
        List<Thing> all = new ArrayList<>();
        for (ChunkPos c : chunks) {
            ChunkAccess chunk = level.getChunk(c.x, c.z);
            for (int i = 0; i < chunk.getSectionsCount(); i++) {
                LevelChunkSection section = chunk.getSection(i);
                if (section.hasOnlyAir() || !section.maybeHas(s -> KNOWN.containsKey(s.getBlock()))) continue;
                int low = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
                for (int x = 0; x < 16; x++) for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
                    BlockState state = section.getBlockState(x, y, z);
                    String name = KNOWN.get(state.getBlock());
                    if (name == null || name.equals("god tree") && !state.toString().contains("kind=roped") || !grove && (name.equals("god tree") || name.equals("steps")) || grove && name.equals("old tree")) continue;
                    BlockPos at = c.getBlockAt(x, low + y, z);
                    Thing its = all.stream().filter(t -> (t.name.equals(name) || !name.equals("jizo") && !t.name.equals("jizo")) && t.at.closerThan(at, ONE)).findFirst().orElse(null);
                    if (its == null) all.add(its = new Thing(name, at, new ArrayList<>()));
                    its.cells.add(at);
                }
            }
        }
        return all;
    }

    private static Vec3 middle(Thing thing) {
        Vec3 sum = Vec3.ZERO;
        for (BlockPos cell : thing.cells) sum = sum.add(cell.getCenter());
        return sum.scale(1.0 / thing.cells.size()).add(0, thing.name.equals("old tree") ? 7 : 0, 0);
    }

    /** Where one stands to see the most of it; null if it is hidden all round. */
    private static @Nullable Vec3 eye(ServerLevel level, Thing thing) {
        Vec3 middle = middle(thing), best = null;
        int most = 6;
        for (int i = 0; i < 24; i++) {
            int x = (int) (middle.x + Math.cos(i * Math.PI / 12) * OFF.get(thing.name)), z = (int) (middle.z + Math.sin(i * Math.PI / 12) * OFF.get(thing.name));
            Vec3 eye = new Vec3(x + 0.5, LandScenes.ground(level, x, z) + 1.62, z + 0.5);
            int seen = 0;
            for (int k = 0; k < 24; k++) {
                Vec3 cell = thing.cells.get(k * thing.cells.size() / 24).getCenter();
                HitResult hit = level.clip(new ClipContext(eye, cell, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
                if (hit.getType() == HitResult.Type.MISS || hit.getLocation().closerThan(cell, 2)) seen++;
            }
            if (!level.isEmptyBlock(BlockPos.containing(eye)) || seen <= most) continue;
            most = seen;
            best = eye;
        }
        return best;
    }

    /** Whether the eye reaches any of a dozen cells of it, or of the trunk over its roots. */
    private static boolean sees(ServerLevel level, Vec3 eye, Thing thing) {
        for (int i = 0; i < 12; i++) {
            BlockPos cell = thing.cells.get(i * thing.cells.size() / 12);
            for (int up = 0; up <= (thing.name.equals("old tree") ? 12 : 0); up += 4) {
                HitResult hit = level.clip(new ClipContext(eye, cell.above(up).getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
                if (hit.getType() == HitResult.Type.MISS || hit.getLocation().closerThan(cell.above(up).getCenter(), 2.5)) return true;
            }
        }
        return false;
    }
}
