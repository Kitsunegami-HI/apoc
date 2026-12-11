package dev.apoc.fx.client.light;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.TextureUtil;
import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * Which lamps light each block round the camera, and how much: worked out as vanilla spreads their light, so that it goes
 * round corners and through no wall. Kept in a texture, of each block the two lamps that light it most (which, how much),
 * and only worked out again where something has changed.
 */
final class LightField {
    static final int SIDE = 96, HEIGHT = 48, MOST = 64;
    /** Ticks between looks for lamps; and how many lamps' light is spread in a tick. */
    private static final int LOOK = 10, SPREAD = 3;
    /** A lamp's light reaches fifteen blocks each way. */
    private static final int FAR = 15, SPAN = 2 * FAR + 1;

    /** A lamp, and the blocks it lights: of each, where in the cube round the lamp it is, and how much. */
    static final class Lamp {
        final BlockPos at;
        final LocalLight light;
        final long seed;
        private int[] cells;

        Lamp(BlockPos at, LocalLight light) {
            this.at = at;
            this.light = light;
            seed = Flicker.seed(at);
        }
    }

    private List<Lamp> lamps = List.of();
    private int x, y, z;
    private long ticked = Long.MIN_VALUE, looked = Long.MIN_VALUE;
    private int next;
    private ByteBuffer bytes;
    private boolean placed, stale;
    private int texture = -1;

    /** The lamps there are, the nearest first as of late; their places in the list are what the texture calls them. */
    List<Lamp> lamps() {
        return lamps;
    }

    Vec3 origin() {
        return new Vec3(x, y, z);
    }

    void clear() {
        lamps = List.of();
        placed = false;
        ticked = looked = Long.MIN_VALUE;
    }

    /** Before a frame. */
    void update(ClientLevel level, Vec3 eye) {
        long now = level.getGameTime();
        if (now == ticked) return;
        ticked = now;
        boolean changed = place(BlockPos.containing(eye));
        if (changed || now - looked >= LOOK || now < looked) {
            looked = now;
            changed |= look(level, eye);
        }
        int left = SPREAD;
        for (Lamp lamp : lamps) {
            if (lamp.cells != null || left-- <= 0) continue;
            lamp.cells = spread(level, lamp.at, lamp.light.reach());
            changed = true;
        }
        if (!lamps.isEmpty() && left > 0) { // something may have been built in the way of one, or torn down
            Lamp lamp = lamps.get(Math.floorMod(next++, lamps.size()));
            int[] cells = spread(level, lamp.at, lamp.light.reach());
            if (!Arrays.equals(cells, lamp.cells)) {
                lamp.cells = cells;
                changed = true;
            }
        }
        if (changed && !lamps.isEmpty()) compose();
    }

    private boolean place(BlockPos eye) {
        if (placed && Math.abs(eye.getX() - x - SIDE / 2) <= 12 && Math.abs(eye.getY() - y - HEIGHT / 2) <= 8 && Math.abs(eye.getZ() - z - SIDE / 2) <= 12) return false;
        x = eye.getX() - SIDE / 2;
        y = eye.getY() - HEIGHT / 2;
        z = eye.getZ() - SIDE / 2;
        return placed = true;
    }

    /** Looks for lamps; returns whether there are others than there were. A chunk's sections know what blocks they may have. */
    private boolean look(ClientLevel level, Vec3 eye) {
        List<Lamp> found = new ArrayList<>();
        Map<BlockPos, Lamp> known = new HashMap<>();
        for (Lamp lamp : lamps) known.put(lamp.at, lamp);
        for (int cx = x >> 4; cx <= x + SIDE - 1 >> 4; cx++) {
            for (int cz = z >> 4; cz <= z + SIDE - 1 >> 4; cz++) {
                LevelChunk chunk = (LevelChunk) level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                for (int sy = Math.max(y >> 4, level.getMinSection()); sy <= Math.min(y + HEIGHT - 1 >> 4, level.getMaxSection() - 1); sy++) {
                    LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                    if (section.hasOnlyAir() || !section.maybeHas(LocalLights::isLamp)) continue;
                    BlockPos corner = SectionPos.of(cx, sy, cz).origin();
                    for (int i = 0; i < 4096; i++) {
                        BlockState state = section.getBlockState(i & 15, i >> 8, i >> 4 & 15);
                        LocalLight light = LocalLights.isLamp(state) ? LocalLights.of(state) : null;
                        if (light == null) continue;
                        BlockPos at = corner.offset(i & 15, i >> 8, i >> 4 & 15);
                        Lamp lamp = known.get(at);
                        found.add(lamp != null && lamp.light.equals(light) ? lamp : new Lamp(at, light));
                    }
                }
            }
        }
        if (found.stream().allMatch(lamp -> lamp.light.isPlain())) found.clear();
        found.sort(Comparator.comparingDouble(lamp -> lamp.at.distToCenterSqr(eye)));
        List<Lamp> near = found.size() > MOST ? List.copyOf(found.subList(0, MOST)) : found;
        boolean changed = !near.equals(lamps);
        lamps = near;
        return changed;
    }

