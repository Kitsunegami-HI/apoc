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
 * What a dissolving entity's renderer draws into. Textured, lit faces (the model, armour, held items, block models) are
 * caught per render type and cut afterwards; everything else (name tags, leashes, lines) goes straight through. The
 * enchantment glint is dropped: it is drawn over its item with an equal-depth test, which cut faces do not meet
 * exactly.
 */
final class DissolveBuffers implements MultiBufferSource {
    /** Captures in reuse: a few mobs send hundreds of megabytes of vertices a second, so the arrays are kept. */
    private static final List<DissolveCapture> FREE = new ArrayList<>();
    private static @Nullable Set<RenderType> glints;

    private final MultiBufferSource real;
    private final Map<RenderType, DissolveCapture> captures = new IdentityHashMap<>();
    private final List<RenderType> order = new ArrayList<>(4);

    DissolveBuffers(MultiBufferSource real) {
        this.real = real;
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        if (glints().contains(type)) return Nothing.INSTANCE;
        if (!cut(type)) return real.getBuffer(type);
        DissolveCapture capture = captures.get(type);
        if (capture == null) {
            capture = FREE.isEmpty() ? new DissolveCapture() : FREE.removeLast();
            captures.put(type, capture);
            order.add(type);
        }
        return capture;
    }

    /** Textured, lit quads: the faces of a model. */
    private static boolean cut(RenderType type) {
        VertexFormat format = type.format();
        return type.mode() == VertexFormat.Mode.QUADS && format.contains(VertexFormatElement.UV0) && format.contains(VertexFormatElement.NORMAL);
    }

    private static Set<RenderType> glints() {
        if (glints == null) {
            glints = Set.of(RenderType.glint(), RenderType.glintTranslucent(), RenderType.entityGlint(), RenderType.entityGlintDirect(),
                    RenderType.armorEntityGlint());
        }
        return glints;
    }

    /** Cuts everything caught and passes on what is left, in the order the render types were first asked for. */
    void flush(Dissolve dissolve, Matrix4f toPattern, float now, boolean fine, @Nullable DissolveCapture.Glow glow) {
        try {
            for (RenderType type : order) {
                DissolveCapture capture = captures.get(type);
                if (!capture.empty()) capture.cut(dissolve, DissolveSkin.of(type), toPattern, now, real.getBuffer(type), fine, glow);
            }
        } finally {
            release();
        }
    }

    /** Gives the captures back, dropping whatever was not drawn. */
    void release() {
        for (RenderType type : order) {
            DissolveCapture capture = captures.get(type);
            capture.reset();
            FREE.add(capture);
        }
        captures.clear();
        order.clear();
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
