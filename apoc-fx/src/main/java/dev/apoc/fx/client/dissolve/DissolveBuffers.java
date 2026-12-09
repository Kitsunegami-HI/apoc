package dev.apoc.fx.client.dissolve;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

/**
 * What a dissolving entity's renderer draws into. Textured, lit faces in the vertex layouts of entities and blocks (the
 * model, armour, held items, block models) are caught per render type and cut afterwards; everything else (name tags,
 * leashes, lines, and any render type with vertex data of its own that a cut face could not carry) goes straight
 * through. The enchantment glint is dropped: it is drawn over its item with an equal-depth test, which cut faces do
 * not meet exactly.
 *
 * <p>Instances, captures and their arrays are kept and reused: a few mobs send hundreds of megabytes of vertices a
 * second. They are let go once nothing dissolves ({@link #trim()}).
 */
final class DissolveBuffers implements MultiBufferSource {
    /** The vertex elements a capture keeps; a format with anything else is not cut. */
    private static final Set<VertexFormatElement> KEPT = Set.of(VertexFormatElement.POSITION, VertexFormatElement.COLOR, VertexFormatElement.UV0,
            VertexFormatElement.UV1, VertexFormatElement.UV2, VertexFormatElement.NORMAL);
    private static final List<DissolveCapture> FREE_CAPTURES = new ArrayList<>();
    private static final List<DissolveBuffers> FREE = new ArrayList<>();
    private static final Map<VertexFormat, Boolean> CUTTABLE = new IdentityHashMap<>();
    private static @Nullable Set<RenderType> glints;

    private @Nullable MultiBufferSource real;
    private final Map<RenderType, DissolveCapture> captures = new IdentityHashMap<>();
    private final List<RenderType> order = new ArrayList<>(4);
    /** For the caller's own use while these buffers are out: the pattern matrix. */
    final Matrix4f toPattern = new Matrix4f();

    private DissolveBuffers() {}

    /** Buffers over {@code real}; give them back with {@link #flush} or {@link #release()}. */
    static DissolveBuffers take(MultiBufferSource real) {
        DissolveBuffers b = FREE.isEmpty() ? new DissolveBuffers() : FREE.removeLast();
        b.real = real;
        return b;
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        if (glints().contains(type)) return Nothing.INSTANCE;
        if (!cut(type)) return real.getBuffer(type);
        DissolveCapture capture = captures.get(type);
        if (capture == null) {
            capture = FREE_CAPTURES.isEmpty() ? new DissolveCapture() : FREE_CAPTURES.removeLast();
            captures.put(type, capture);
            order.add(type);
        }
        return capture;
    }

    /**
     * Textured, lit quads made only of position, colour, uv, overlay, light and normal: the layouts of entities and
     * blocks. Another mod's render type with more in its vertices is left alone, since a cut face would lack it.
     */
    private static boolean cut(RenderType type) {
        if (type.mode() != VertexFormat.Mode.QUADS) return false;
        return CUTTABLE.computeIfAbsent(type.format(), f -> f.contains(VertexFormatElement.UV0) && f.contains(VertexFormatElement.NORMAL)
                && KEPT.containsAll(f.getElements()));
    }

    private static Set<RenderType> glints() {
        if (glints == null) {
            glints = Set.of(RenderType.glint(), RenderType.glintTranslucent(), RenderType.entityGlint(), RenderType.entityGlintDirect(),
                    RenderType.armorEntityGlint());
        }
        return glints;
    }

    /** Cuts everything caught, passes on what is left in the order the render types were first asked for, and gives these back. */
    void flush(Dissolve dissolve, double now, float density, boolean main, double cameraX, double cameraY, double cameraZ, long frame, long tick) {
        try {
            for (RenderType type : order) {
                DissolveCapture capture = captures.get(type);
                if (!capture.empty()) {
                    capture.cut(dissolve, DissolveSkin.of(type), toPattern, now, real.getBuffer(type), density, main, cameraX, cameraY, cameraZ,
                            frame, tick);
                }
            }
        } finally {
            release();
        }
    }

    /** Gives these back, dropping whatever was not drawn. */
    void release() {
        for (RenderType type : order) {
            DissolveCapture capture = captures.get(type);
            capture.reset();
            FREE_CAPTURES.add(capture);
        }
        captures.clear();
        order.clear();
        real = null;
        FREE.add(this);
    }

    /** Nothing dissolves any more: let the kept arrays go. */
    static void trim() {
        FREE_CAPTURES.clear();
        FREE.clear();
    }

    /** Swallows what is drawn into it. */
    static final class Nothing implements VertexConsumer {
        static final Nothing INSTANCE = new Nothing();

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }
}