    /** The blocks a lamp at {@code from} lights, as vanilla has it. */
    private static int[] spread(ClientLevel level, BlockPos from, int reach) {
        byte[] lit = new byte[SPAN * SPAN * SPAN];
        IntArrayFIFOQueue queue = new IntArrayFIFOQueue();
        int start = (FAR * SPAN + FAR) * SPAN + FAR;
        lit[start] = (byte) reach;
        queue.enqueue(start);
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        while (!queue.isEmpty()) {
            int cell = queue.dequeueInt(), light = lit[cell];
            for (Direction way : Direction.values()) {
                int nx = cell % SPAN + way.getStepX(), nz = cell / SPAN % SPAN + way.getStepZ(), ny = cell / (SPAN * SPAN) + way.getStepY();
                if (nx < 0 || ny < 0 || nz < 0 || nx >= SPAN || ny >= SPAN || nz >= SPAN) continue;
                int beside = (ny * SPAN + nz) * SPAN + nx;
                if (lit[beside] >= light - 1) continue;
                at.set(from.getX() + nx - FAR, from.getY() + ny - FAR, from.getZ() + nz - FAR);
                int left = light - Math.max(1, level.getBlockState(at).getLightBlock(level, at));
                if (left <= lit[beside]) continue;
                lit[beside] = (byte) left;
                queue.enqueue(beside);
            }
        }
        IntArrayList cells = new IntArrayList();
        for (int i = 0; i < lit.length; i++) if (lit[i] > 0) cells.add(i << 4 | lit[i]);
        return cells.toIntArray();
    }

    private void compose() {
        if (bytes == null) bytes = MemoryUtil.memAlloc(SIDE * HEIGHT * SIDE * 4);
        MemoryUtil.memSet(bytes, 0);
        for (int which = 0; which < lamps.size(); which++) {
            Lamp lamp = lamps.get(which);
            if (lamp.cells == null) continue;
            int left = lamp.at.getX() - FAR - x, low = lamp.at.getY() - FAR - y, back = lamp.at.getZ() - FAR - z;
            for (int cell : lamp.cells) {
                int i = cell >> 4, light = cell & 15;
                int bx = left + i % SPAN, bz = back + i / SPAN % SPAN, by = low + i / (SPAN * SPAN);
                if (bx < 0 || by < 0 || bz < 0 || bx >= SIDE || by >= HEIGHT || bz >= SIDE) continue;
                int at = ((by * SIDE + bz) * SIDE + bx) * 4;
                if (light > bytes.get(at + 1)) {
                    bytes.putShort(at + 2, bytes.getShort(at));
                    bytes.put(at, (byte) which).put(at + 1, (byte) light);
                } else if (light > bytes.get(at + 3)) {
                    bytes.put(at + 2, (byte) which).put(at + 3, (byte) light);
                }
            }
        }
        stale = true;
    }

    /** The texture: {@code SIDE} wide, and {@code SIDE * HEIGHT} high, one level after another from the lowest. */
    int texture() {
        if (texture < 0) {
            texture = TextureUtil.generateTextureId();
            stale = true;
            plain(texture);
        }
        if (!stale || bytes == null) return texture;
        stale = false;
        upload(texture, GL30.GL_RGBA8, SIDE, SIDE * HEIGHT, GL11.GL_UNSIGNED_BYTE, bytes);
        return texture;
    }

    /** Sets {@code texture} to be read a value at a time. */
    static void plain(int texture) {
        GlStateManager._bindTexture(texture);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
    }

    static void upload(int texture, int format, int width, int height, int type, ByteBuffer data) {
        GlStateManager._bindTexture(texture);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, width, height, 0, GL11.GL_RGBA, type, data);
    }
}
