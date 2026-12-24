package dev.apoc.mobs.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.mobs.client.crow.CrowActs;
import dev.apoc.mobs.client.crow.CrowFar;
import dev.apoc.mobs.client.crow.CrowModel;
import dev.apoc.mobs.client.crow.CrowPose;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.world.entity.Entity;
import org.junit.jupiter.api.Test;

/** The crow's boxes and its sheet (tools/art/apoc_art/crow.py) belong together, and its poses keep it in shape and on the ground. */
class CrowModelTest {
    private static final File SHEET = new File(System.getProperty("apoc.resources"), "assets/apoc_mobs/textures/entity/crow.png");

    /** Every box has something painted where it looks, and no two boxes draw from the same texels unless they are a pair. */
    @Test
    void everyBoxIsPainted() throws IOException {
        BufferedImage sheet = ImageIO.read(SHEET);
        assertEquals(128, sheet.getWidth());
        assertEquals(64, sheet.getHeight());
        Map<Integer, String> taken = new HashMap<>();
        CrowModel.createBodyLayer().bakeRoot().visit(new PoseStack(), (pose, path, index, cube) -> {
            String box = path.replace("left", "right").replaceAll("tail_[1-4]", "tail_side") + index;
            int painted = 0;
            List<float[]> corners = new ArrayList<>();
            cube.compile(pose, recording(corners), 0, 0, -1);
            for (int side = 0; side < corners.size(); side += 4) {
                float u0 = 1, v0 = 1, u1 = 0, v1 = 0;
                for (float[] v : corners.subList(side, side + 4)) {
                    u0 = Math.min(u0, v[3]);
                    v0 = Math.min(v0, v[4]);
                    u1 = Math.max(u1, v[3]);
                    v1 = Math.max(v1, v[4]);
                }
                assertTrue(u1 <= 1 && v1 <= 1, path + " reads past the sheet");
                for (int x = Math.round(u0 * 128); x < Math.round(u1 * 128); x++) {
                    for (int y = Math.round(v0 * 64); y < v1 * 64 - 0.01F; y++) {
                        if (sheet.getRGB(x, y) >>> 24 != 0) painted++;
                        String other = taken.putIfAbsent(y * 128 + x, box);
                        assertTrue(other == null || other.equals(box), box + " and " + other + " share a texel at " + x + ", " + y);
                    }
                }
            }
            assertTrue(painted > 0, path + " is not painted");
        });
    }

    @Test
    void itStandsOnTheGroundAndHasTheSizeOfACrow() {
        CrowModel<Entity> model = new CrowModel<>(CrowModel.createBodyLayer().bakeRoot());
        float[] standing = size(model, CrowPose.STANDING), sailing = size(model, CrowActs.gliding(0, 0, 0, 0));
        assertEquals(0, standing[1], 0.02);
        assertEquals(0.45, standing[4], 0.04);
        assertTrue(standing[5] - standing[2] < 0.7);
        assertEquals(1.1, sailing[3] - sailing[0], 0.06);
        for (float t = 0; t < 40; t += 0.5F) {
            CrowPose still = CrowActs.standing(7, t * 9);
            for (CrowPose p : List.of(still, CrowActs.caw(still, t), CrowActs.wipe(still, t), CrowActs.ruffle(still, t), still.withWalk(t), still.withWalk(-t))) {
                float[] s = size(model, p);
                assertTrue(s[1] > -0.03, "a foot is under the ground: " + s[1] + " in " + p);
                assertTrue(s[4] < 0.75 && s[4] - s[1] > 0.3, "out of shape in " + p);
            }
        }
    }

    @Test
    void theFarBirdIsAFewQuadsOfTheSameSpan() {
        List<float[]> seen = new ArrayList<>();
        CrowFar.draw(recording(seen), new PoseStack().last(), 0, 1, 0, 0);
        assertTrue(seen.size() <= 10 * 4);
        float[] s = bounds(seen);
        assertEquals(1.1, s[3] - s[0], 0.06);
        assertTrue(s[5] > 0.3, "it flies towards +z");
    }

    /** Least x, y, z and greatest x, y, z in blocks, y up from the ground. */
    private static float[] size(CrowModel<Entity> model, CrowPose pose) {
        model.pose(pose);
        PoseStack stack = new PoseStack();
        stack.translate(0, 24 / 16F, 0);
        stack.scale(1, -1, 1);
        List<float[]> seen = new ArrayList<>();
        model.root().render(stack, recording(seen), 0, 0);
        return bounds(seen);
    }

    private static float[] bounds(List<float[]> seen) {
        float[] out = {9, 9, 9, -9, -9, -9};
        for (float[] v : seen) for (int k = 0; k < 3; k++) {
            assertTrue(Float.isFinite(v[k]));
            out[k] = Math.min(out[k], v[k]);
            out[k + 3] = Math.max(out[k + 3], v[k]);
        }
        return out;
    }

    private static VertexConsumer recording(List<float[]> seen) {
        return new VertexConsumer() {
            @Override
            public VertexConsumer addVertex(float x, float y, float z) {
                seen.add(new float[] {x, y, z, 0, 0});
                return this;
            }

            @Override
            public VertexConsumer setColor(int r, int g, int b, int a) {
                return this;
            }

            @Override
            public VertexConsumer setUv(float u, float v) {
                seen.getLast()[3] = u;
                seen.getLast()[4] = v;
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
        };
    }
}
