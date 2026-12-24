package dev.apoc.mobs.client.crow;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * A crow in flight for a flock, seen from twenty blocks and more: nine flat quads instead of a model. Draw them with
 * {@code RenderType.entityCutoutNoCull(CrowModel.TEXTURE)}: each has one side only and is seen from both.
 */
public final class CrowFar {
    private CrowFar() {}

    /** Its length and the span of its wings in blocks, as the near one's. */
    private static final float UNIT = 1 / 16F;

    /**
     * Writes one bird. It is at the origin of {@code at} and flies towards +z with y up, as an entity whose yaw is 0;
     * one unit is a block.
     *
     * @param wing  phase of the wing beat in radians, as {@link CrowPose#wing}
     * @param glide 1 sailing with the wings in a shallow V, 0 beating
     * @param bank  how far it leans into its turn, in radians; positive drops its right wing
     * @param light packed light; the open sky's is {@code LightTexture.pack(0, 15)}
     */
    public static void draw(VertexConsumer out, PoseStack.Pose at, float wing, float glide, float bank, int light) {
        Bird b = new Bird(out, at, Mth.cos(bank), Mth.sin(bank), light);
        float beat = 1 - glide, up = Mth.sin(wing), rising = Math.max(0, Mth.cos(wing));
        float bob = -0.5F * beat * Mth.sin(wing + 0.5F);
        // Seen from above or below: the bill to the rump, and the tail. Seen from the side: the trunk's height.
        b.quad(48, 0, 5, 10, 1.5F, bob, 5.3F, -1.5F, bob, 5.3F, -1.5F, bob, -2.3F, 1.5F, bob, -2.3F);
        b.quad(54, 0, 5, 10, 0, bob + 1.5F, 5.3F, 0, bob - 1.5F, 5.3F, 0, bob - 1.5F, -2.3F, 0, bob + 1.5F, -2.3F);
        b.quad(48, 11, 5, 4, 0.8F, bob + 0.3F, -2.1F, -0.8F, bob + 0.3F, -2.1F, -1.7F, bob + 0.3F, -5.1F, 1.7F, bob + 0.3F, -5.1F);
        float lift = (beat * (6 + 40 * up) + glide * 11) * Mth.DEG_TO_RAD;
        float tip = lift + (beat * (26 * Mth.sin(wing - 0.95F) - 6) + glide * 5) * Mth.DEG_TO_RAD;
        float back = beat * 1.6F * rising;
        for (int side = -1; side <= 1; side += 2) {
            float x1 = side * (1.2F + 3.1F * Mth.cos(lift)), y1 = bob + 0.8F + 3.1F * Mth.sin(lift);
            float reach = 4.7F - 0.5F * back;
            float x2 = x1 + side * reach * Mth.cos(tip), y2 = y1 + reach * Mth.sin(tip);
            b.quad(4, 12, 3, 4, side * 1.2F, bob + 0.8F, -1.5F, x1, y1, -1.3F, x1, y1, 3.1F, side * 1.2F, bob + 0.8F, 2.6F);
            b.quad(19, 12, 4.5F, 5, x1, y1, -1.8F, x2, y2, -3 - back, x2, y2, 1.9F - back, x1, y1, 3.1F);
        }
    }

    /** Takes quads in sixteenths of a block and leans them. */
    private record Bird(VertexConsumer out, PoseStack.Pose at, float cos, float sin, int light) {
        void quad(float u, float v, float w, float h, float ax, float ay, float az, float bx, float by, float bz,
                  float cx, float cy, float cz, float dx, float dy, float dz) {
            Vector3f n = new Vector3f(cx - ax, cy - ay, cz - az).cross(dx - bx, dy - by, dz - bz).normalize();
            // Lit as from below, whichever side is seen: against the sky it is dark.
            if (n.y > 0) n.negate();
            corner(ax, ay, az, u + w, v, n);
            corner(bx, by, bz, u, v, n);
            corner(cx, cy, cz, u, v + h, n);
            corner(dx, dy, dz, u + w, v + h, n);
        }

        private void corner(float x, float y, float z, float u, float v, Vector3f n) {
            out.addVertex(at, (x * cos - y * sin) * UNIT, (y * cos + x * sin) * UNIT, z * UNIT).setColor(-1).setUv(u / 64, v / 32)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(at, n.x * cos - n.y * sin, n.y * cos + n.x * sin, n.z);
        }
    }
}
