package dev.apoc.mobs.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.InfectedTypes;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import org.junit.jupiter.api.Test;

/**
 * The infected model's layers and textures (#88): the body and its outer layer share one sheet layout, the outer layer
 * is the body a little larger without the core, no two boxes draw from the same texels, the hood stays clear in front of
 * the core, and every infected has its four textures.
 */
class InfectedModelTest {
    private static final int SIZE = 64;
    private static final File TEXTURES = new File(System.getProperty("apoc.resources"), "assets/apoc_mobs/textures/entity/infected");
    private static final String[] PARTS = {"/body", "/body/head", "/body/right_arm", "/body/left_arm", "/right_leg", "/left_leg"};

    /** The outer layer has the body's parts, by the same names (so the same animations pose it), and no core. */
    @Test
    void theOuterLayerIsTheBodyWithoutTheCore() {
        ModelPart body = InfectedModel.createBodyLayer().bakeRoot(), outer = InfectedModel.createOuterLayer().bakeRoot();
        assertTrue(body.getChild("body").getChild("head").hasChild("core"));
        assertFalse(outer.getChild("body").getChild("head").hasChild("core"));
        for (String part : PARTS) {
            assertTrue(faces(InfectedModel.createOuterLayer()).stream().anyMatch(f -> f.part().equals(part)), "outer " + part);
        }
    }

