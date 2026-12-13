package dev.apoc.guns.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * Verifies every generated 3D ballistic body armour model bakes cleanly, keeps 0.5x shell scaling, places shoulder
 * pauldrons only on full-protection heavy armours, ships its 128x128 texture and 16x16 icon, and has zero coplanar
 * overlapping quads that would z-fight under RenderType.armorCutoutNoCull.
 */
class ArmourModelsTest {
    private static final Set<String> WITH_ARMS = Set.of("iotv_armor", "heavy_armor");
    private static final Set<String> WITH_PLACARD = Set.of("police_vest", "press_vest");

    @Test
    void everyModelBakesAndHasAssets() {
        assertEquals(12, ArmourModels.THREE_D.size());
        for (String name : ArmourModels.THREE_D) {
            ModelPart root = ArmourModels.createLayer(name).bakeRoot();
            ArmourModels.WornModel model = new ArmourModels.WornModel(root);
            ModelPart bodyShell = model.body.getChild("shell");
            assertEquals(0.5F, bodyShell.xScale);
            assertEquals(0.5F, bodyShell.yScale);
            assertEquals(0.5F, bodyShell.zScale);

            boolean hasPlacard = WITH_PLACARD.contains(name);
            assertEquals(hasPlacard, bodyShell.hasChild("placard"), name + " placard");
            if (hasPlacard) {
                ModelPart placard = bodyShell.getChild("placard");
                assertEquals(0.5F, placard.xScale);
                assertEquals(0.5F, placard.yScale);
                assertEquals(0.5F, placard.zScale);
            }

            boolean hasArms = WITH_ARMS.contains(name);
            assertEquals(hasArms, model.leftArm.hasChild("shell"), name + " leftArm shell");
            assertEquals(hasArms, model.rightArm.hasChild("shell"), name + " rightArm shell");
            if (hasArms) {
                assertFalse(model.leftArm.getChild("shell").isEmpty(), name + " leftArm cubes");
                assertFalse(model.rightArm.getChild("shell").isEmpty(), name + " rightArm cubes");
            }
            assertTrue(model.leftLeg.isEmpty(), name + " leftLeg empty");
            assertTrue(model.rightLeg.isEmpty(), name + " rightLeg empty");

            assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/textures/models/armor/" + name + ".png"),
                    "missing worn texture for " + name);
            assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/textures/item/" + name + ".png"),
                    "missing item icon for " + name);
            assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/models/item/" + name + ".json"),
                    "missing item model for " + name);
        }
    }

    @Test
    void noModelHasCoplanarOverlappingQuads() {
        List<String> failures = new ArrayList<>();
        for (String name : ArmourModels.THREE_D) {
            ModelPart root = ArmourModels.createLayer(name).bakeRoot();
            ArmourModels.WornModel model = new ArmourModels.WornModel(root);
            model.young = false;
            model.setAllVisible(false);
            model.body.visible = true;
            model.leftArm.visible = true;
            model.rightArm.visible = true;

            QuadCollector collector = new QuadCollector();
            model.renderToBuffer(new PoseStack(), collector, 0, 0, -1);
            List<Quad> quads = collector.finish();
            assertFalse(quads.isEmpty(), name + " emitted no quads");

            for (int i = 0; i < quads.size(); i++) {
                Quad a = quads.get(i);
                for (int j = i + 1; j < quads.size(); j++) {
                    Quad b = quads.get(j);
                    if (Math.abs(a.normal.dot(b.normal)) <= 0.9995F) continue;
                    float planeDist = Math.abs(a.normal.dot(new Vector3f(b.v[0]).sub(a.v[0])));
                    if (planeDist >= 0.008F) continue;
                    float overlap = coplanarOverlapArea(a, b);
                    if (overlap >= 1e-5F) {
                        failures.add(String.format(Locale.ROOT,
                                "%s quads #%d & #%d (planeDist=%.5f, overlap=%.5f): %s vs %s",
                                name, i, j, planeDist, overlap, a.summary(), b.summary()));
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), () -> "Coplanar overlapping quads:\n" + String.join("\n", failures));
    }

    private static float coplanarOverlapArea(Quad a, Quad b) {
        Vector3f ref = Math.abs(a.normal.x) < 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        Vector3f u = new Vector3f(ref).cross(a.normal).normalize();
        Vector3f v = new Vector3f(a.normal).cross(u).normalize();
        List<Vector2f> polyA = ensureCcw(project(a, u, v));
        List<Vector2f> polyB = ensureCcw(project(b, u, v));
        List<Vector2f> clipped = polyA;
        for (int i = 0; i < polyB.size() && !clipped.isEmpty(); i++) {
            Vector2f edgeStart = polyB.get(i);
            Vector2f edgeEnd = polyB.get((i + 1) % polyB.size());
            clipped = clipAgainstEdge(clipped, edgeStart, edgeEnd);
        }
        return polygonArea(clipped);
    }

    private static List<Vector2f> project(Quad q, Vector3f u, Vector3f v) {
        List<Vector2f> pts = new ArrayList<>(4);
        for (Vector3f p : q.v) pts.add(new Vector2f(p.dot(u), p.dot(v)));
        return pts;
    }

    private static List<Vector2f> ensureCcw(List<Vector2f> poly) {
        if (signedArea(poly) >= 0) return poly;
        List<Vector2f> reversed = new ArrayList<>(poly.size());
        for (int i = poly.size() - 1; i >= 0; i--) reversed.add(poly.get(i));
        return reversed;
    }

    private static List<Vector2f> clipAgainstEdge(List<Vector2f> subject, Vector2f a, Vector2f b) {
        List<Vector2f> out = new ArrayList<>();
        Vector2f prev = subject.getLast();
        boolean prevIn = cross(a, b, prev) >= -1e-6F;
        for (Vector2f curr : subject) {
            boolean currIn = cross(a, b, curr) >= -1e-6F;
            if (currIn != prevIn) {
                out.add(intersect(prev, curr, a, b));
            }
            if (currIn) {
                out.add(curr);
            }
            prev = curr;
            prevIn = currIn;
        }
        return out;
    }

    private static Vector2f intersect(Vector2f p1, Vector2f p2, Vector2f a, Vector2f b) {
        float x1 = p1.x, y1 = p1.y, x2 = p2.x, y2 = p2.y;
        float x3 = a.x, y3 = a.y, x4 = b.x, y4 = b.y;
        float denom = (x1 - x2) * (y3 - y4) - (y1 - y2) * (x3 - x4);
        if (Math.abs(denom) < 1e-8F) return new Vector2f(p2);
        float c1 = x1 * y2 - y1 * x2;
        float c2 = x3 * y4 - y3 * x4;
        return new Vector2f(
                (c1 * (x3 - x4) - (x1 - x2) * c2) / denom,
                (c1 * (y3 - y4) - (y1 - y2) * c2) / denom);
    }

    private static float cross(Vector2f a, Vector2f b, Vector2f p) {
        return (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x);
    }

    private static float signedArea(List<Vector2f> poly) {
        float sum = 0;
        for (int i = 0; i < poly.size(); i++) {
            Vector2f a = poly.get(i);
            Vector2f b = poly.get((i + 1) % poly.size());
            sum += a.x * b.y - b.x * a.y;
        }
        return 0.5F * sum;
    }

    private static float polygonArea(List<Vector2f> poly) {
        return poly.size() < 3 ? 0.0F : Math.abs(signedArea(poly));
    }

    private record Quad(Vector3f[] v, Vector3f normal) {
        static Quad of(Vector3f[] v) {
            Vector3f e1 = new Vector3f(v[1]).sub(v[0]);
            Vector3f e2 = new Vector3f(v[2]).sub(v[0]);
            Vector3f normal = e1.cross(e2).normalize();
            return new Quad(v, normal);
        }

        String summary() {
            Vector3f min = new Vector3f(v[0]);
            Vector3f max = new Vector3f(v[0]);
            for (int i = 1; i < 4; i++) {
                min.min(v[i]);
                max.max(v[i]);
            }
            return String.format(Locale.ROOT, "[%.3f..%.3f, %.3f..%.3f, %.3f..%.3f n=(%.2f,%.2f,%.2f)]",
                    min.x, max.x, min.y, max.y, min.z, max.z, normal.x, normal.y, normal.z);
        }
    }

    private static final class QuadCollector implements VertexConsumer {
        private final List<Quad> quads = new ArrayList<>();
        private final Vector3f[] current = new Vector3f[4];
        private int count = 0;

        List<Quad> finish() {
            assertEquals(0, this.count, "incomplete quad vertex stream");
            return this.quads;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.current[this.count++] = new Vector3f(x * 16.0F, y * 16.0F, z * 16.0F);
            if (this.count == 4) {
                this.quads.add(Quad.of(this.current.clone()));
                this.count = 0;
            }
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int packedOverlay, int packedLight,
                              float nx, float ny, float nz) {
            addVertex(x, y, z);
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float nx, float ny, float nz) { return this; }
    }
}
