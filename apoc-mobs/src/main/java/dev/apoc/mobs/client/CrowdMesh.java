package dev.apoc.mobs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** An infected in one pose, its model's own vertices kept: eight numbers each, where it is, its texture's place, its normal. Feet at 0. */
final class CrowdMesh implements VertexConsumer {
    static final int STRIDE = 8;
    private static final int GLOW = CoreGlowLayer.grey(CoreGlowLayer.WHOLE);
    float[] data = new float[STRIDE * 24 * 7];
    int size;

    /** One round of {@code animation} in {@code steps} poses, {@code over} another's first pose if that is given. */
    static CrowdMesh[] bake(InfectedModel model, AnimationDefinition animation, AnimationDefinition over, int steps) {
        CrowdMesh[] frames = new CrowdMesh[steps];
        PoseStack pose = new PoseStack();
        pose.scale(-1, -1, 1);
        pose.translate(0, -1.501, 0);
        model.showCrystals(false);
        Vector3f scratch = new Vector3f();
        for (int i = 0; i < steps; i++) {
            model.root().getAllParts().forEach(part -> part.resetPose());
            // Idle goes on under the walk, as in the infected's own renderer.
            if (over != null) KeyframeAnimations.animate(model, over, (long) i * 4000 / steps, 1, scratch);
            KeyframeAnimations.animate(model, animation, (long) (i * 1000 * Math.max(animation.lengthInSeconds(), over == null ? 0 : 4) / steps), 1, scratch);
            frames[i] = new CrowdMesh();
            model.renderToBuffer(pose, frames[i], 0, OverlayTexture.NO_OVERLAY, -1);
        }
        return frames;
    }

    /** Draws it standing at x, y, z, turned by {@code turn}. */
    void draw(float x, float y, float z, float turn, int light, PoseStack.Pose pose, VertexConsumer out, boolean glow, Scratch s) {
        s.transform.set(pose.pose()).translate(x, y, z).rotateY(turn);
        s.normal.set(pose.normal()).rotateY(turn);
        for (int i = 0; i < size; i += STRIDE) {
            s.transform.transformPosition(data[i], data[i + 1], data[i + 2], s.vertex);
            if ((i & 31) == 0) s.normal.transform(data[i + 5], data[i + 6], data[i + 7], s.direction);
            out.addVertex(s.vertex.x, s.vertex.y, s.vertex.z, glow ? GLOW : -1, data[i + 3], data[i + 4], OverlayTexture.NO_OVERLAY,
                    glow ? LightTexture.FULL_BRIGHT : light, s.direction.x, s.direction.y, s.direction.z);
        }
    }

    static final class Scratch {
        final Matrix4f transform = new Matrix4f();
        final Matrix3f normal = new Matrix3f();
        final Vector3f vertex = new Vector3f(), direction = new Vector3f();
    }

    /** ModelPart emits complete vertices. Keep their positions, texture coordinates and normals. */
    @Override
    public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
        if (size == data.length) data = Arrays.copyOf(data, size * 2);
        data[size++] = x;
        data[size++] = y;
        data[size++] = z;
        data[size++] = u;
        data[size++] = v;
        data[size++] = nx;
        data[size++] = ny;
        data[size++] = nz;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        addVertex(x, y, z, -1, 0, 0, 0, 0, 0, 0, 0);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        data[size - 5] = u;
        data[size - 4] = v;
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        data[size - 3] = x;
        data[size - 2] = y;
        data[size - 1] = z;
        return this;
    }

    @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
    @Override public VertexConsumer setUv1(int u, int v) { return this; }
    @Override public VertexConsumer setUv2(int u, int v) { return this; }
}
