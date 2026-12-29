package dev.apoc.gear.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;

/**
 * A free-standing carrier. Packs leave their over-the-shoulder straps on the wearer.
 * Use the actual vertices, once at bake time: Cube.minY/maxY omit CubeDeformation,
 * and a tilted blanket or a side pocket can change both the footprint and the base.
 */
record CarrierModel(ModelPart mesh, boolean pack, float centerX, float centerY, float centerZ, float bottom) {
    static CarrierModel bake(String name) {
        ModelPart shell = GearModels.createLayer(name).bakeRoot().getChild("body").getChild("shell");
        boolean pack = shell.hasChild("cargo");
        ModelPart mesh = pack ? shell.getChild("cargo") : shell;
        mesh.xScale = mesh.yScale = mesh.zScale = .5F;
        Bounds bounds = new Bounds();
        mesh.render(new PoseStack(), bounds, 0, OverlayTexture.NO_OVERLAY);
        Vector3f center = bounds.min.add(bounds.max).mul(.5F);
        return new CarrierModel(mesh, pack, center.x, center.y, center.z, bounds.max.y);
    }

    void position(PoseStack pose, boolean standing) {
        // The front of a chest rig points north. The decorated side of a pack points south.
        float facing = pack ? 1 : -1;
        pose.scale(-facing, -1, facing);
        pose.translate(-centerX, standing ? -bottom : -centerY, -centerZ);
    }

    private static final class Bounds implements VertexConsumer {
        private final Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
        private final Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);
        private final Vector3f point = new Vector3f();

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            point.set(x, y, z);
            min.min(point);
            max.max(point);
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
    }
}
