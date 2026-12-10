package dev.apoc.map.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.map.ShardPos;
import dev.apoc.map.TerrainTile;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;

/**
 * The far view's meshes on the GPU: one static vertex buffer per shard and level of detail, baked in the shard's own
 * coordinates and placed with a matrix, so moving costs nothing and only a shard whose tiles changed is baked again.
 *
 * <p>Each frame the shards within the view's radius are picked; each gets a level of detail by its distance from the
 * camera (finest within {@link #LOD_DISTANCE}[0], one coarser each time the distance doubles), shards outside the
 * frustum are skipped, and the rest drawn nearest first. Baking is budgeted per frame; until a shard's mesh at its level
 * is baked, a mesh at another level stands in. Buffers out of range for a while, or beyond {@link #MAX_BYTES}
 * altogether, are freed, least recently used first.
 */
final class FarMeshes {
    /** Distances (blocks, camera to the nearest point of the shard) up to which levels 0, 1 and 2 are used. */
    static final double[] LOD_DISTANCE = {384, 768, 1536};
    /** GPU memory for all buffers together. */
    static final long MAX_BYTES = 32L << 20;
    /** Baking time per frame (at least one shard is baked when one is waiting). */
    private static final long BAKE_NANOS = 2_000_000L;
    /** Frames a buffer may go out of range before it is freed. */
    private static final int IDLE_FRAMES = 600;
    /** Marks an entry baked during this frame's pass (replaced by the frame number once seen). */
    private static final long BAKED_NOW = Long.MIN_VALUE;

    private record Key(ShardPos pos, int lod) {}

    private static final class Entry {
        final FarMesh mesh;
        @Nullable
        VertexBuffer buffer;
        /** The last frame it was in range (drawn or culled). */
        long usedFrame;

        Entry(FarMesh mesh) {
            this.mesh = mesh;
        }
    }

    private final Map<Key, Entry> entries = new LinkedHashMap<>(64, 0.75f, true);
    @Nullable
    private ByteBufferBuilder scratch;
    private long bytes;
    // What the last frame drew, for measuring.
    int lastShards, lastQuads;

    /** Picks, bakes and draws this frame's shards into the bound framebuffer. */
    void draw(FarTerrain.FarView view, Vec3 camera, Matrix4f modelView, Matrix4f projection, ShaderInstance shader, long frame) {
        Vec3 o = view.offset();
        // The camera in the summary's own coordinates.
        double cx = camera.x - o.x, cy = camera.y - o.y, cz = camera.z - o.z, r = view.radius();
        ShardPos from = ShardPos.ofBlock((int) Math.floor(Math.max(view.minX(), cx - r)), (int) Math.floor(Math.max(view.minZ(), cz - r)));
        ShardPos to = ShardPos.ofBlock((int) Math.floor(Math.min(view.maxX(), cx + r)), (int) Math.floor(Math.min(view.maxZ(), cz + r)));
        int count = 0;
        for (int sz = from.z(); sz <= to.z(); sz++) {
            for (int sx = from.x(); sx <= to.x(); sx++) {
                ShardPos pos = new ShardPos(sx, sz);
                double d = distance(pos, cx, cy, cz, -64, 320);
                if (d > r) continue;
                if (count == picks.size()) picks.add(new Pick());
                Pick p = picks.get(count++);
                p.pos = pos;
                p.distance = d;
                p.lod = lodFor(d);
            }
        }
        List<Pick> inRange = picks.subList(0, count);
        inRange.sort(NEAREST_FIRST);

        frustum.set(viewProjection.set(projection).mul(modelView), false);
        long bakeDeadline = System.nanoTime() + BAKE_NANOS;
        boolean baked = false, applied = false;
        int shards = 0, quads = 0;
        for (Pick p : inRange) {
            boolean mayBake = !baked || System.nanoTime() < bakeDeadline;
            Entry e = entry(view.tiles(), p.pos, p.lod, mayBake);
            if (e == null) continue;
            if (e.usedFrame == BAKED_NOW) baked = true;
            e.usedFrame = frame;
            if (e.buffer == null) continue;
            float x0 = (float) (p.pos.minBlockX() - cx), z0 = (float) (p.pos.minBlockZ() - cz), y0 = (float) -cy;
            if (!frustum.testAab(x0, y0 + e.mesh.minY, z0, x0 + ShardPos.SIZE_BLOCKS + e.mesh.step, y0 + e.mesh.maxY, z0 + ShardPos.SIZE_BLOCKS + e.mesh.step)) {
                continue;
            }
            if (!applied) {
                // The program and its uniforms once; per shard only where it goes.
                shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
                shader.apply();
                applied = true;
            }
            model.set(modelView).translate(x0, y0, z0);
            if (shader.MODEL_VIEW_MATRIX != null) {
                shader.MODEL_VIEW_MATRIX.set(model);
                shader.MODEL_VIEW_MATRIX.upload();
            }
            e.buffer.bind();
            e.buffer.draw();
            shards++;
            quads += e.mesh.quads;
        }
        VertexBuffer.unbind();
        if (applied) shader.clear();
        lastShards = shards;
        lastQuads = quads;
        trim(frame);
    }

