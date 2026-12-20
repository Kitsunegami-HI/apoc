package dev.apoc.mobs.bandit;

import dev.apoc.mobs.ApocMobs;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Zero-coupling overhead ceiling-rail detection and connected powered-network graph traversal for rail-bound bosses.
 * Recognizes blocks in {@code #apoc_mobs:ceiling_rails} (e.g. {@code apoc_facility:ceiling_rail}) via standard blockstate
 * property names ({@code broken}, {@code powered}, {@code mount}) without importing {@code apoc-facility}.
 */
public final class CeilingRails {
    /** Blocks a rail-bound boss can hang from and slide beneath. */
    public static final TagKey<Block> RAILS = TagKey.create(Registries.BLOCK, ApocMobs.id("ceiling_rails"));
    /** Optional stand-in block recognized as a ceiling rail during standalone GameTests. */
    private static @Nullable Block testRailBlock;

    private CeilingRails() {}

    /** Sets an additional block treated as a ceiling rail during standalone GameTests; null clears it. */
    public static void setRailBlockForTests(@Nullable Block block) {
        testRailBlock = block;
    }

    /**
     * An intact overhead rail block paired with the standing floor position directly beneath it.
     *
     * @param rail    the ceiling rail block position ({@code feet.y + 2} or {@code feet.y + 3})
     * @param feet    the walkable floor air cell where the mob's feet stand
     * @param powered whether this rail segment is currently powered
     * @param attachY world Y where the overhead trolley clamp meets the rail underside
     */
    public record Node(BlockPos rail, BlockPos feet, boolean powered, float attachY) {}

    /** Connected powered rail component explored via BFS from a starting node. */
    public static final class Graph {
        private final BlockPos startFeet;
        private final List<Node> nodes;
        private final Map<BlockPos, BlockPos> parentByFeet;
        private final Map<BlockPos, Integer> stepsByFeet;

        Graph(BlockPos startFeet, List<Node> nodes, Map<BlockPos, BlockPos> parentByFeet, Map<BlockPos, Integer> stepsByFeet) {
            this.startFeet = startFeet;
            this.nodes = nodes;
            this.parentByFeet = parentByFeet;
            this.stepsByFeet = stepsByFeet;
        }

        public List<Node> nodes() {
            return nodes;
        }

        public boolean containsFeet(BlockPos feet) {
            return stepsByFeet.containsKey(feet);
        }

        public int stepsTo(BlockPos feet) {
            return stepsByFeet.getOrDefault(feet, Integer.MAX_VALUE);
        }

        /** Ordered list of adjacent rail floor cells from after {@code startFeet} up to {@code goalFeet}. */
        public List<BlockPos> pathTo(BlockPos goalFeet) {
            if (!stepsByFeet.containsKey(goalFeet) || goalFeet.equals(startFeet)) return List.of();
            List<BlockPos> path = new ArrayList<>();
            BlockPos cur = goalFeet;
            while (cur != null && !cur.equals(startFeet)) {
                path.add(cur);
                cur = parentByFeet.get(cur);
            }
            Collections.reverse(path);
            return path;
        }
    }

    /** Whether {@code state} is an intact (non-broken) ceiling rail block. */
    public static boolean isIntactRail(BlockState state) {
        if (!state.is(RAILS) && (testRailBlock == null || !state.is(testRailBlock))) return false;
        for (Property<?> p : state.getProperties()) {
            if ("broken".equals(p.getName()) && Boolean.TRUE.equals(state.getValue(p))) return false;
        }
        return true;
    }

    /** Whether {@code state} is an intact, currently powered ceiling rail block. */
    public static boolean isPoweredRail(BlockState state) {
        if (!isIntactRail(state)) return false;
        return !state.hasProperty(BlockStateProperties.POWERED) || state.getValue(BlockStateProperties.POWERED);
    }

    /**
     * Vertical offset within the rail block where the underside flange/drop hanger ends: {@code 0.06} for
     * {@code mount=drop} (4-tall hall drop hanger), {@code 0.82} for {@code flush}/{@code suspended} I-beams.
     */
    public static float visualBottomOffset(BlockState state) {
        for (Property<?> p : state.getProperties()) {
            if ("mount".equals(p.getName())) {
                Object val = state.getValue(p);
                String name = val instanceof StringRepresentable sr ? sr.getSerializedName() : String.valueOf(val);
                return "drop".equals(name) ? 0.06F : 0.82F;
            }
        }
        return 0.82F;
    }

    private static boolean empty(BlockGetter level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /** Resolves an intact rail block at {@code railPos} to its standing floor node ({@code rail - 2} or {@code rail - 3}). */
    public static @Nullable Node standingNode(BlockGetter level, BlockPos railPos) {
        BlockState state = level.getBlockState(railPos);
        if (!isIntactRail(state)) return null;
        if (!empty(level, railPos.below(1)) || !empty(level, railPos.below(2))) return null;
        BlockPos feet;
        if (!empty(level, railPos.below(3))) {
            feet = railPos.below(2);
        } else if (empty(level, railPos.below(3)) && !empty(level, railPos.below(4))) {
            feet = railPos.below(3);
        } else {
            return null;
        }
        return new Node(railPos.immutable(), feet.immutable(), isPoweredRail(state), railPos.getY() + visualBottomOffset(state));
    }

    /** Finds an intact overhead ceiling rail above a standing floor position {@code feet} ({@code +2} or {@code +3}). */
    public static @Nullable Node findOverhead(BlockGetter level, BlockPos feet) {
        if (!empty(level, feet) || !empty(level, feet.above(1)) || empty(level, feet.below())) return null;
        BlockPos rail2 = feet.above(2);
        BlockState state2 = level.getBlockState(rail2);
        if (isIntactRail(state2)) {
            return new Node(rail2.immutable(), feet.immutable(), isPoweredRail(state2), rail2.getY() + visualBottomOffset(state2));
        }
        if (empty(level, rail2)) {
            BlockPos rail3 = feet.above(3);
            BlockState state3 = level.getBlockState(rail3);
            if (isIntactRail(state3)) {
                return new Node(rail3.immutable(), feet.immutable(), isPoweredRail(state3), rail3.getY() + visualBottomOffset(state3));
            }
        }
        return null;
    }

    /**
     * Finds the overhead ceiling rail node for {@code bandit}. Checks {@code blockPosition()} first, then adjacent
     * horizontal columns within {@code 0.45} blocks (across {@code dy ∈ {0, -1, +1}}) so mid-step boundary crossings never
     * flicker off-rail.
     */
    public static @Nullable Node findForBandit(Bandit bandit) {
        BlockGetter level = bandit.level();
        BlockPos base = bandit.blockPosition();
        Node direct = findOverhead(level, base);
        if (direct != null) return direct;

        double bx = bandit.getX(), bz = bandit.getZ();
        Node best = null;
        double bestDistSq = Double.POSITIVE_INFINITY;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                double cx = base.getX() + dx + 0.5;
                double cz = base.getZ() + dz + 0.5;
                double distSq = (cx - bx) * (cx - bx) + (cz - bz) * (cz - bz);
                if (distSq > 0.45 * 0.45 && (dx != 0 || dz != 0)) continue;
                for (int dy : new int[] {0, -1, 1}) {
                    Node candidate = findOverhead(level, base.offset(dx, dy, dz));
                    if (candidate == null) continue;
                    boolean better = best == null
                            || (candidate.powered() && !best.powered())
                            || (candidate.powered() == best.powered() && distSq < bestDistSq);
                    if (better) {
                        best = candidate;
                        bestDistSq = distSq;
                    }
                }
            }
        }
        return best;
    }

    /**
     * Finds the connected powered rail neighbor of {@code pos} in horizontal direction {@code dir}, matching
     * {@code CeilingRailBlock.findNeighborNode} across {@code dy ∈ {0, +1, -1}} doorway transitions.
     */
    private static @Nullable BlockPos findNeighborRail(BlockGetter level, BlockPos pos, Direction dir) {
        BlockPos same = pos.relative(dir);
        // Track running on into a chunk that is not loaded ends there: reading it would load the chunk on the spot.
        if (level instanceof Level loaded && !loaded.isLoaded(same)) return null;
        if (isPoweredRail(level.getBlockState(same))) return same;
        BlockPos up = same.above();
        if (!isIntactRail(level.getBlockState(pos.above()))
                && empty(level, same)
                && isPoweredRail(level.getBlockState(up))) {
            return up;
        }
        BlockPos down = same.below();
        if (!isIntactRail(level.getBlockState(pos.below()))
                && !isIntactRail(level.getBlockState(same))
                && empty(level, pos.below())
                && isPoweredRail(level.getBlockState(down))) {
            return down;
        }
        return null;
    }

    /** Symmetric connected powered rail neighbors reachable by a single 1-block horizontal step (at most ±1 floor step). */
    public static List<Node> poweredNeighbors(BlockGetter level, Node current) {
        if (!current.powered()) return List.of();
        List<Node> out = new ArrayList<>(4);
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos nextRail = findNeighborRail(level, current.rail(), dir);
            if (nextRail == null) continue;
            if (!Objects.equals(findNeighborRail(level, nextRail, dir.getOpposite()), current.rail())) continue;
            Node next = standingNode(level, nextRail);
            if (next == null || !next.powered()) continue;
            int dy = next.feet().getY() - current.feet().getY();
            if (Math.abs(dy) > 1) continue;
            // Ensure vertical headroom when stepping up or down between adjacent cells.
            if (dy == 1 && !empty(level, current.feet().above(2))) continue;
            if (dy == -1 && !empty(level, next.feet().above(2))) continue;
            out.add(next);
        }
        return out;
    }

    /** Explores the connected powered rail component starting from {@code start} up to {@code maxNodes}. */
    public static Graph explore(BlockGetter level, Node start, Predicate<BlockPos> allowedFeet, int maxNodes) {
        List<Node> nodes = new ArrayList<>();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        Map<BlockPos, Integer> steps = new HashMap<>();
        ArrayDeque<Node> queue = new ArrayDeque<>();
        nodes.add(start);
        steps.put(start.feet(), 0);
        queue.add(start);

        while (!queue.isEmpty() && nodes.size() < maxNodes) {
            Node cur = queue.poll();
            int nextSteps = steps.get(cur.feet()) + 1;
            for (Node nb : poweredNeighbors(level, cur)) {
                if (steps.containsKey(nb.feet())) continue;
                if (!allowedFeet.test(nb.feet())) continue;
                steps.put(nb.feet(), nextSteps);
                parent.put(nb.feet(), cur.feet());
                nodes.add(nb);
                queue.add(nb);
                if (nodes.size() >= maxNodes) break;
            }
        }
        return new Graph(start.feet(), nodes, parent, steps);
    }
}
