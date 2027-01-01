package dev.apoc.mobs.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Intersectionf;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class BulwarkModelTest {
    private record Box(Matrix4f pose, ModelPart.Cube cube) {}

    @Test
    void neitherKneeShowsUnderThePlatesAsItWalks() {
        BulwarkRenderer.Model model = new BulwarkRenderer.Model();
        for (int step = -10; step <= 10; step++) {
            model.pose(60, 120, 0, step / 10F, true, false, false);
            Map<String, Box> boxes = new HashMap<>();
            model.root.visit(new PoseStack(), (pose, path, index, cube) -> {
                if (index == 0) boxes.put(path.substring(path.lastIndexOf('/') + 1), new Box(new Matrix4f(pose.pose()), cube));
            });
            covered(boxes.get("shin_left"), boxes.get("p31"));
            covered(boxes.get("shin_right"), boxes.get("p36"));
        }
    }

    /** From each corner of the glowing cube towards the viewer, in the lower plate's coordinates. */
    private static void covered(Box knee, Box plate) {
        Matrix4f inverse = new Matrix4f(plate.pose).invert();
        Vector3f front = inverse.transformDirection(new Vector3f(0, 0, -1));
        ModelPart.Cube k = knee.cube, p = plate.cube;
        Vector3f min = new Vector3f(p.minX, p.minY, p.minZ), max = new Vector3f(p.maxX, p.maxY, p.maxZ);
        for (float x : new float[] {k.minX, k.maxX}) for (float y : new float[] {k.minY, k.maxY}) for (float z : new float[] {k.minZ, k.maxZ}) {
            Vector3f corner = knee.pose.transformPosition(new Vector3f(x, y, z).div(16));
            assertTrue(Intersectionf.testRayAab(inverse.transformPosition(corner).mul(16), front, min, max));
        }
    }
}