    /**
     * The outer layer takes its pose from the body part by part ({@link OuterLayer#PARTS}): those must be all its parts,
     * and every bone an animation moves (the core aside, which the outer layer lacks).
     */
    @Test
    void theOuterLayerCopiesEveryPartThatMoves() throws IllegalAccessException {
        Set<String> copied = Set.of(OuterLayer.PARTS), parts = new HashSet<>();
        for (Face f : faces(InfectedModel.createOuterLayer())) parts.add(f.part().substring(f.part().lastIndexOf('/') + 1));
        assertEquals(parts, copied);
        int animations = 0;
        for (Field field : InfectedAnimations.class.getDeclaredFields()) {
            if (field.getType() != AnimationDefinition.class || !Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            animations++;
            for (String bone : ((AnimationDefinition) field.get(null)).boneAnimations().keySet()) {
                assertTrue(copied.contains(bone) || bone.equals("core"), field.getName() + " moves " + bone + ", which the outer layer does not copy");
            }
        }
        assertTrue(animations > 0);
    }

    /** Both layers lay their boxes out where they always were (the art is drawn to it): the core at 0,32. */
    @Test
    void bothLayersKeepTheSheetLayout() {
        Map<String, int[]> body = origins(InfectedModel.createBodyLayer()), outer = origins(InfectedModel.createOuterLayer());
        int[][] at = {{16, 16}, {0, 0}, {40, 16}, {32, 48}, {0, 16}, {16, 48}};
        for (int i = 0; i < PARTS.length; i++) {
            assertArrayEquals(at[i], body.get(PARTS[i]), PARTS[i]);
            assertArrayEquals(at[i], outer.get(PARTS[i]), "outer " + PARTS[i]);
        }
        assertArrayEquals(new int[] {0, 32}, body.get("/body/head/core"));
    }

    /**
     * An elite's crystals (design decision 40) hang off the right arm, so they follow it and go with it, are drawn from
     * the top right of the sheet (48,0 to 64,6) that the body leaves unused, and are not in the outer layer.
     */
    @Test
    void theCrystalsAreOnTheRightShoulder() {
        ModelPart arm = InfectedModel.createBodyLayer().bakeRoot().getChild("body").getChild("right_arm");
        assertTrue(arm.hasChild("crystals"));
        int boxes = 0;
        for (Face f : faces(InfectedModel.createBodyLayer())) {
            if (!f.part().startsWith("/body/right_arm/crystals/")) continue;
            boxes++;
            assertTrue(f.u0() >= 48 && f.u1() <= 64 && f.v0() >= 0 && f.v1() <= 6, f.part() + " draws from " + f.u0() + "," + f.v0());
        }
        assertEquals(3 * 6, boxes, "three crystals of six faces");
        assertFalse(InfectedModel.createOuterLayer().bakeRoot().getChild("body").getChild("right_arm").hasChild("crystals"));
    }

    /** No texel is drawn by two boxes of one layer: a painter can colour each face without it turning up elsewhere. */
    @Test
    void noTwoBoxesShareATexel() {
        for (LayerDefinition layer : new LayerDefinition[] {InfectedModel.createBodyLayer(), InfectedModel.createOuterLayer()}) {
            String[][] owner = new String[SIZE][SIZE];
            for (Face f : faces(layer)) {
                for (int v = f.v0(); v < f.v1(); v++) {
                    for (int u = f.u0(); u < f.u1(); u++) {
                        assertTrue(u >= 0 && u < SIZE && v >= 0 && v < SIZE, f.part() + " reaches off the sheet at " + u + "," + v);
                        String o = owner[v][u];
                        assertTrue(o == null || o.equals(f.part()), f.part() + " and " + o + " both draw texel " + u + "," + v);
                        owner[v][u] = f.part();
                    }
                }
            }
        }
    }

    /**
     * The hood's front lies in front of the core over exactly {@link InfectedModel#CORE_WINDOW}, and the core stands just
     * past it.
     */
    @Test
    void theCoreWindowIsWhereTheHoodCoversTheCore() {
        Face hood = front(InfectedModel.createOuterLayer(), "/body/head"), core = front(InfectedModel.createBodyLayer(), "/body/head/core");
        float ua = hood.uAt(core.x0()), ub = hood.uAt(core.x1()), va = hood.vAt(core.y0()), vb = hood.vAt(core.y1());
        int u0 = texel(Math.min(ua, ub), true), u1 = texel(Math.max(ua, ub), false);
        int v0 = texel(Math.min(va, vb), true), v1 = texel(Math.max(va, vb), false);
        assertArrayEquals(new int[] {u0, v0, u1 - u0 + 1, v1 - v0 + 1}, InfectedModel.CORE_WINDOW);
        assertTrue(core.z() < hood.z(), "the core stands past the hood");
        assertEquals(-4.5F, hood.z(), 1e-4F, "the hood stands half a pixel off the face");
    }

    /** Every outer layer shipped leaves the hood clear in front of the core, or it would hide the core and its glow. */
    @Test
    void outerLayersLeaveTheCoreClear() throws IOException {
        int[] w = InfectedModel.CORE_WINDOW;
        File[] files = TEXTURES.listFiles((dir, name) -> name.endsWith("_outer.png"));
        assertTrue(files != null && files.length > 0, "no outer layers in " + TEXTURES);
        for (File file : files) {
            BufferedImage img = ImageIO.read(file);
            for (int v = w[1]; v < w[1] + w[3]; v++) {
                for (int u = w[0]; u < w[0] + w[2]; u++) {
                    assertEquals(0, img.getRGB(u, v) >>> 24, file.getName() + " covers the core at " + u + "," + v);
                }
            }
        }
    }

    /** Each infected entity type has its own body, outer layer, glow and flash, as the renderer names them. */
    @Test
    void everyInfectedHasItsTextures() throws IOException {
        List<ResourceLocation> types = new ArrayList<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            if (InfectedTypes.archetypeOf(type) != null) types.add(BuiltInRegistries.ENTITY_TYPE.getKey(type));
        }
        assertFalse(types.isEmpty());
        for (ResourceLocation type : types) {
            InfectedRenderer.Textures t = InfectedRenderer.Textures.of(type);
            for (ResourceLocation texture : List.of(t.skin(), t.outer(), t.glow(), t.flash())) assertSheet(texture);
        }
        assertTrue(new File(TEXTURES, "cut.png").isFile(), "the crystal where a limb came off (Cuts) has no texture");
        assertFalse(new File(TEXTURES, "glow.png").exists(), "the shared glow is gone: each type has its own");
        assertFalse(new File(TEXTURES, "glow_flash.png").exists(), "the shared flash is gone: each type has its own");
    }

