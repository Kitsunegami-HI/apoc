package dev.apoc.map.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.apoc.map.Silhouette;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Silhouettes on the GPU: one static vertex buffer each, made again when the server sends a new version. Each column
 * becomes a box: its bottom (the side seen from the ground), its top, and the sides that show, where the neighbour is
 * empty or shorter. Coarse on purpose; the composite blurs it.
 */
final class FarSilhouettes {
    private static final class Entry {
        long version;
        @Nullable
        VertexBuffer buffer;
        int quads;
    }

    private final Map<ResourceLocation, Entry> entries = new HashMap<>();
    private final Matrix4f model = new Matrix4f();
    @Nullable
    private ByteBufferBuilder scratch;
    int lastQuads;

    /** Draws the silhouettes the client has into the bound framebuffer; those not arrived yet are skipped. False if none. */
    boolean draw(List<FarTerrain.SilhouetteView> views, Vec3 camera, Matrix4f modelView, Matrix4f projection, ShaderInstance shader) {
        boolean applied = false;
        int quads = 0;
        for (FarTerrain.SilhouetteView v : views) {
            Silhouette s = SilhouetteClient.get(v.id());
            if (s == null) continue;
            Entry e = entries.computeIfAbsent(v.id(), i -> new Entry());
            if (e.buffer == null || e.version != s.version()) upload(e, s);
            if (e.buffer == null) continue;
            if (!applied) {
                shader.setDefaultUniforms(VertexFormat.Mode.QUADS, modelView, projection, Minecraft.getInstance().getWindow());
                shader.apply();
                applied = true;
            }
            model.set(modelView).translate((float) (v.origin().x - camera.x), (float) (v.origin().y - camera.y), (float) (v.origin().z - camera.z));
            if (shader.MODEL_VIEW_MATRIX != null) {
                shader.MODEL_VIEW_MATRIX.set(model);
                shader.MODEL_VIEW_MATRIX.upload();
            }
            e.buffer.bind();
            e.buffer.draw();
            quads += e.quads;
        }
        VertexBuffer.unbind();
        if (applied) shader.clear();
        lastQuads = quads;
        // Silhouettes no longer shown: their buffers go.
        Iterator<Map.Entry<ResourceLocation, Entry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<ResourceLocation, Entry> me = it.next();
            if (views.stream().noneMatch(v -> v.id().equals(me.getKey()))) {
                free(me.getValue());
                it.remove();
            }
        }
        return quads > 0;
    }

    private void upload(Entry e, Silhouette s) {
        free(e);
        e.version = s.version();
        if (scratch == null) scratch = new ByteBufferBuilder(1 << 18);
        BufferBuilder builder = new BufferBuilder(scratch, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_NORMAL);
        int[] quads = {0};
        emit(s, (x, y, z, rgb, alpha, nx, ny, nz) -> {
            builder.addVertex(x, y, z).setColor(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, alpha).setNormal(nx, ny, nz);
            quads[0]++;
        });
        MeshData data = builder.build();
        if (data == null) return;
        VertexBuffer buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(data);
        VertexBuffer.unbind();
        e.buffer = buffer;
        e.quads = quads[0] / 4;
    }

    private static void free(Entry e) {
        if (e.buffer != null) {
            e.buffer.close();
            e.buffer = null;
        }
    }

    void clear() {
        entries.values().forEach(FarSilhouettes::free);
        entries.clear();
        if (scratch != null) {
            scratch.close();
            scratch = null;
        }
    }

    /** Where the quads go: four corners each, with a normal. */
    interface QuadSink {
        void vertex(float x, float y, float z, int rgb, int alpha, float nx, float ny, float nz);
    }

    /** A map colour as RGB, the map's own (nothing as near black). */
    static int rgb(int colour) {
        return colour == MapColor.NONE.id ? 0x101014 : MapColor.byId(colour).col;
    }

    /** Every face as four corners, in blocks from the silhouette's north-west bottom corner. */
    static void emit(Silhouette s, QuadSink out) {
        int c = Silhouette.CELL;
        for (int cz = 0; cz < s.cellsZ(); cz++) {
            for (int cx = 0; cx < s.cellsX(); cx++) {
                if (s.empty(cx, cz)) continue;
                int rgb = rgb(s.colour(cx, cz));
                float x0 = cx * c, x1 = x0 + c, z0 = cz * c, z1 = z0 + c;
                float y0 = s.bottom(cx, cz) - s.minY(), y1 = s.top(cx, cz) - s.minY() + 1;
                quad(out, rgb, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
                quad(out, rgb, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
                if (shows(s, cx, cz, cx, cz - 1)) quad(out, rgb, 0, 0, -1, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
                if (shows(s, cx, cz, cx, cz + 1)) quad(out, rgb, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
                if (shows(s, cx, cz, cx - 1, cz)) quad(out, rgb, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
                if (shows(s, cx, cz, cx + 1, cz)) quad(out, rgb, 1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
            }
        }
    }

    /** Whether the side of column a facing column b shows: b is outside, empty, or does not reach as low or as high. */
    static boolean shows(Silhouette s, int ax, int az, int bx, int bz) {
        if (bx < 0 || bz < 0 || bx >= s.cellsX() || bz >= s.cellsZ() || s.empty(bx, bz)) return true;
        return s.bottom(bx, bz) > s.bottom(ax, az) || s.top(bx, bz) < s.top(ax, az);
    }

    private static void quad(QuadSink out, int rgb, float nx, float ny, float nz,
                             float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz) {
        out.vertex(ax, ay, az, rgb, 255, nx, ny, nz);
        out.vertex(bx, by, bz, rgb, 255, nx, ny, nz);
        out.vertex(cx, cy, cz, rgb, 255, nx, ny, nz);
        out.vertex(dx, dy, dz, rgb, 255, nx, ny, nz);
    }
}
