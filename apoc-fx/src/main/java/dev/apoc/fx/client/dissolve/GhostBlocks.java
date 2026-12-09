package dev.apoc.fx.client.dissolve;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.client.FxClock;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Blocks dissolving: the server has already taken them out of the world (or put others in their place), and what
 * dissolves is a ghost left behind. A group of blocks is one target: a sphere or sweep crosses the whole group and the
 * noise runs on from block to block.
 *
 * <ul>
 *     <li>A ghost is not drawn while its block is still there on this client (the server's change comes a little after
 *     its message): drawn in the same place, it would only darken the block.</li>
 *     <li>Which faces show is worked out each tick against the world as it is now: a face against a solid block shows
 *     only if that block is another ghost (of any group), so faces between groups open up as they dissolve.</li>
 *     <li>Each face is lit by the block it faces (when that one is solid: its own place once the block is gone, or the
 *     brightest neighbour inside a new block), worked out once a tick.</li>
 *     <li>Only ghosts in the view are drawn, only faces turned to the camera, and coarser further away.</li>
 *     <li>All ghosts share {@link #CELL_BUDGET} cells; when a new group needs room, every ghost goes a level coarser
 *     ({@link GhostBudget}); at the coarsest, blocks that do not fit throw a few sparks instead. A block's cost is
 *     read from its cut faces (cut once and kept) before anything else is worked out for it.</li>
 * </ul>
 */
final class GhostBlocks {
    /** Cells all ghosts may hold together: 16 blocks at the finest, about 1000 at the coarsest. */
    static final int CELL_BUDGET = 100_000;
    /** The least a ghost over a new block stands out from it on every side; more further away, where depth is coarser. */
    private static final float MIN_OUTSET = 1 / 64f, MAX_OUTSET = 0.25f;
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final DissolveMesh.Detail[] DETAILS = DissolveMesh.Detail.values();

    private static final List<Group> GROUPS = new ArrayList<>();
    /** Where a ghost stands now, of any group. */
    private static final LongSet LIVE = new LongOpenHashSet();
    private static final BlockPos.MutableBlockPos NEXT = new BlockPos.MutableBlockPos();
    private static final int[] NEIGHBOUR_LIGHT = new int[6];
    private static final boolean[] NEIGHBOUR_SOLID = new boolean[6];
    private static int ghosts, cellsDrawn, cellsLastFrame;

    private GhostBlocks() {}

    static boolean active() {
        return !GROUPS.isEmpty();
    }

    static int ghosts() {
        return ghosts;
    }

    static int cellsLastFrame() {
        return cellsLastFrame;
    }

    static void clear() {
        GROUPS.clear();
        LIVE.clear();
        ghosts = 0;
    }

    /**
     * Starts a group. {@code min}–{@code max} is the extent of the whole group; {@code covering}: new blocks stand where
     * these were, so the ghosts sit just outside them.
     */
    static void start(Level level, BlockPos min, BlockPos max, List<BlockPos> positions, List<BlockState> states, DissolveShape shape,
                      int ticks, int color, boolean covering) {
        if (positions.isEmpty()) return;
        if (shape.kind() == DissolveShape.Kind.POINT) {
            shape = new DissolveShape(shape.kind(), shape.x() - min.getX(), shape.y() - min.getY(), shape.z() - min.getZ(), shape.inward(), shape.rough());
        }
        Dissolve d = new Dissolve(shape, FxClock.tick(), ticks, color);
        d.include(0, 0, 0);
        d.include(max.getX() - min.getX() + 1, max.getY() - min.getY() + 1, max.getZ() - min.getZ() + 1);

        List<Ghost> candidates = new ArrayList<>(positions.size());
        List<int[]> wanted = new ArrayList<>(positions.size());
        for (int i = 0; i < positions.size(); i++) {
            Ghost g = Ghost.of(level, positions.get(i), states.get(i), min);
            if (g == null) {
                Dissolves.puff(positions.get(i), color);
                continue;
            }
            candidates.add(g);
            wanted.add(g.cellsByLevel);
        }
        List<int[]> live = new ArrayList<>(ghosts);
        for (Group group : GROUPS) for (Ghost g : group.ghosts) live.add(g.cellsAndLevel());
        GhostBudget.Plan plan = GhostBudget.plan(CELL_BUDGET, live, wanted, DissolveMesh.Detail.forBlocks(ghosts + candidates.size()).ordinal());
        for (Group group : GROUPS) for (Ghost g : group.ghosts) g.level = Math.max(g.level, plan.level());
        List<Ghost> made = new ArrayList<>(plan.accepted());
        for (int i = 0; i < candidates.size(); i++) {
            Ghost g = candidates.get(i);
            if (i >= plan.accepted()) {
                Dissolves.puff(g.pos, color);
                continue;
            }
            g.level = plan.level();
            made.add(g);
            LIVE.add(g.pos.asLong());
        }
        if (made.isEmpty()) return;
        ghosts += made.size();
        Group group = new Group(d, made, covering);
        group.refresh(level);
        GROUPS.add(group);
    }

    /** Each client tick: ends finished groups, works out faces and light, and throws sparks from the rest. */
    static void tick(long now) {
        boolean ended = GROUPS.removeIf(g -> {
            if (!g.dissolve.gone(now)) return false;
            for (Ghost ghost : g.ghosts) LIVE.remove(ghost.pos.asLong());
            ghosts -= g.ghosts.size();
            return true;
        });
        Level level = Minecraft.getInstance().level;
        for (Group g : GROUPS) {
            if (level != null) g.refresh(level);
            if (g.dissolve.visible(now)) Dissolves.spray(g.dissolve);
        }
        if (GROUPS.isEmpty()) {
            DissolveMesh.clear();
        } else if (ended) {
            // Keep only the cut faces a ghost still uses.
            Set<BakedQuad> used = Collections.newSetFromMap(new IdentityHashMap<>());
            for (Group g : GROUPS) for (Ghost ghost : g.ghosts) for (Ghost.Quad q : ghost.quads) used.add(q.quad());
            DissolveMesh.retain(used);
        }
    }

    /** Draws the ghosts in view into {@code buffers}; positions relative to {@code camera}. */
    static void render(MultiBufferSource buffers, Vec3 camera, Frustum frustum, long frame) {
        cellsLastFrame = cellsDrawn;
        cellsDrawn = 0;
        if (GROUPS.isEmpty()) return;
        double now = FxClock.now();
        long tick = FxClock.tick();
        for (Group g : GROUPS) g.render(buffers, camera, frustum, now, frame, tick);
    }

    /** The level of detail for a ghost {@code distance} blocks away, as for entities: finest within 8 blocks. */
    static int distanceLevel(double distance) {
        return distance < 8 ? 0 : distance < 16 ? 1 : distance < 32 ? 2 : 3;
    }

    /** How far a ghost over a new block stands out, {@code distance} blocks away: enough for the depth there. */
    static float outset(double distance) {
        return (float) Math.clamp(distance * distance * 3e-6, MIN_OUTSET, MAX_OUTSET);
    }

    private static final class Group {
        final Dissolve dissolve;
        final List<Ghost> ghosts;
        final boolean covering;

        Group(Dissolve dissolve, List<Ghost> ghosts, boolean covering) {
            this.dissolve = dissolve;
            this.ghosts = ghosts;
            this.covering = covering;
        }

        /** Once a tick: whether each block is gone yet, which faces show, and their light. */
        void refresh(Level level) {
            for (Ghost g : ghosts) g.refresh(level, covering);
        }

        void render(MultiBufferSource buffers, Vec3 camera, Frustum frustum, double now, long frame, long tick) {
            if (dissolve.gone(now)) return;
            float threshold = dissolve.threshold(now);
            for (Ghost g : ghosts) {
                if (g.blockStillThere || !frustum.isVisible(g.box)) continue;
                float ox = (float) (g.pos.getX() + g.offset.x - camera.x), oy = (float) (g.pos.getY() + g.offset.y - camera.y);
                float oz = (float) (g.pos.getZ() + g.offset.z - camera.z);
                double distance = Math.sqrt((ox + 0.5) * (ox + 0.5) + (oy + 0.5) * (oy + 0.5) + (oz + 0.5) * (oz + 0.5));
                int level = Math.max(g.level, distanceLevel(distance));
                // Further away the depth buffer is coarser: stand further out, or the old and new block fight.
                float scale = covering ? 1 + 2 * outset(distance) : 1;
                for (Ghost.Quad q : g.quads) {
                    if (q.side() >= 0 && (g.visibleSides & 1 << q.side()) == 0) continue;
                    // Turned away from the camera: the render types cull back faces anyway.
                    float fx = ox + grow(q.centerX(), scale), fy = oy + grow(q.centerY(), scale), fz = oz + grow(q.centerZ(), scale);
                    if (fx * q.normalX() + fy * q.normalY() + fz * q.normalZ() > 0) continue;
                    float[] c = DissolveMesh.cells(q.quad(), DETAILS[level]);
                    if (c.length == 0) continue;
                    float[] noise = g.noise(q, level, c);
                    int light = g.light(q.side());
                    VertexConsumer out = null;
                    for (int i = 0, k = 0; i < c.length; i += DissolveMesh.STRIDE, k++) {
                        float value = dissolve.value(g.dx + c[i + 20], g.dy + c[i + 21], g.dz + c[i + 22], noise[k]);
                        if (value <= threshold) continue;
                        if (out == null) out = buffers.getBuffer(q.type());
                        cellsDrawn++;
                        float nx = c[i + 23], ny = c[i + 24], nz = c[i + 25];
                        for (int corner = 0; corner < 4; corner++) {
                            int o = i + corner * 5;
                            out.addVertex(ox + grow(c[o], scale), oy + grow(c[o + 1], scale), oz + grow(c[o + 2], scale), q.tint(),
                                    c[o + 3], c[o + 4], OverlayTexture.NO_OVERLAY, light, nx, ny, nz);
                        }
                        float heat = Dissolve.heat(value, threshold);
                        if (heat <= 0) continue;
                        DissolveGlow.cell(
                                ox + grow(c[i], scale), oy + grow(c[i + 1], scale), oz + grow(c[i + 2], scale),
                                ox + grow(c[i + 5], scale), oy + grow(c[i + 6], scale), oz + grow(c[i + 7], scale),
                                ox + grow(c[i + 10], scale), oy + grow(c[i + 11], scale), oz + grow(c[i + 12], scale),
                                ox + grow(c[i + 15], scale), oy + grow(c[i + 16], scale), oz + grow(c[i + 17], scale),
                                nx, ny, nz, DissolveGlow.argb(dissolve.color, heat));
                        dissolve.sample(camera.x + ox + c[i + 20], camera.y + oy + c[i + 21], camera.z + oz + c[i + 22], nx, ny, nz, frame, tick);
                    }
                }
            }
        }
    }

    /** Scaled about the middle of the block. */
    private static float grow(float x, float scale) {
        return 0.5f + (x - 0.5f) * scale;
    }

    /** One block's ghost: its model's faces, and per tick whether its block is gone yet, which sides show, and light. */
    private static final class Ghost {
        /** A face of the model: its place in the list, render type, tint, side (-1 for none), middle and normal. */
        record Quad(int index, BakedQuad quad, RenderType type, int tint, int side, float centerX, float centerY, float centerZ,
                    float normalX, float normalY, float normalZ) {}

        final BlockPos pos;
        final BlockState state;
        /** The model's offset (grass, flowers, bamboo, dripstone stand off the middle of the block). */
        final Vec3 offset;
        final AABB box;
        final int dx, dy, dz;
        final List<Quad> quads;
        /** Cells at each level, all faces together. */
        final int[] cellsByLevel = new int[GhostBudget.LEVELS];
        /** The level it is cut at, at the least (further away it is cut coarser still). */
        int level;
        /** Noise for each face at each level, worked out when first drawn at that level. */
        private final float[][][] noiseByLevel = new float[GhostBudget.LEVELS][][];
        boolean blockStillThere = true;
        int visibleSides;
        private final int[] lights = new int[7];

        private Ghost(BlockPos pos, BlockState state, Vec3 offset, int dx, int dy, int dz, List<Quad> quads) {
            this.pos = pos;
            this.state = state;
            this.offset = offset;
            this.box = new AABB(pos).move(offset).inflate(0.25);
            this.dx = dx;
            this.dy = dy;
            this.dz = dz;
            this.quads = quads;
            for (int l = 0; l < GhostBudget.LEVELS; l++) {
                for (Quad q : quads) cellsByLevel[l] += DissolveMesh.cells(q.quad(), DETAILS[l]).length / DissolveMesh.STRIDE;
            }
        }

        /** For {@link GhostBudget}: cells at each level, then the level now. */
        int[] cellsAndLevel() {
            int[] out = new int[GhostBudget.LEVELS + 1];
            System.arraycopy(cellsByLevel, 0, out, 0, GhostBudget.LEVELS);
            out[GhostBudget.LEVELS] = level;
            return out;
        }

        /** The ghost of {@code state} at {@code pos}, or null if it has no model to draw (air, fluids, block entities). */
        static @Nullable Ghost of(Level level, BlockPos pos, BlockState state, BlockPos min) {
            Minecraft mc = Minecraft.getInstance();
            BakedModel model = mc.getBlockRenderer().getBlockModel(state);
            long seed = state.getSeed(pos);
            RandomSource random = RandomSource.create(seed);
            List<Quad> quads = new ArrayList<>();
            for (RenderType chunkType : model.getRenderTypes(state, random, ModelData.EMPTY)) {
                RenderType type = RenderTypeHelper.getEntityRenderType(chunkType, false);
                for (int side = 0; side <= DIRECTIONS.length; side++) {
                    Direction dir = side < DIRECTIONS.length ? DIRECTIONS[side] : null;
                    random.setSeed(seed);
                    for (BakedQuad quad : model.getQuads(state, dir, random, ModelData.EMPTY, chunkType)) {
                        float[] c = DissolveMesh.cells(quad, DissolveMesh.Detail.CHUNKY);
                        if (c.length == 0) continue;
                        int tint = quad.isTinted() ? 0xFF000000 | mc.getBlockColors().getColor(state, level, pos, quad.getTintIndex()) : -1;
                        float mx = 0, my = 0, mz = 0;
                        int n = c.length / DissolveMesh.STRIDE;
                        for (int i = 0; i < c.length; i += DissolveMesh.STRIDE) {
                            mx += c[i + 20];
                            my += c[i + 21];
                            mz += c[i + 22];
                        }
                        quads.add(new Quad(quads.size(), quad, type, tint, dir == null ? -1 : dir.ordinal(), mx / n, my / n, mz / n,
                                c[23], c[24], c[25]));
                    }
                }
            }
            if (quads.isEmpty()) return null;
            return new Ghost(pos.immutable(), state, state.getOffset(level, pos), pos.getX() - min.getX(), pos.getY() - min.getY(),
                    pos.getZ() - min.getZ(), quads);
        }

        float[] noise(Quad q, int level, float[] cells) {
            float[][] byQuad = noiseByLevel[level];
            if (byQuad == null) byQuad = noiseByLevel[level] = new float[quads.size()][];
            float[] noise = byQuad[q.index()];
            if (noise == null) {
                noise = new float[cells.length / DissolveMesh.STRIDE];
                for (int i = 0, k = 0; i < cells.length; i += DissolveMesh.STRIDE, k++) {
                    noise[k] = DissolveNoise.at(dx + cells[i + 20], dy + cells[i + 21], dz + cells[i + 22]);
                }
                byQuad[q.index()] = noise;
            }
            return noise;
        }

        /** The light for faces on {@code side} (-1: faces on no side, lit as the block's own place). */
        int light(int side) {
            return lights[side < 0 ? 6 : side];
        }

        /** Once a tick: is the block gone yet on this client, which sides show, and how each is lit. */
        void refresh(Level level, boolean covering) {
            blockStillThere = level.getBlockState(pos) == state;
            visibleSides = 0;
            int block = 0, sky = 0;
            for (Direction dir : DIRECTIONS) {
                NEXT.setWithOffset(pos, dir);
                BlockState next = level.getBlockState(NEXT);
                // Against another ghost the face shows: that block is dissolving too, so it opens up.
                if (LIVE.contains(NEXT.asLong()) || Block.shouldRenderFace(state, level, pos, dir, NEXT)) visibleSides |= 1 << dir.ordinal();
                int light = LevelRenderer.getLightColor(level, NEXT);
                NEIGHBOUR_LIGHT[dir.ordinal()] = light;
                NEIGHBOUR_SOLID[dir.ordinal()] = next.isSolidRender(level, NEXT);
                block = Math.max(block, LightTexture.block(light));
                sky = Math.max(sky, LightTexture.sky(light));
            }
            // Its own place: air once the block is gone; inside the new block (light 0) when replaced, so the brightest
            // neighbour stands in.
            int own = covering ? LightTexture.pack(block, sky) : LevelRenderer.getLightColor(level, pos);
            for (int s = 0; s < 6; s++) lights[s] = NEIGHBOUR_SOLID[s] ? own : NEIGHBOUR_LIGHT[s];
            lights[6] = own;
        }
    }
}
