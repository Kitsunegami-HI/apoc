package dev.apoc.fx.client.dissolve;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.fx.DissolveShape;
import dev.apoc.fx.client.FxClock;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.RenderTypeHelper;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Blocks dissolving: the server has already taken them out of the world (or put others in their place), and what
 * dissolves is a ghost left behind. A group of blocks is one target: a sphere or sweep crosses the whole group and the
 * noise runs on from block to block.
 *
 * <p>How fine the ghosts are cut follows how many are dissolving on this client at once (not how many one call sent):
 * a wave that sends many small groups would otherwise cut each at full detail. All ghosts together hold at most
 * {@link #CELL_BUDGET} cells; a block that does not fit even at the coarsest is not drawn (it is gone at once) and
 * throws a few sparks where it was, so the wave still reads as one.
 */
final class GhostBlocks {
    /** Cells all ghosts may hold together: 16 blocks at the finest, about 260 coarse or 1000 chunky ones. */
    static final int CELL_BUDGET = 100_000;
    /** How far a ghost over a new block stands out from it on every side, so the two do not fight over depth. */
    private static final float OUTSET = 1 / 64f;

    private static final List<Group> GROUPS = new ArrayList<>();
    private static int liveCells, ghosts, cellsDrawn, cellsLastFrame;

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
        liveCells = 0;
        ghosts = 0;
    }

    /**
     * Starts a group. {@code min}–{@code max} is the extent of the whole group, which may come in several parts;
     * {@code covering}: new blocks stand where these were, so the ghosts sit just outside them.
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
        LongSet group = new LongOpenHashSet(positions.size());
        for (BlockPos p : positions) group.add(p.asLong());
        DissolveMesh.Detail detail = DissolveMesh.Detail.forBlocks(ghosts + positions.size());
        List<Ghost> made = new ArrayList<>(positions.size());
        for (int i = 0; i < positions.size(); i++) {
            Ghost ghost = null;
            // Coarser when this detail does not fit; not at all when even the coarsest does not.
            for (DissolveMesh.Detail k = detail; ghost == null; k = k.coarser()) {
                Ghost g = Ghost.of(level, positions.get(i), states.get(i), min, group, k);
                if (g == null) break;
                if (g.cells <= CELL_BUDGET - liveCells) ghost = g;
                else if (k == DissolveMesh.Detail.CHUNKY) break;
            }
            if (ghost == null) {
                Dissolves.puff(positions.get(i), color);
                continue;
            }
            liveCells += ghost.cells;
            made.add(ghost);
        }
        if (made.isEmpty()) return;
        ghosts += made.size();
        GROUPS.add(new Group(d, made, covering));
    }

    /** Called each client tick: ends finished groups and throws sparks from the rest. */
    static void tick(long now) {
        GROUPS.removeIf(g -> {
            if (!g.dissolve.gone(now)) return false;
            for (Ghost ghost : g.ghosts) liveCells -= ghost.cells;
            ghosts -= g.ghosts.size();
            return true;
        });
        for (Group g : GROUPS) {
            if (g.dissolve.visible(now)) Dissolves.spray(g.dissolve);
        }
        if (GROUPS.isEmpty()) DissolveMesh.clear();
    }

    /** Draws every ghost into {@code buffers}; positions relative to {@code camera}. */
    static void render(MultiBufferSource buffers, Vec3 camera, long frame) {
        cellsLastFrame = cellsDrawn;
        cellsDrawn = 0;
        if (GROUPS.isEmpty()) return;
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        float now = FxClock.now();
        DissolveCapture.Glow glow = new DissolveCapture.Glow(camera.x, camera.y, camera.z, frame, FxClock.tick());
        for (Group g : GROUPS) g.render(level, buffers, camera, now, glow);
    }

    private record Group(Dissolve dissolve, List<Ghost> ghosts, boolean covering) {
        void render(Level level, MultiBufferSource buffers, Vec3 camera, float now, DissolveCapture.Glow glow) {
            if (dissolve.gone(now)) return;
            float threshold = dissolve.threshold(now);
            float scale = covering ? 1 + 2 * OUTSET : 1;
            for (Ghost ghost : ghosts) {
                int light = covering ? outerLight(level, ghost.pos) : LevelRenderer.getLightColor(level, ghost.pos);
                float ox = (float) (ghost.pos.getX() - camera.x), oy = (float) (ghost.pos.getY() - camera.y), oz = (float) (ghost.pos.getZ() - camera.z);
                for (Face face : ghost.faces) {
                    VertexConsumer out = null;
                    float[] c = face.cells;
                    for (int i = 0, k = 0; i < c.length; i += DissolveMesh.STRIDE, k++) {
                        float value = dissolve.value(ghost.dx + c[i + 20], ghost.dy + c[i + 21], ghost.dz + c[i + 22], face.noise[k]);
                        if (value <= threshold) continue;
                        if (out == null) out = buffers.getBuffer(face.type);
                        cellsDrawn++;
                        float nx = c[i + 23], ny = c[i + 24], nz = c[i + 25];
                        for (int corner = 0; corner < 4; corner++) {
                            int o = i + corner * 5;
                            out.addVertex(ox + grow(c[o], scale), oy + grow(c[o + 1], scale), oz + grow(c[o + 2], scale), face.tint,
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
                        dissolve.sample(ghost.pos.getX() + c[i + 20], ghost.pos.getY() + c[i + 21], ghost.pos.getZ() + c[i + 22], nx, ny, nz,
                                glow.frame(), glow.tick());
                    }
                }
            }
        }
    }

    /** Scaled about the middle of the block. */
    private static float grow(float x, float scale) {
        return 0.5f + (x - 0.5f) * scale;
    }

    /**
     * The brightest block and sky light of the six neighbours: inside a solid block (the new one) light is 0, which
     * would draw the ghost black.
     */
    private static int outerLight(Level level, BlockPos pos) {
        int block = 0, sky = 0;
        for (Direction d : Direction.values()) {
            int light = LevelRenderer.getLightColor(level, pos.relative(d));
            block = Math.max(block, LightTexture.block(light));
            sky = Math.max(sky, LightTexture.sky(light));
        }
        return LightTexture.pack(block, sky);
    }

    /** One textured face of a ghost: its cells, their noise, its render type and tint. */
    private record Face(RenderType type, float[] cells, float[] noise, int tint) {}

    private record Ghost(BlockPos pos, int dx, int dy, int dz, List<Face> faces, int cells) {
        /**
         * The ghost of {@code state} at {@code pos}, or null if it has no model to draw (air, fluids, block entities).
         * Faces against a solid neighbour outside the group are left out, as the world leaves them out.
         */
        static @Nullable Ghost of(Level level, BlockPos pos, BlockState state, BlockPos min, LongSet group, DissolveMesh.Detail detail) {
            Minecraft mc = Minecraft.getInstance();
            BakedModel model = mc.getBlockRenderer().getBlockModel(state);
            long seed = state.getSeed(pos);
            RandomSource random = RandomSource.create(seed);
            int dx = pos.getX() - min.getX(), dy = pos.getY() - min.getY(), dz = pos.getZ() - min.getZ();
            List<Face> faces = new ArrayList<>();
            int cells = 0;
            for (RenderType chunkType : model.getRenderTypes(state, random, ModelData.EMPTY)) {
                RenderType type = RenderTypeHelper.getEntityRenderType(chunkType, false);
                for (int side = 0; side <= 6; side++) {
                    Direction dir = side < 6 ? Direction.values()[side] : null;
                    if (dir != null && hidden(level, pos, state, dir, group)) continue;
                    random.setSeed(seed);
                    for (BakedQuad quad : model.getQuads(state, dir, random, ModelData.EMPTY, chunkType)) {
                        float[] c = DissolveMesh.cells(quad, detail);
                        if (c.length == 0) continue;
                        float[] noise = new float[c.length / DissolveMesh.STRIDE];
                        for (int i = 0, k = 0; i < c.length; i += DissolveMesh.STRIDE, k++) {
                            noise[k] = DissolveNoise.at(dx + c[i + 20], dy + c[i + 21], dz + c[i + 22]);
                        }
                        int tint = quad.isTinted() ? 0xFF000000 | mc.getBlockColors().getColor(state, level, pos, quad.getTintIndex()) : -1;
                        faces.add(new Face(type, c, noise, tint));
                        cells += noise.length;
                    }
                }
            }
            return faces.isEmpty() ? null : new Ghost(pos.immutable(), dx, dy, dz, faces, cells);
        }

        private static boolean hidden(Level level, BlockPos pos, BlockState state, Direction dir, LongSet group) {
            BlockPos next = pos.relative(dir);
            if (group.contains(next.asLong())) return false;
            return !Block.shouldRenderFace(state, level, pos, dir, next);
        }
    }
}
