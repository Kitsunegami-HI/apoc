package dev.apoc.companion.client.wet;

import static org.junit.jupiter.api.Assertions.*;

import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.client.wet.Wetness.Material;
import dev.apoc.companion.geo.GeoJson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

class WetnessTest {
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
        for (String actor : List.of("senryou", "nekoyashiki", "kosaka_akane", "kotoba")) {
            for (String outfit : List.of("beach", "swim", "shop", "field")) {
                String name = actor + "_" + outfit;
                Rig rig = new Rig(GeoJson.bake(GsonHelper.parse(Files.readString(ROOT.resolve("geo/" + name + ".geo.json")))));
                var file = GsonHelper.parse(Files.readString(ROOT.resolve("wetness/" + name + ".json")));
                WetProfile p = WetProfile.read(rig, file);
                assertTrue(p.sections.size() >= 10, name);
                assertFalse(p.marks.isEmpty(), name);
                for (var mark : p.marks.values()) {
                    assertTrue(mark.u() + mark.width() <= 1 && mark.v() + mark.height() <= 1);
                }
                for (var cube : rig.bone("Head").getCubes()) assertFalse(p.surfaces.containsKey(cube));
                for (Material material : Material.values())
                    assertTrue(p.surfaces.values().stream().anyMatch(s -> s.material() == material), name);
                WetPose.apply(rig, p, soaked(), 0, false, true, 1);
                assertEquals(1, rig.bone("Tail").getScaleX());
                assertEquals(0, rig.bone("Head").getRotY(), .001);
                file.addProperty("tailWidth", .1);
                assertThrows(IllegalArgumentException.class, () -> WetProfile.read(rig, file));
            }
        }
    }
}