    /** A shard in range this frame; reused from frame to frame. */
    private static final class Pick {
        ShardPos pos;
        double distance;
        int lod;
    }

    private static final Comparator<Pick> NEAREST_FIRST = Comparator.comparingDouble(p -> p.distance);
    // Reused every frame rather than made anew.
    private final List<Pick> picks = new ArrayList<>();
    private final Matrix4f viewProjection = new Matrix4f(), model = new Matrix4f();
    private final FrustumIntersection frustum = new FrustumIntersection();

    /**
     * The buffer to draw for a shard: at its level if baked and current (baking it now if {@code mayBake}), else any
     * other level already baked, else null.
     */
    @Nullable
    private Entry entry(FarTerrain.TileSource tiles, ShardPos pos, int lod, boolean mayBake) {
        Key key = new Key(pos, lod);
        Entry e = entries.get(key);
        if (e != null && e.mesh.current(tiles)) return e;
        if (mayBake) {
            FarMesh mesh = FarMesh.build(tiles, pos, lod);
            if (mesh != null) {
                if (e != null) free(key, e);
                Entry fresh = new Entry(mesh);
                fresh.usedFrame = BAKED_NOW;
                upload(fresh);
                entries.put(key, fresh);
                return fresh;
            }
        }
        if (e != null) return e;
        for (int l = 0; l < TerrainTile.LEVELS; l++) {
            Entry other = l == lod ? null : entries.get(new Key(pos, l));
            if (other != null) return other;
        }
        return null;
    }

    private void upload(Entry e) {
        if (e.mesh.quads == 0) return;
        if (scratch == null) scratch = new ByteBufferBuilder(1 << 20);
        BufferBuilder builder = new BufferBuilder(scratch, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_NORMAL);
        e.mesh.emit((x, y, z, rgb, alpha, nx, ny, nz) -> builder.addVertex(x, y, z)
                .setColor(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, alpha)
                .setNormal(nx, ny, nz));
        MeshData data = builder.build();
        if (data == null) return;
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(data);
        VertexBuffer.unbind();
        e.buffer = buffer;
        bytes += e.mesh.bytes();
    }

    private void free(Key key, Entry e) {
        if (e.buffer != null) {
            e.buffer.close();
            e.buffer = null;
            bytes -= e.mesh.bytes();
        }
    }

    /**
     * Frees buffers idle too long, then the least recently used while over budget; never one in use this frame (were the
     * working set over budget, that would bake it again every frame).
     */
    private void trim(long frame) {
        Iterator<Map.Entry<Key, Entry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Key, Entry> me = it.next();
            if (me.getValue().usedFrame == frame) continue;
            if (frame - me.getValue().usedFrame > IDLE_FRAMES || bytes > MAX_BYTES) {
                free(me.getKey(), me.getValue());
                it.remove();
            }
        }
    }

    void clear() {
        entries.forEach(this::free);
        entries.clear();
        bytes = 0;
        lastShards = lastQuads = 0;
        if (scratch != null) {
            scratch.close();
            scratch = null;
        }
    }

    long bytes() {
        return bytes;
    }

    static int lodFor(double distance) {
        for (int l = 0; l < LOD_DISTANCE.length; l++) if (distance < LOD_DISTANCE[l]) return l;
        return LOD_DISTANCE.length;
    }

    /** Blocks from a point (summary coordinates) to a shard's box between heights {@code minY} and {@code maxY}. */
    static double distance(ShardPos pos, double x, double y, double z, double minY, double maxY) {
        double dx = Math.max(Math.max(pos.minBlockX() - x, 0), x - (pos.minBlockX() + ShardPos.SIZE_BLOCKS));
        double dz = Math.max(Math.max(pos.minBlockZ() - z, 0), z - (pos.minBlockZ() + ShardPos.SIZE_BLOCKS));
        double dy = Math.max(Math.max(minY - y, 0), y - maxY);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
