package dev.apoc.guns.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.imageio.ImageIO;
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
    private static final Set<String> HELMETS = Set.of(
            "bump_helmet", "riot_helmet", "steel_helmet",
            "kevlar_helmet", "press_helmet", "6b47_helmet",
            "combat_helmet", "exfil_helmet", "mich_helmet", "zsh_helmet",
            "bastion_helmet", "altyn_helmet", "maska_helmet",
            "ushanka_hat", "tactical_cap", "backwards_cap", "blue_beret", "red_beret",
            "ghillie_hood",
            "black_fox_helmet", "kirara_helmet", "juggernaut_plate_helmet", "sniper_hood",
            "nikita_skull_mask", "vyacheslav_bandana", "anton_recon_boonie");
    private static final Set<String> PANTS = Set.of(
            "ghillie_pants",
            "combat_pants_black", "combat_pants_tan", "combat_pants_emr", "police_pants_navy",
            "gorka_pants", "tactical_jeans", "tracksuit_pants",
            "juggernaut_plate_pants", "sniper_pants");
    private static final Set<String> BOOTS = Set.of(
            "ghillie_boots",
            "combat_boots_black", "combat_boots_tan", "jungle_boots", "work_boots", "tactical_sneakers",
            "juggernaut_plate_boots");
    private static final Set<String> CHESTS = Set.of(
            "soft_vest", "module_3m", "6b2_vest", "police_vest", "press_vest",
            "6b23_armor", "jpc_carrier", "plate_carrier", "6b45_armor", "slick_carrier",
            "iotv_armor", "heavy_armor",
            "ghillie_jacket",
            "black_fox_armor", "kirara_armor", "red_phosphorus_6b23", "juggernaut_plate_armor", "sniper_cloak",
            "nikita_assault_carrier", "vyacheslav_grenadier_armor", "anton_recon_carrier");
    private static final Set<String> WITH_ARMS = Set.of(
            "iotv_armor", "heavy_armor",
            "ghillie_jacket",
            "black_fox_armor", "juggernaut_plate_armor", "sniper_cloak",
            "vyacheslav_grenadier_armor");
    private static final Set<String> PATTERNED = Set.of(
            "ghillie_hood", "ghillie_jacket", "ghillie_pants", "ghillie_boots",
            "sniper_hood", "sniper_cloak", "sniper_pants");
    private static final List<String> BIOME_PATTERNS = List.of("desert", "snow");
    private static final Set<String> WITH_HEAD_PLACARD = Set.of("press_helmet", "kirara_helmet");
    private static final Set<String> WITH_BODY_PLACARD = Set.of("police_vest", "press_vest", "kirara_armor");

    private static final Set<String> FIELD_HELMETS = Set.of("bump_helmet", "riot_helmet", "steel_helmet",
            "kevlar_helmet", "press_helmet", "6b47_helmet", "combat_helmet", "exfil_helmet", "mich_helmet",
            "zsh_helmet", "bastion_helmet", "altyn_helmet", "maska_helmet", "ghillie_hood", "sniper_hood");

    private static final Set<String> FIELD_VESTS = Set.of("soft_vest", "module_3m", "6b2_vest", "police_vest",
            "press_vest", "6b23_armor", "jpc_carrier", "plate_carrier", "6b45_armor", "slick_carrier",
            "iotv_armor", "heavy_armor", "ghillie_jacket", "sniper_cloak");

    private static JsonObject itemModel(String name) throws IOException {
        try (var data = ArmourModelsTest.class.getResourceAsStream("/assets/apoc_guns/models/item/" + name + ".json")) {
            assertNotNull(data, name);
            return JsonParser.parseReader(new InputStreamReader(data, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void inventoryAndHandSelectTheSameLook() throws IOException {
        int looks = 0;
        Set<String> icons = new HashSet<>();
        List<String> failures = new ArrayList<>();
        for (String name : ArmourModels.THREE_D) {
            if (!FIELD_HELMETS.contains(name) && !FIELD_VESTS.contains(name) && !PATTERNED.contains(name)) continue;
            String slot = HELMETS.contains(name) ? "head" : CHESTS.contains(name) ? "chest" : PANTS.contains(name) ? "legs" : "feet";
            assertEquals("minecraft:builtin/entity", itemModel("armour_" + slot).get("parent").getAsString());
            var base = itemModel(name);
            var model = ArmourItemRenderer.bake(name);
            var quads = new QuadCollector();
            model.renderToBuffer(new PoseStack(), quads, 0, 0, -1);
            var faces = quads.finish();
            assertFalse(faces.isEmpty(), name);
            checkCoplanar(name, faces, failures);
            for (int i = 0; i <= (PATTERNED.contains(name) ? BIOME_PATTERNS.size() : 0); i++) {
                String id = i == 0 ? name : name + "_" + BIOME_PATTERNS.get(i - 1);
                if (i > 0) {
                    var entry = base.getAsJsonArray("overrides").get(i - 1).getAsJsonObject();
                    assertEquals(i, entry.getAsJsonObject("predicate").get("apoc_guns:pattern").getAsInt(), id);
                    assertEquals("apoc_guns:item/" + id, entry.get("model").getAsString());
                }
                var item = itemModel(id);
                assertEquals("neoforge:separate_transforms", item.get("loader").getAsString());
                assertEquals("apoc_guns:item/" + id, item.getAsJsonObject("base").getAsJsonObject("textures")
                        .get("layer0").getAsString());
                for (String view : List.of("firstperson_lefthand", "firstperson_righthand", "thirdperson_lefthand",
                        "thirdperson_righthand", "ground", "fixed")) {
                    assertEquals("apoc_guns:item/armour_" + slot, item.getAsJsonObject("perspectives")
                            .getAsJsonObject(view).get("parent").getAsString(), id + " " + view);
                }
                try (var in = ArmourModelsTest.class.getResourceAsStream("/assets/apoc_guns/textures/item/" + id + ".png")) {
                    assertNotNull(in);
                    var image = ImageIO.read(in);
                    assertEquals(16, image.getWidth());
                    assertEquals(16, image.getHeight());
                    assertTrue(icons.add(Arrays.toString(image.getRGB(0, 0, 16, 16, null, 0, 16))), id);
                }
                looks++;
            }
        }
        assertEquals(46, looks);
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
    }

    @Test
    void mountedDevicesLeaveRoomAndResetForTheNextWearer() {
        for (String name : FIELD_HELMETS) {
            var shell = new ArmourModels.WornModel(ArmourModels.createLayer(name).bakeRoot()).head.getChild("shell");
            ArmourModels.fitMount(shell, true);
            for (String part : List.of("dovetail", "stowed")) {
                if (shell.hasChild(part)) assertFalse(shell.getChild(part).visible, name);
            }
            if (name.equals("altyn_helmet")) {
                QuadCollector frame = new QuadCollector();
                shell.getChild("glass_frame").render(new PoseStack(), frame, 0, 0);
                for (Quad q : frame.finish()) for (Vector3f v : q.v) {
                    assertTrue(v.z > -11.25F && v.z < -9.8F, name + " frame " + v.z);
                }
            }
            ArmourModels.fitMount(shell, false);
            for (String part : List.of("dovetail", "stowed")) {
                if (shell.hasChild(part)) assertTrue(shell.getChild(part).visible, name);
            }
            if (shell.hasChild("glass_frame")) {
                assertEquals(1, shell.getChild("glass_frame").zScale);
                assertEquals(0, shell.getChild("glass_frame").z, 1e-5);
            }
        }
    }

    @Test
    void fieldHelmetsAndVestsDoNotFightAtTheCollar() {
        List<String> failures = new ArrayList<>();
        for (String head : FIELD_HELMETS) for (String chest : FIELD_VESTS) {
            QuadCollector output = new QuadCollector();
            var helmet = new ArmourModels.WornModel(ArmourModels.createLayer(head).bakeRoot());
            helmet.young = false;
            helmet.renderToBuffer(new PoseStack(), output, 0, 0, -1);
            ArmourItemRenderer.bake(chest).renderToBuffer(new PoseStack(), output, 0, 0, -1);
            checkCoplanar(head + "+" + chest, output.finish(), failures);
        }
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
    }

    @Test
    void everyModelBakesAndHasAssets() {
        assertEquals(64, ArmourModels.THREE_D.size());
        for (String name : ArmourModels.THREE_D) {
            ModelPart root = ArmourModels.createLayer(name).bakeRoot();
            ArmourModels.WornModel model = new ArmourModels.WornModel(root);
            boolean isHelmet = HELMETS.contains(name);
            boolean isPants = PANTS.contains(name);
            boolean isBoots = BOOTS.contains(name);
            boolean isChest = !isHelmet && !isPants && !isBoots;

            assertEquals(isHelmet, model.head.hasChild("shell"), name + " head shell");
            assertEquals(isChest || isPants, model.body.hasChild("shell"), name + " body shell");
            if (isHelmet) {
                ModelPart headShell = model.head.getChild("shell");
                assertHalfScale(headShell, name + " headShell");
                boolean hasPlacard = WITH_HEAD_PLACARD.contains(name);
                assertEquals(hasPlacard, headShell.hasChild("placard"), name + " head placard");
                if (hasPlacard) assertHalfScale(headShell.getChild("placard"), name + " head placard");
                assertTrue(model.body.isEmpty(), name + " body empty");
                assertFalse(model.leftArm.hasChild("shell"), name + " leftArm shell");
                assertFalse(model.rightArm.hasChild("shell"), name + " rightArm shell");
                assertFalse(model.leftLeg.hasChild("shell"), name + " leftLeg shell");
                assertFalse(model.rightLeg.hasChild("shell"), name + " rightLeg shell");
            } else if (isChest) {
                ModelPart bodyShell = model.body.getChild("shell");
                assertHalfScale(bodyShell, name + " bodyShell");
                boolean hasPlacard = WITH_BODY_PLACARD.contains(name);
                assertEquals(hasPlacard, bodyShell.hasChild("placard"), name + " body placard");
                if (hasPlacard) assertHalfScale(bodyShell.getChild("placard"), name + " body placard");

                boolean hasArms = WITH_ARMS.contains(name);
                assertEquals(hasArms, model.leftArm.hasChild("shell"), name + " leftArm shell");
                assertEquals(hasArms, model.rightArm.hasChild("shell"), name + " rightArm shell");
                if (hasArms) {
                    assertHalfScale(model.leftArm.getChild("shell"), name + " leftArmShell");
                    assertHalfScale(model.rightArm.getChild("shell"), name + " rightArmShell");
                    assertFalse(model.leftArm.getChild("shell").isEmpty(), name + " leftArm cubes");
                    assertFalse(model.rightArm.getChild("shell").isEmpty(), name + " rightArm cubes");
                }
                assertFalse(model.leftLeg.hasChild("shell"), name + " leftLeg shell");
                assertFalse(model.rightLeg.hasChild("shell"), name + " rightLeg shell");
            } else {
                if (isPants) {
                    assertHalfScale(model.body.getChild("shell"), name + " bodyShell");
                } else {
                    assertTrue(model.body.isEmpty(), name + " body empty");
                }
                assertFalse(model.leftArm.hasChild("shell"), name + " leftArm shell");
                assertFalse(model.rightArm.hasChild("shell"), name + " rightArm shell");
                assertTrue(model.leftLeg.hasChild("shell"), name + " leftLeg shell");
                assertTrue(model.rightLeg.hasChild("shell"), name + " rightLeg shell");
                assertHalfScale(model.leftLeg.getChild("shell"), name + " leftLegShell");
                assertHalfScale(model.rightLeg.getChild("shell"), name + " rightLegShell");
            }

            assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/textures/models/armor/" + name + ".png"),
                    "missing worn texture for " + name);
            assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/textures/item/" + name + ".png"),
                    "missing item icon for " + name);
            assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/models/item/" + name + ".json"),
                    "missing item model for " + name);
            if (PATTERNED.contains(name)) {
                assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/patterns/" + name + ".json"),
                        "missing pattern list for " + name);
                for (String pattern : BIOME_PATTERNS) {
                    assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/textures/models/armor/" + name + "__" + pattern + ".png"),
                            "missing worn pattern texture for " + name + "__" + pattern);
                    assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/textures/item/" + name + "_" + pattern + ".png"),
                            "missing pattern icon for " + name + "_" + pattern);
                    assertNotNull(ArmourModelsTest.class.getResource("/assets/apoc_guns/models/item/" + name + "_" + pattern + ".json"),
                            "missing pattern item model for " + name + "_" + pattern);
                }
            }
        }
    }

    @Test
    void juggernautArmorEncasesBothHands() {
        ArmourModels.WornModel model = new ArmourModels.WornModel(ArmourModels.createLayer("juggernaut_plate_armor").bakeRoot());
        model.young = false;
        for (ModelPart arm : List.of(model.leftArm, model.rightArm)) {
            model.setAllVisible(false);
            arm.visible = true;
            QuadCollector collector = new QuadCollector();
            model.renderToBuffer(new PoseStack(), collector, 0, 0, -1);
            float maxY = Float.NEGATIVE_INFINITY;
            for (Quad q : collector.finish()) {
                for (Vector3f p : q.v) maxY = Math.max(maxY, p.y);
            }
            assertTrue(maxY >= 12.4F, "juggernaut arm must cover past outer hand skin y=12.25, got maxY=" + maxY);
        }
    }

    private static void assertHalfScale(ModelPart part, String label) {
        assertEquals(0.5F, part.xScale, label + " xScale");
        assertEquals(0.5F, part.yScale, label + " yScale");
        assertEquals(0.5F, part.zScale, label + " zScale");
    }

    @Test
    void noModelHasCoplanarOverlappingQuads() {
        List<String> failures = new ArrayList<>();
        for (String name : ArmourModels.THREE_D) {
            ModelPart root = ArmourModels.createLayer(name).bakeRoot();
            ArmourModels.WornModel model = new ArmourModels.WornModel(root);
            model.young = false;
            model.setAllVisible(false);
            model.head.visible = true;
            model.body.visible = true;
            model.leftArm.visible = true;
            model.rightArm.visible = true;
            model.leftLeg.visible = true;
            model.rightLeg.visible = true;

            QuadCollector collector = new QuadCollector();
            model.renderToBuffer(new PoseStack(), collector, 0, 0, -1);
            List<Quad> quads = collector.finish();
            assertFalse(quads.isEmpty(), name + " emitted no quads");

            checkCoplanar(name, quads, failures);
        }
        assertTrue(failures.isEmpty(), () -> "Coplanar overlapping quads:\n" + String.join("\n", failures));
    }

    @Test
    void fullGhillieSetHasNoCrossPieceCoplanarOverlap() {
        List<String> failures = new ArrayList<>();
        List<Quad> combined = new ArrayList<>();
        for (String piece : List.of("hood", "jacket", "pants", "boots")) {
            String name = "ghillie_" + piece;
            ArmourModels.WornModel model = new ArmourModels.WornModel(ArmourModels.createLayer(name).bakeRoot());
            model.young = false;
            model.setAllVisible(true);
            QuadCollector collector = new QuadCollector();
            model.renderToBuffer(new PoseStack(), collector, 0, 0, -1);
            combined.addAll(collector.finish());
        }
        checkCoplanar("ghillie_full", combined, failures);
        assertTrue(failures.isEmpty(), () -> "Full ghillie cross-piece coplanar quads:\n" + String.join("\n", failures));
    }

    @Test
    void everyVestPantsAndBootsCombinationHasNoCoplanarOverlap() {
        List<String> failures = new ArrayList<>();
        for (String pants : PANTS) {
            for (String boots : BOOTS) {
                List<Quad> combined = new ArrayList<>();
                for (String piece : List.of(pants, boots)) {
                    ArmourModels.WornModel model = new ArmourModels.WornModel(ArmourModels.createLayer(piece).bakeRoot());
                    model.young = false;
                    model.setAllVisible(true);
                    QuadCollector collector = new QuadCollector();
                    model.renderToBuffer(new PoseStack(), collector, 0, 0, -1);
                    combined.addAll(collector.finish());
                }
                checkCoplanar(pants + "+" + boots, combined, failures);
            }
        }
        for (String chest : CHESTS) {
            for (String pants : PANTS) {
                List<Quad> combined = new ArrayList<>();
                for (String piece : List.of(chest, pants)) {
                    ArmourModels.WornModel model = new ArmourModels.WornModel(ArmourModels.createLayer(piece).bakeRoot());
                    model.young = false;
                    model.setAllVisible(true);
                    QuadCollector collector = new QuadCollector();
                    model.renderToBuffer(new PoseStack(), collector, 0, 0, -1);
                    combined.addAll(collector.finish());
                }
                checkCoplanar(chest + "+" + pants, combined, failures);
            }
        }
        List<Quad> outerLowerSkin = List.of(
                // jacket (body)
                axisQuad(-4.25F, -0.25F, -2.25F, -4.25F, 12.25F, 2.25F, -1, 0, 0),
                axisQuad(4.25F, -0.25F, -2.25F, 4.25F, 12.25F, 2.25F, 1, 0, 0),
                axisQuad(-4.25F, -0.25F, -2.25F, 4.25F, 12.25F, -2.25F, 0, 0, -1),
                axisQuad(-4.25F, -0.25F, 2.25F, 4.25F, 12.25F, 2.25F, 0, 0, 1),
                axisQuad(-4.25F, 12.25F, -2.25F, 4.25F, 12.25F, 2.25F, 0, 1, 0),
                // left_pants outer/front/back/bottom & right_pants outer/front/back/bottom
                axisQuad(4.15F, 11.75F, -2.25F, 4.15F, 24.25F, 2.25F, 1, 0, 0),
                axisQuad(-0.35F, 11.75F, -2.25F, 4.15F, 24.25F, -2.25F, 0, 0, -1),
                axisQuad(-0.35F, 11.75F, 2.25F, 4.15F, 24.25F, 2.25F, 0, 0, 1),
                axisQuad(-0.35F, 24.25F, -2.25F, 4.15F, 24.25F, 2.25F, 0, 1, 0),
                axisQuad(-4.15F, 11.75F, -2.25F, -4.15F, 24.25F, 2.25F, -1, 0, 0),
                axisQuad(-4.15F, 11.75F, -2.25F, 0.35F, 24.25F, -2.25F, 0, 0, -1),
                axisQuad(-4.15F, 11.75F, 2.25F, 0.35F, 24.25F, 2.25F, 0, 0, 1),
                axisQuad(-4.15F, 24.25F, -2.25F, 0.35F, 24.25F, 2.25F, 0, 1, 0));
        for (String lower : List.of(
                "combat_pants_black", "combat_pants_tan", "combat_pants_emr", "police_pants_navy",
                "gorka_pants", "tactical_jeans", "tracksuit_pants",
                "combat_boots_black", "combat_boots_tan", "jungle_boots", "work_boots", "tactical_sneakers",
                "juggernaut_plate_pants", "juggernaut_plate_boots", "sniper_pants")) {
            ArmourModels.WornModel model = new ArmourModels.WornModel(ArmourModels.createLayer(lower).bakeRoot());
            model.young = false;
            model.setAllVisible(true);
            QuadCollector collector = new QuadCollector();
            model.renderToBuffer(new PoseStack(), collector, 0, 0, -1);
            List<Quad> quads = collector.finish();
            for (int i = 0; i < quads.size(); i++) {
                Quad q = quads.get(i);
                for (Quad skin : outerLowerSkin) {
                    if (Math.abs(q.normal.dot(skin.normal)) <= 0.9995F) continue;
                    float dist = Math.abs(skin.normal.dot(new Vector3f(q.v[0]).sub(skin.v[0])));
                    if (dist < 0.01F && coplanarOverlapArea(q, skin) >= 1e-5F) {
                        failures.add(lower + " quad #" + i + " coplanar with player outer skin: " + q.summary());
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), () -> "Lower-body cross-piece coplanar quads:\n" + String.join("\n", failures));
    }

    private static void checkCoplanar(String name, List<Quad> quads, List<String> failures) {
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

    @Test
    void helmetsClearPlayerOuterHairLayer() {
        List<Quad> outerHat = List.of(
                axisQuad(-4.5F, -8.5F, -4.5F, -4.5F, 0.5F, 4.5F, -1, 0, 0),
                axisQuad(4.5F, -8.5F, -4.5F, 4.5F, 0.5F, 4.5F, 1, 0, 0),
                axisQuad(-4.5F, -8.5F, -4.5F, 4.5F, 0.5F, -4.5F, 0, 0, -1),
                axisQuad(-4.5F, -8.5F, 4.5F, 4.5F, 0.5F, 4.5F, 0, 0, 1),
                axisQuad(-4.5F, -8.5F, -4.5F, 4.5F, -8.5F, 4.5F, 0, -1, 0),
                axisQuad(-4.5F, 0.5F, -4.5F, 4.5F, 0.5F, 4.5F, 0, 1, 0));

        List<String> failures = new ArrayList<>();
        for (String name : HELMETS) {
            ModelPart root = ArmourModels.createLayer(name).bakeRoot();
            ArmourModels.WornModel model = new ArmourModels.WornModel(root);
            model.young = false;
            model.setAllVisible(false);
            model.head.visible = true;

            QuadCollector collector = new QuadCollector();
            model.renderToBuffer(new PoseStack(), collector, 0, 0, -1);
            List<Quad> quads = collector.finish();
            for (int i = 0; i < quads.size(); i++) {
                Quad q = quads.get(i);
                for (Quad hat : outerHat) {
                    if (Math.abs(q.normal.dot(hat.normal)) <= 0.9995F) continue;
                    float dist = Math.abs(hat.normal.dot(new Vector3f(q.v[0]).sub(hat.v[0])));
                    if (dist < 0.01F && coplanarOverlapArea(q, hat) >= 1e-5F) {
                        failures.add(name + " quad #" + i + " coplanar with player outer hat: " + q.summary());
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), () -> "Helmet quads coplanar with outer hair:\n" + String.join("\n", failures));
    }

    private static Quad axisQuad(float x0, float y0, float z0, float x1, float y1, float z1, float nx, float ny, float nz) {
        Vector3f[] v;
        if (nx != 0) {
            v = new Vector3f[] {new Vector3f(x0, y0, z0), new Vector3f(x0, y1, z0), new Vector3f(x0, y1, z1), new Vector3f(x0, y0, z1)};
        } else if (ny != 0) {
            v = new Vector3f[] {new Vector3f(x0, y0, z0), new Vector3f(x1, y0, z0), new Vector3f(x1, y0, z1), new Vector3f(x0, y0, z1)};
        } else {
            v = new Vector3f[] {new Vector3f(x0, y0, z0), new Vector3f(x1, y0, z0), new Vector3f(x1, y1, z0), new Vector3f(x0, y1, z0)};
        }
        return new Quad(v, new Vector3f(nx, ny, nz));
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