    /** Every strain shipped has a body, a glow and a flash for each of those it comes of, named as the renderer names them. */
    @Test
    void everyStrainHasItsTextures() throws IOException {
        File[] files = new File(System.getProperty("apoc.resources"), "data/apoc_mobs/apoc_mobs/strain").listFiles();
        assertTrue(files != null && files.length > 0, "no strains");
        for (File file : files) {
            ResourceLocation strain = ApocMobs.id(file.getName().replace(".json", ""));
            for (var entity : com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(file.toPath())).getAsJsonObject().getAsJsonArray("entities")) {
                InfectedRenderer.Textures t = InfectedRenderer.Textures.of(ResourceLocation.parse(entity.getAsString()), strain);
                for (ResourceLocation texture : List.of(t.skin(), t.outer(), t.glow(), t.flash())) assertSheet(texture);
            }
        }
    }

    private static void assertSheet(ResourceLocation texture) throws IOException {
        assertEquals(ApocMobs.MODID, texture.getNamespace());
        File file = new File(TEXTURES.getParentFile().getParentFile().getParentFile(), texture.getPath());
        assertTrue(file.isFile(), "missing " + texture);
        BufferedImage img = ImageIO.read(file);
        assertEquals(SIZE, img.getWidth(), texture + " width");
        assertEquals(SIZE, img.getHeight(), texture + " height");
    }

    /** Where each box starts on the sheet: its side faces start at the origin's u, its top and bottom at its v. */
    private static Map<String, int[]> origins(LayerDefinition layer) {
        Map<String, int[]> origins = new HashMap<>();
        for (Face f : faces(layer)) origins.merge(f.part(), new int[] {f.u0(), f.v0()}, (a, b) -> new int[] {Math.min(a[0], b[0]), Math.min(a[1], b[1])});
        return origins;
    }

    /** The first texel a face covers when {@code start}, else the last. */
    private static int texel(float u, boolean start) {
        return start ? (int) Math.floor(u * SIZE + 1e-3) : (int) Math.ceil(u * SIZE - 1e-3) - 1;
    }

    private static Face front(LayerDefinition layer, String part) {
        return faces(layer).stream().filter(f -> f.part().equals(part) && f.nz() < -0.5F).findFirst().orElseThrow();
    }

    /** Every face of every box, as the model draws it at rest. */
    private static List<Face> faces(LayerDefinition layer) {
        ModelPart root = layer.bakeRoot();
        Recorder recorder = new Recorder();
        root.visit(new PoseStack(), (pose, path, index, cube) -> {
            recorder.part = path;
            cube.compile(pose, recorder, 0, 0, -1);
        });
        return recorder.faces;
    }

    /** A face: the part that draws it, its texels (end exclusive), its extent in model space and its normal's z. */
    record Face(String part, int u0, int v0, int u1, int v1, float[] xs, float[] ys, float[] us, float[] vs, float z, float nz) {
        float x0() { return Math.min(Math.min(xs[0], xs[1]), Math.min(xs[2], xs[3])); }
        float x1() { return Math.max(Math.max(xs[0], xs[1]), Math.max(xs[2], xs[3])); }
        float y0() { return Math.min(Math.min(ys[0], ys[1]), Math.min(ys[2], ys[3])); }
        float y1() { return Math.max(Math.max(ys[0], ys[1]), Math.max(ys[2], ys[3])); }

        /** The u this face shows at model x (the face is a rectangle, u runs along x). */
        float uAt(float x) {
            int a = argMin(xs), b = argMax(xs);
            return us[a] + (x - xs[a]) / (xs[b] - xs[a]) * (us[b] - us[a]);
        }

        /** The v this face shows at model y. */
        float vAt(float y) {
            int a = argMin(ys), b = argMax(ys);
            return vs[a] + (y - ys[a]) / (ys[b] - ys[a]) * (vs[b] - vs[a]);
        }

        private static int argMin(float[] a) {
            int i = 0;
            for (int j = 1; j < a.length; j++) if (a[j] < a[i]) i = j;
            return i;
        }

        private static int argMax(float[] a) {
            int i = 0;
            for (int j = 1; j < a.length; j++) if (a[j] > a[i]) i = j;
            return i;
        }
    }

    /** Takes the quads a cube draws and keeps each as a {@link Face}. */
    private static final class Recorder implements VertexConsumer {
        final List<Face> faces = new ArrayList<>();
        String part;
        private final float[] xs = new float[4], ys = new float[4], us = new float[4], vs = new float[4];
        private float z, nz;
        private int n = -1;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            n++;
            // Model space is in blocks here; keep pixels, as the model is written.
            xs[n] = x * 16;
            ys[n] = y * 16;
            this.z = z * 16;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            us[n] = u;
            vs[n] = v;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            nz = z;
            if (n == 3) {
                float uMin = Math.min(Math.min(us[0], us[1]), Math.min(us[2], us[3])), uMax = Math.max(Math.max(us[0], us[1]), Math.max(us[2], us[3]));
                float vMin = Math.min(Math.min(vs[0], vs[1]), Math.min(vs[2], vs[3])), vMax = Math.max(Math.max(vs[0], vs[1]), Math.max(vs[2], vs[3]));
                faces.add(new Face(part, texel(uMin, true), texel(vMin, true), texel(uMax, false) + 1, texel(vMax, false) + 1,
                        xs.clone(), ys.clone(), us.clone(), vs.clone(), this.z, nz));
                n = -1;
            }
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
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
    }
}
