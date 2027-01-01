package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import dev.apoc.companion.client.fit.BodyFit;
import dev.apoc.companion.client.fit.Covers;
import dev.apoc.companion.client.fit.FittedMesh;
import dev.apoc.companion.client.fit.PlayerPart;
import dev.apoc.companion.client.fit.TextureMask;
import dev.apoc.companion.client.render.ArmourFits;
import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.GeoJson;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.client.GearModels;
import java.awt.image.BufferedImage;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

/**
 * apoc-gear's pieces on her and what of her they hide ({@link Covers}, as {@link ArmourFits} hands them over): a backpack
 * hides nothing of hers, alone or over chest armour; chest armour still hides the top it covers. Pieces as apoc-gear
 * models them, with their own textures (what is clear covers nothing), in each of the fits a rig or a backpack has over
 * what is worn on the chest.
 */
class GearCoversTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));
    private static final Path GEAR_TEXTURES = RESOURCES.resolve("../../../../apoc-gear/src/main/resources/assets/apoc_gear/textures/models/gear").normalize();
    private static final List<String> FITS = List.of("", "_over", "_heavy", "_bulky");
    private static final List<String> BACKPACKS = List.of("daypack", "hiking_pack");

    private static Rig rig() throws Exception {
        return rig(Outfit.FIELD.model());
    }

    private static Rig rig(String model) throws Exception {
        try (Reader r = Files.newBufferedReader(RESOURCES.resolve("assets/apoc_companion/geo/" + model + ".geo.json"))) {
            JsonObject json = GsonHelper.parse(r);
            return new Rig(GeoJson.bake(json));
        }
    }

    private static Map<String, Integer> index(Rig rig) {
        Map<String, Integer> index = new LinkedHashMap<>();
        for (String name : rig.bones().keySet()) index.put(name, index.size());
        return index;
    }

    /** apoc-gear's piece {@code name}, worn on her body, as drawn on her: its mesh, its texture's mask, and whether it covers. */
    private static ArmourFits.Piece piece(Rig rig, Map<String, Integer> index, String name, GearSlot slot) throws Exception {
        BodyFit fit = BodyFit.of(rig);
        FittedMesh mesh = ArmourFits.gearMesh(GearModels.createLayer(name).bakeRoot(), true,
                slot == GearSlot.BACKPACK ? fit.forBackpack(rig) : fit, index);
        return new ArmourFits.Piece(mesh, List.of(), List.of(mask(name)), ArmourFits.covers(slot));
    }

    /** The texture of apoc-gear's piece {@code name}: which texels are painted. */
    private static TextureMask mask(String name) throws Exception {
        BufferedImage image = ImageIO.read(GEAR_TEXTURES.resolve(name + ".png").toFile());
        boolean[] painted = new boolean[image.getWidth() * image.getHeight()];
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) painted[y * image.getWidth() + x] = (image.getRGB(x, y) >>> 24) > 16;
        }
        return new TextureMask(image.getWidth(), image.getHeight(), painted);
    }

    /** Vanilla's chest armour on her (its model, grown as armour is), painted all over. */
    private static ArmourFits.Piece chestArmour(Rig rig, Map<String, Integer> index) {
        ModelPart root = LayerDefinition.create(HumanoidModel.createMesh(new CubeDeformation(1.0F), 0), 64, 32).bakeRoot();
        HumanoidModel<?> model = new HumanoidModel<>(root);
        Map<PlayerPart, List<ModelPart>> parts = new EnumMap<>(PlayerPart.class);
        parts.put(PlayerPart.BODY, List.of(model.body));
        parts.put(PlayerPart.LEFT_ARM, List.of(model.leftArm));
        parts.put(PlayerPart.RIGHT_ARM, List.of(model.rightArm));
        return new ArmourFits.Piece(FittedMesh.build(parts, BodyFit.of(rig), index), List.of(), List.of(), true);
    }

    /**
     * A backpack alone hides nothing of hers, in any of its fits. Its faces do lie across her top's cubes (taken as covering,
     * they hide some): that is what hid them before.
     */
    @Test
    void aBackpackHidesNothingOfHers() throws Exception {
        Rig rig = rig();
        Map<String, Integer> index = index(rig);
        Covers covers = new Covers(rig, index);
        int cutThrough = 0;
        for (String backpack : BACKPACKS) {
            for (String fit : FITS) {
                ArmourFits.Piece piece = piece(rig, index, backpack + fit, GearSlot.BACKPACK);
                Set<GeoCube> hidden = covers.hidden(ArmourFits.coverings(List.of(piece)), false);
                assertTrue(hidden.isEmpty(), backpack + fit + " hid " + hidden.size() + " of her cubes: " + names(rig, hidden));
                ArmourFits.Piece asIfCovering = new ArmourFits.Piece(piece.mesh(), piece.layers(), piece.masks(), true);
                cutThrough += covers.hidden(ArmourFits.coverings(List.of(asIfCovering)), false).size();
            }
        }
        assertTrue(cutThrough > 0, "no backpack lies across anything of hers: this test tests nothing");
    }

    /** Over chest armour, a backpack changes nothing: what the armour hides (the top poking through it), and no more. */
    @Test
    void chestArmourStillHidesHerTopUnderABackpack() throws Exception {
        Rig rig = rig();
        Map<String, Integer> index = index(rig);
        Covers covers = new Covers(rig, index);
        ArmourFits.Piece chest = chestArmour(rig, index);
        Set<GeoCube> alone = covers.hidden(ArmourFits.coverings(List.of(chest)), false);
        assertTrue(all(rig, "FieldTop").stream().anyMatch(alone::contains), "chest armour left her top poking through it");
        for (String backpack : BACKPACKS) {
            Set<GeoCube> both = covers.hidden(ArmourFits.coverings(List.of(chest, piece(rig, index, backpack + "_over", GearSlot.BACKPACK))), false);
            assertEquals(alone, both, "a " + backpack + " over chest armour changed what is hidden: " + names(rig, both));
        }
    }

    /**
     * A rig covers her chest, as chest armour does: what it hides of hers is her top and its trim, nothing else (not her
     * body, arms, head, hair or tail), whatever rig and fit.
     */
    @Test
    void aRigHidesOnlyHerTop() throws Exception {
        Rig rig = rig();
        Map<String, Integer> index = index(rig);
        Covers covers = new Covers(rig, index);
        List<GeoCube> top = new ArrayList<>(all(rig, "FieldTop"));
        for (String name : GearModels.LAYERS) {
            if (BACKPACKS.stream().anyMatch(name::startsWith) || !name.contains("rig") && !name.contains("vest")) continue;
            Set<GeoCube> hidden = covers.hidden(ArmourFits.coverings(List.of(piece(rig, index, name, GearSlot.RIG))), false);
            List<String> other = new ArrayList<>();
            for (GeoCube c : hidden) if (!top.contains(c)) other.add(bone(rig, c));
            assertTrue(other.isEmpty(), name + " hid what is not her top: " + other);
        }
        assertFalse(ArmourFits.covers(GearSlot.BACKPACK), "a backpack covers her");
        assertTrue(ArmourFits.covers(GearSlot.RIG), "a rig covers nothing of her");
    }

    @Test
    void akariKeepsHerSleevesAndTailUnderGearAndTucksHerEarsUnderAHelmet() throws Exception {
        for (String model : List.of("uzuki_akari_field", "uzuki_akari_beach", "uzuki_akari_swim")) {
            Rig rig = rig(model);
            var index = index(rig);
            var covers = new Covers(rig, index);
            var pack = piece(rig, index, "hiking_pack_over", GearSlot.BACKPACK);
            assertTrue(covers.hidden(ArmourFits.coverings(List.of(pack)), false).isEmpty(), model);
            var layers = ArmourFits.coverings(List.of(chestArmour(rig, index), pack));
            var hidden = covers.hidden(layers, false);
            assertTrue(all(rig, "FieldTop").stream().anyMatch(hidden::contains), model);
            var hatOnly = covers.hidden(List.of(), true);
            assertTrue(hatOnly.containsAll(all(rig, "Ear")), model);
            assertNotNull(rig.bone("ChestFitEdge"), model);
            for (String trim : rig.bones().keySet()) {
                if (!trim.startsWith("ChestFit")) continue;
                assertTrue(hidden.containsAll(all(rig, trim)), model + " " + trim + " shows through the chestplate");
                assertTrue(all(rig, trim).stream().noneMatch(hatOnly::contains), model + " " + trim);
            }
            for (String bone : List.of("Ear", "Arm", "Tail", "DownBody")) {
                assertTrue(all(rig, bone).stream().noneMatch(hidden::contains), model + " " + bone);
            }
            var helmet = covers.hidden(layers, true);
            assertTrue(helmet.containsAll(all(rig, "Ear")), model);
            assertTrue(all(rig, "Tail").stream().noneMatch(helmet::contains), model);
        }
    }

    @Test
    void haruTucksInTheWhistleUnderArmourButKeepsHerTailAndEarsWithAPack() throws Exception {
        Rig rig = rig("makino_haru_field");
        var index = index(rig);
        var covers = new Covers(rig, index);
        var pack = piece(rig, index, "hiking_pack_over", GearSlot.BACKPACK);
        var packOnly = covers.hidden(ArmourFits.coverings(List.of(pack)), false);
        var armour = covers.hidden(ArmourFits.coverings(List.of(chestArmour(rig, index), pack)), false);
        for (String name : List.of("ChestFitLanyard", "ChestFitWhistle", "ChestFitEdge")) {
            assertTrue(all(rig, name).stream().noneMatch(packOnly::contains), name);
            assertTrue(armour.containsAll(all(rig, name)), name);
        }
        for (String name : List.of("Tail", "Ear", "Pony1")) {
            assertTrue(all(rig, name).stream().noneMatch(armour::contains), name);
        }
        assertTrue(covers.hidden(List.of(), true).containsAll(all(rig, "Ear")));
    }

    @Test
    void haruCanSwimInGearWithoutLosingHerPonytailOrTail() throws Exception {
        for (String model : List.of("makino_haru_beach", "makino_haru_swim")) {
            Rig rig = rig(model);
            var index = index(rig);
            var covers = new Covers(rig, index);
            var pack = piece(rig, index, "hiking_pack_over", GearSlot.BACKPACK);
            var packOnly = covers.hidden(ArmourFits.coverings(List.of(pack)), false);
            var armour = covers.hidden(ArmourFits.coverings(List.of(chestArmour(rig, index), pack)), false);
            var trims = model.endsWith("_beach") ? List.of("ChestFitEdge", "ChestFitVest", "ChestFitLeftWing",
                    "ChestFitRightWing", "ChestFitWhistle", "VestBack", "DryPouch") : List.of("ChestFitEdge");
            for (String trim : trims) {
                assertFalse(all(rig, trim).isEmpty());
                assertTrue(all(rig, trim).stream().noneMatch(packOnly::contains), model + " " + trim);
                assertTrue(armour.containsAll(all(rig, trim)), model + " " + trim);
            }
            for (String name : List.of("Tail", "Ear", "Pony1"))
                assertTrue(all(rig, name).stream().noneMatch(armour::contains), name);
            var helmet = covers.hidden(List.of(), true);
            assertTrue(helmet.containsAll(all(rig, "Ear")));
            assertTrue(all(rig, "Tail").stream().noneMatch(helmet::contains));
        }
    }

    @Test
    void packsClearTailRootsInEveryArmourFit() throws Exception {
        for (String model : List.of("makino_haru_beach", "makino_haru_swim", "makino_haru_field", "haibara_yui_beach", "haibara_yui_swim", "haibara_yui_field",
            "reserve_assault_field", "reserve_marksman_field", "reserve_support_field", "reserve_medic_field",
            "reserve_breacher_field", "reserve_scout_field", "reserve_reclaimer_field")) {
            Rig rig = rig(model);
            var index = index(rig);
            var rest = new org.joml.Matrix4f[index.size()];
            Covers.restMatrices(rig).forEach((name, pose) -> rest[index.get(name)] = pose);
            float tail = rig.bone("Tail").getPivotY();
            var point = new org.joml.Vector3f();
            for (String pack : BACKPACKS) for (String fit : FITS) {
                var mesh = piece(rig, index, pack + fit, GearSlot.BACKPACK).mesh();
                assertTrue(mesh.quads() > 0);
                float lowest = Float.MAX_VALUE;
                for (int q = 0; q < mesh.quads(); q++) for (int corner = 0; corner < 4; corner++) {
                    mesh.restCorner(q, corner, rest, point);
                    lowest = Math.min(lowest, point.y);
                }
                assertTrue(lowest > tail + 1, model + " " + pack + fit + " at " + lowest);
            }
        }
    }

    private static List<GeoCube> all(Rig rig, String bone) {
        List<GeoCube> out = new ArrayList<>();
        collect(rig.bone(bone), out);
        return out;
    }

    private static void collect(GeoBone bone, List<GeoCube> out) {
        out.addAll(bone.getCubes());
        for (GeoBone child : bone.getChildBones()) collect(child, out);
    }

    private static List<String> names(Rig rig, Set<GeoCube> cubes) {
        List<String> out = new ArrayList<>();
        for (GeoCube c : cubes) out.add(bone(rig, c));
        return out;
    }

    /** The bone {@code cube} is of. */
    private static String bone(Rig rig, GeoCube cube) {
        for (GeoBone b : rig.bones().values()) if (b.getCubes().contains(cube)) return b.getName();
        return "?";
    }
}
