package dev.apoc.companion.client.wet;

import static org.junit.jupiter.api.Assertions.*;

import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.client.wet.Wetness.Material;
import dev.apoc.companion.geo.GeoJson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

class WetnessTest {
    @Test void towelLeavesClothesSkinAndUntouchedFurAlone() {
        Wetness state = new Wetness();
        for (int i = 0; i < 30; i++) state.tick(2, false, false);
        assertTrue(state.dampFur(false) && state.dampFur(true));
        for (int i = 0; i < 144; i++) state.groom(false);
        assertTrue(state.at(Material.FUR, 7) < .2f);
        assertEquals(1f, state.at(Material.FUR, 4));
        assertEquals(1f, state.at(Material.FABRIC, 7));
        assertEquals(1f, state.at(Material.SKIN, 7));
    }

    private static final Path ROOT = Path.of(System.getProperty("apoc.resources"), "assets/apoc_companion");

    private static Wetness soaked() {
        Wetness w = new Wetness();
        for (int i = 0; i < 21; i++) w.tick(2, false, false);
        return w;
    }

    @Test
    void waterlineAndShoreTrigger() {
        Wetness w = new Wetness();
        for (int i = 0; i < 60; i++) w.tick(.28, false, false);
        assertEquals(1, w.at(Material.SKIN, 0));
        assertEquals(0, w.at(Material.FABRIC, 3));
        assertEquals(0, w.at(Material.FUR, 8));
        w.tick(0, false, false);
        assertTrue(w.shoreTicks() > 100);
        w = soaked();
        assertEquals(1, w.at(Material.FUR, 8));
        w.tick(.3, false, false);
        w.tick(0, false, false);
        assertEquals(0, w.shoreTicks());
        w.tick(0, false, false);
        assertEquals(1, w.shoreTicks());
        assertFalse(new Wetness().active());
    }

    @Test
    void beadsEvaporateFirstThenSkinThenClothingThenFur() {
        Wetness w = soaked();
        for (int i = 1; i <= 2410; i++) {
            w.tick(0, false, false);
            if (i == 310) {
                assertEquals(0, w.beads(7));
                assertTrue(w.at(Material.SKIN, 7) > .5);
            }
            if (i == 810) {
                assertEquals(0, w.at(Material.SKIN, 5));
                assertTrue(w.at(Material.FABRIC, 5) > .4);
            }
            if (i == 1610) {
                assertEquals(0, w.at(Material.FABRIC, 5));
                assertTrue(w.at(Material.FUR, 5) > .3);
            }
        }
        assertFalse(w.active());
    }

    @Test
    void rainIsGradualAndFireSpeedsDrying() {
        Wetness w = new Wetness();
        for (int i = 0; i < 300; i++) w.tick(0, true, false);
        assertEquals(.5, w.at(Material.FUR, 8), .001);
        assertTrue(w.shoreTicks() > 100);
        for (int i = 0; i < 490; i++) w.tick(0, false, true);
        assertFalse(w.active());
    }

    @Test
    void everyModelHasBoundSurfacesAndLeavesFacialControlsAlone() throws Exception {
        for (String name : dev.apoc.companion.ModelFiles.all()) {
            String outfit = name.substring(name.lastIndexOf('_') + 1);
            Rig rig = new Rig(GeoJson.bake(GsonHelper.parse(Files.readString(ROOT.resolve("geo/" + name + ".geo.json")))));
            var file = GsonHelper.parse(Files.readString(ROOT.resolve("wetness/" + name + ".json")));
            var image = ImageIO.read(ROOT.resolve("textures/entity/" + name + ".png").toFile());
            var mask = new WetMask(image.getWidth(), image.getHeight(), image::getRGB);
            WetProfile p = WetProfile.read(rig, file, mask);
            int mixed = 0;
            for (var entry : p.tiles.entrySet()) {
                double area = 0;
                var tiles = entry.getValue();
                if (tiles.length > 1) mixed++;
                for (var tile : tiles) {
                    area += tile.w() * tile.h();
                    var verts = tile.vertices();
                    var v = entry.getKey().vertices();
                    for (var point : verts) {
                        assertTrue(Math.abs(point.position().distance(v[0].position())) <=
                                v[0].position().distance(v[2].position()) + 1e-4);
                    }
                }
                assertEquals(1, area, 1e-5);
            }
            if (outfit.equals("swim") || outfit.equals("beach")) assertTrue(mixed > 0, name);
            // Akari's knee shading and small highlights share the thigh UV with the leg openings.
            boolean honeySoda = name.equals("uzuki_akari_beach") || name.equals("uzuki_akari_swim");
            boolean surf = name.equals("makino_haru_beach") || name.equals("makino_haru_swim");
            boolean yui = name.startsWith("haibara_yui_");
            Set<Integer> tones = surf || yui ? Set.of(0xffe0cf, 0xffd5c8, 0xfff0df) : honeySoda ? Set.of(0xffe1d3, 0xffd5c8, 0xffefdd, 0xffe2d2, 0xffe3d9) : Set.of(0xffe1d3, 0xffe2d2, 0xffe3d9);
            Set<Integer> cloth = yui ? Set.of(0x396a53, 0x4d997f, 0x22645d, 0x86cdbc, 0x393440) : surf ? Set.of(0xee373c, 0xcb2537, 0x252942, 0x373855, 0xfff9ec, 0x20243d) : honeySoda ? Set.of(0x8dd5c9, 0x7bc8bd, 0xffd782) : Set.of(0x6aa9ea, 0x322b4c, 0x07808a, 0xcf2937);
            boolean reserve = name.startsWith("reserve_");
            if (reserve) {
                assertTrue(mixed > 0, name + " has no skin/cloth boundaries");
                assertNotNull(rig.bone("ClothMask"), name);
                assertNull(rig.bone("Respirator"), name);
                for (var cube : rig.bone("ClothMask").getCubes()) assertFalse(p.surfaces.containsKey(cube), name);
                var palette = new java.util.HashSet<Integer>();
                file.getAsJsonObject("mixed").getAsJsonArray("skinRGB")
                        .forEach(colour -> palette.add(Integer.parseInt(colour.getAsString(), 16)));
                tones = palette;
                if (outfit.equals("field")) {
                    assertNotNull(rig.bone("RightShortHem"), name);
                    assertNotNull(rig.bone("LeftShortHem"), name);
                }
            }
            // The reserve sheets declare their complete skin palette. Check all remaining body pixels as cloth.
            java.util.function.IntPredicate skin = tones::contains;
            java.util.function.IntPredicate fabric = reserve ? skin.negate() : cloth::contains;
            var checked = new java.util.ArrayList<>(List.of("UpperBody", "DownBody", "FieldTop", "ChestFront", "TrainingShell", "RightLeg", "LeftLeg", "SprintBack", "Midriff", "BeltLine"));
            if (reserve) checked.addAll(List.of("ChestFitEdge", "RightArm", "LeftArm", "RightForeArm", "LeftForeArm", "RightHand", "LeftHand",
                    "RightLowerLeg", "LeftLowerLeg", "RightShortHem", "LeftShortHem"));
            for (String bone : checked) {
                if (rig.bone(bone) == null) continue;
                for (var cube : rig.bone(bone).getCubes()) {
                    for (var quad : cube.quads()) {
                        if (quad == null) continue;
                        var tiles = p.tiles.get(quad);
                        if (tiles == null) {
                            verify(name + " " + bone, image, quad.vertices(), p.surfaces.get(cube), tones, fabric);
                        } else {
                            for (var tile : tiles) verify(name + " " + bone, image, tile.vertices(), tile.surface(), tones, fabric);
                        }
                    }
                }
            }
            if (yui) assertEquals(WetProfile.Response.GLIDER, p.response);
            if (name.startsWith("makino_haru_")) {
                assertEquals(WetProfile.Response.RETRIEVER, p.response, name);
                assertEquals(10, p.sections.size(), name);
                assertTrue(p.sections.containsKey(rig.bone("Tail10")), name);
            }
            if (name.startsWith("uzuki_akari_")) {
                assertEquals(WetProfile.Response.LOP, p.response, name);
                assertEquals(2, p.sections.size(), name);
                assertTrue(p.sections.containsKey(rig.bone("Tail")) && p.sections.containsKey(rig.bone("Tail5")), name);
            } else assertTrue(p.sections.size() >= 10, name);
            assertFalse(p.marks.isEmpty(), name);
            for (var mark : p.marks.values()) {
                assertTrue(mark.u() + mark.width() <= 1 && mark.v() + mark.height() <= 1);
            }
            for (var cube : rig.bone("Head").getCubes()) assertFalse(p.surfaces.containsKey(cube));
            for (Material material : Material.values())
                assertTrue(p.surfaces.values().stream().anyMatch(s -> s.material() == material), name + " " + material);
            WetPose.apply(rig, p, soaked(), 0, false, true, 1);
            assertEquals(1, rig.bone("Tail").getScaleX());
            assertEquals(0, rig.bone("Head").getRotY(), .001);
            file.addProperty("tailWidth", .1);
            assertThrows(IllegalArgumentException.class, () -> WetProfile.read(rig, file, mask));
        }
    }

    private static void verify(String name, java.awt.image.BufferedImage image,
                               dev.apoc.companion.geo.cache.object.GeoVertex[] vertices,
                               WetProfile.Surface surface, Set<Integer> tones, java.util.function.IntPredicate fabric) {
        float u0 = vertices[0].texU() * image.getWidth(), u1 = vertices[2].texU() * image.getWidth();
        float v0 = vertices[0].texV() * image.getHeight(), v1 = vertices[2].texV() * image.getHeight();
        int width = Math.max(1, Math.round(Math.abs(u1 - u0))), height = Math.max(1, Math.round(Math.abs(v1 - v0)));
        for (int i = 0; i < width; i++) {
            for (int j = 0; j < height; j++) {
                int x = (int) (u0 + (u1 - u0) * (i + .5F) / width);
                int y = (int) (v0 + (v1 - v0) * (j + .5F) / height);
                int rgb = image.getRGB(x, y) & 0xffffff;
                if (tones.contains(rgb)) assertEquals(Material.SKIN, surface.material(), name);
                if (fabric.test(rgb))
                    assertEquals(Material.FABRIC, surface.material(), name);
            }
        }
    }
}
