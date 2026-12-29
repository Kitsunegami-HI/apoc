package dev.apoc.gear.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * Verifies every generated 3D gear layer bakes cleanly across all fits, ships its 128x128 textures (and glow
 * overlays / pattern sheets), emits zero coplanar overlapping quads that would z-fight under
 * RenderType.armorCutoutNoCull, clears bare skin and its target armour envelope, and keeps chest rig back protrusion
 * tight to each tier.
 */
class GearModelsTest {
    private static final Set<String> RIG_BASES = Set.of(
            "type56_rig", "idea_rig", "bank_robber_rig", "high_vis_vest", "scav_vest", "lifchik_rig", "police_rig",
            "d3crm_rig", "tarzan_rig", "rrv_rig", "6sh117_rig", "lbt1961_rig", "smersh_rig", "alpha_rig");
    private static final Set<String> PACK_BASES = Set.of(
            "veshmeshok_pack", "sling_pack", "daypack", "plush_bear_pack",
            "mbss_pack", "ita_bag", "randoseru_pack", "med_assault_pack",
            "trizip_pack", "delivery_pack", "camper_pack", "hiking_pack", "pilgrim_pack", "raid_pack");
    private static final int RIG_COUNT = 14;
    private static final int PACK_COUNT = 14;
    private static final int HEAD_COUNT = 16;
    private static final int FIT_COUNT = 4;
    private static final Set<String> EYE_PIECES = Set.of(
            "tactical_goggles", "welding_goggles", "shooting_glasses", "ballistic_sunglasses", "aviator_glasses", "round_glasses");
    private static final Set<String> FITS_UNDER_EYE_PIECES = Set.of(
            "shooting_glasses", "ballistic_sunglasses", "aviator_glasses", "round_glasses");
    private static final Set<String> COVERS_EYES_FACE_PIECES = Set.of(
            "hockey_mask", "gas_mask", "gp5_gas_mask", "m50_gas_mask");
    private static final Set<String> OPEN_EYE_FACE_PIECES = Set.of(
            "face_cloth", "balaclava", "shemagh", "neoprene_mask", "half_respirator", "tactical_respirator");
    private static final Set<String> PATTERNED_ITEMS = Set.of(
            "ita_bag", "randoseru_pack", "trizip_pack", "delivery_pack",
            "face_cloth", "balaclava", "shemagh", "hockey_mask", "gp5_gas_mask", "tactical_goggles", "ballistic_sunglasses");

    private static String baseName(String name) {
        if (name.endsWith("_bulky")) return name.substring(0, name.length() - 6);
        if (name.endsWith("_heavy")) return name.substring(0, name.length() - 6);
        if (name.endsWith("_over")) return name.substring(0, name.length() - 5);
        return name;
    }

    @Test
    void everyRigLayerBakesAndHasAssets() {
        assertEquals((RIG_COUNT + PACK_COUNT) * FIT_COUNT + HEAD_COUNT, GearModels.LAYERS.size());
        assertEquals(Set.of("high_vis_vest", "high_vis_vest_over", "high_vis_vest_heavy", "high_vis_vest_bulky"), GearModels.GLOWS);
        for (String name : GearModels.LAYERS) {
            ModelPart root = GearModels.createLayer(name).bakeRoot();
            GearLayer.PieceModel model = new GearLayer.PieceModel(root);
            String base = baseName(name);
            boolean onBody = onBody(name);
            ModelPart carrier = onBody ? model.body : model.head;
            assertTrue(carrier.hasChild("shell"), name + " missing shell");
            ModelPart shell = carrier.getChild("shell");
            assertTrue(shell.getAllParts().anyMatch(part -> !part.isEmpty()), name + " shell has no cubes");

            assertNotNull(GearModelsTest.class.getResource("/assets/apoc_gear/textures/models/gear/" + name + ".png"),
                    "missing gear model texture for " + name);
            if (GearModels.GLOWS.contains(name)) {
                assertNotNull(GearModelsTest.class.getResource("/assets/apoc_gear/textures/models/gear/" + name + "_glow.png"),
                        "missing gear glow texture for " + name);
            }
            if (name.equals(base)) {
                assertNotNull(GearModelsTest.class.getResource("/assets/apoc_gear/textures/item/" + name + ".png"),
                        "missing item icon for " + name);
                assertNotNull(GearModelsTest.class.getResource("/assets/apoc_gear/models/item/" + name + ".json"),
                        "missing item model for " + name);
            }
        }
        for (String item : PATTERNED_ITEMS) {
            InputStream stream = GearModelsTest.class.getResourceAsStream("/assets/apoc_gear/patterns/" + item + ".json");
            assertNotNull(stream, "missing pattern list for " + item);
            try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                var patterns = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("patterns");
                assertFalse(patterns.isEmpty(), "empty pattern list for " + item);
                for (JsonElement elem : patterns) {
                    String pattern = elem.getAsString();
                    if (PACK_BASES.contains(item)) {
                        for (String suffix : List.of("", "_over", "_heavy", "_bulky")) {
                            assertNotNull(GearModelsTest.class.getResource("/assets/apoc_gear/textures/models/gear/" + item + suffix + "__" + pattern + ".png"),
                                    "missing pattern sheet for " + item + suffix + "__" + pattern);
                        }
                    } else {
                        assertNotNull(GearModelsTest.class.getResource("/assets/apoc_gear/textures/models/gear/" + item + "__" + pattern + ".png"),
                                "missing pattern sheet for " + item + "__" + pattern);
                    }
                    assertNotNull(GearModelsTest.class.getResource("/assets/apoc_gear/textures/item/" + item + "_" + pattern + ".png"),
                            "missing pattern icon for " + item + "_" + pattern);
                    assertNotNull(GearModelsTest.class.getResource("/assets/apoc_gear/models/item/" + item + "_" + pattern + ".json"),
                            "missing pattern item model for " + item + "_" + pattern);
                }
            } catch (Exception e) {
                throw new AssertionError("Failed reading pattern JSON for " + item, e);
            }
        }
    }

    @Test
    void noGearLayerHasCoplanarOverlappingQuads() {
        List<String> failures = new ArrayList<>();
        for (String name : GearModels.LAYERS) {
            List<Quad> quads = renderQuads(name);
            assertFalse(quads.isEmpty(), name + " emitted no quads");
            for (int i = 0; i < quads.size(); i++) {
                Quad a = quads.get(i);
                for (int j = i + 1; j < quads.size(); j++) {
                    Quad b = quads.get(j);
                    double dot = a.normal.dot(b.normal);
                    if (Math.abs(dot) <= 0.9995F) continue;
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

    @Test
    void headPiecesClearSkinAndCoexistWithoutZFighting() {
        List<Quad> bareHeadAndHat = List.of(
                // Vanilla bare head cube (8x8x8 px from y=-8..0 in humanoid head space, vanilla pixel units)
                axisQuad(-4.0F, -8.0F, -4.0F, -4.0F, 0.0F, 4.0F, -1, 0, 0),
                axisQuad(4.0F, -8.0F, -4.0F, 4.0F, 0.0F, 4.0F, 1, 0, 0),
                axisQuad(-4.0F, -8.0F, -4.0F, 4.0F, 0.0F, -4.0F, 0, 0, -1),
                axisQuad(-4.0F, -8.0F, 4.0F, 4.0F, 0.0F, 4.0F, 0, 0, 1),
                axisQuad(-4.0F, -8.0F, -4.0F, 4.0F, -8.0F, 4.0F, 0, -1, 0),
                axisQuad(-4.0F, 0.0F, -4.0F, 4.0F, 0.0F, 4.0F, 0, 1, 0),
                // Vanilla outer hat/hair layer (+0.5 px CubeDeformation)
                axisQuad(-4.5F, -8.5F, -4.5F, -4.5F, 0.5F, 4.5F, -1, 0, 0),
                axisQuad(4.5F, -8.5F, -4.5F, 4.5F, 0.5F, 4.5F, 1, 0, 0),
                axisQuad(-4.5F, -8.5F, -4.5F, 4.5F, 0.5F, -4.5F, 0, 0, -1),
                axisQuad(-4.5F, -8.5F, 4.5F, 4.5F, 0.5F, 4.5F, 0, 0, 1),
                axisQuad(-4.5F, -8.5F, -4.5F, 4.5F, -8.5F, 4.5F, 0, -1, 0),
                axisQuad(-4.5F, 0.5F, -4.5F, 4.5F, 0.5F, 4.5F, 0, 1, 0));

        List<String> failures = new ArrayList<>();
        for (String name : GearModels.LAYERS) {
            if (onBody(name)) continue;
            List<Quad> quads = renderQuads(name);
            for (int i = 0; i < quads.size(); i++) {
                Quad q = quads.get(i);
                for (Quad ref : bareHeadAndHat) {
                    if (Math.abs(q.normal.dot(ref.normal)) <= 0.9995F) continue;
                    float dist = Math.abs(ref.normal.dot(new Vector3f(q.v[0]).sub(ref.v[0])));
                    if (dist < 0.01F && coplanarOverlapArea(q, ref) >= 1e-5F) {
                        failures.add(name + " quad #" + i + " coplanar with head/hat skin: " + q.summary());
                    }
                }
            }
        }
        // Check every valid (face, eyes) combination has no same-normal coplanar z-fighting.
        for (String face : OPEN_EYE_FACE_PIECES) {
            for (String eye : EYE_PIECES) {
                checkPairCoplanar(face, eye, failures);
            }
        }
        for (String face : COVERS_EYES_FACE_PIECES) {
            for (String eye : FITS_UNDER_EYE_PIECES) {
                checkPairCoplanar(face, eye, failures);
            }
        }
        assertTrue(failures.isEmpty(), () -> "Head clearance / coexistence violations:\n" + String.join("\n", failures));
    }

    private static void checkPairCoplanar(String face, String eye, List<String> failures) {
        List<Quad> faceQuads = renderQuads(face);
        List<Quad> eyeQuads = renderQuads(eye);
        for (int i = 0; i < faceQuads.size(); i++) {
            Quad a = faceQuads.get(i);
            for (int j = 0; j < eyeQuads.size(); j++) {
                Quad b = eyeQuads.get(j);
                if (a.normal.dot(b.normal) <= 0.9995F) continue;
                float dist = Math.abs(a.normal.dot(new Vector3f(b.v[0]).sub(a.v[0])));
                if (dist < 0.008F && coplanarOverlapArea(a, b) >= 1e-5F) {
                    failures.add(face + " #" + i + " & " + eye + " #" + j + " same-normal coplanar: " + a.summary());
                }
            }
        }
    }

    @Test
    void everyWearableLookKeepsItsSpriteAndUsesItsModelInHand() throws Exception {
        int looks = 0;
        for (String name : GearModels.LAYERS) {
            if (!name.equals(baseName(name))) continue;
            String parent = RIG_BASES.contains(name) ? "chest_rig" : PACK_BASES.contains(name) ? "backpack" : "facewear";
            checkItemViews(name, parent);
            looks++;
            if (!PATTERNED_ITEMS.contains(name)) continue;
            var variants = resourceJson("patterns/" + name).getAsJsonArray("patterns");
            var overrides = resourceJson("models/item/" + name).getAsJsonArray("overrides");
            assertEquals(variants.size(), overrides.size(), name);
            for (int i = 0; i < variants.size(); i++) {
                String id = name + "_" + variants.get(i).getAsString();
                var override = overrides.get(i).getAsJsonObject();
                assertEquals(i + 1, override.getAsJsonObject("predicate").get("apoc_gear:pattern").getAsInt(), id);
                assertEquals("apoc_gear:item/" + id, override.get("model").getAsString(), id);
                checkItemViews(id, parent);
                looks++;
            }
        }
        assertEquals(29 + 36, looks);
        for (String parent : List.of("facewear", "chest_rig", "backpack")) {
            assertEquals("minecraft:builtin/entity", resourceJson("models/item/" + parent).get("parent").getAsString());
        }
    }

    private static JsonObject resourceJson(String path) throws Exception {
        try (var stream = GearModelsTest.class.getResourceAsStream("/assets/apoc_gear/" + path + ".json")) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static void checkItemViews(String id, String parent) throws Exception {
        var item = resourceJson("models/item/" + id);
        assertEquals("neoforge:separate_transforms", item.get("loader").getAsString(), id);
        assertEquals("apoc_gear:item/" + id, item.getAsJsonObject("base").getAsJsonObject("textures")
                .get("layer0").getAsString(), id);
        for (String view : List.of("ground", "fixed", "firstperson_righthand", "firstperson_lefthand",
                "thirdperson_righthand", "thirdperson_lefthand")) {
            assertEquals("apoc_gear:item/" + parent, item.getAsJsonObject("perspectives")
                    .getAsJsonObject(view).get("parent").getAsString(), id + " " + view);
        }
        try (var stream = GearModelsTest.class.getResourceAsStream("/assets/apoc_gear/textures/item/" + id + ".png")) {
            assertNotNull(stream, id);
            var image = javax.imageio.ImageIO.read(stream);
            assertEquals(16, image.getWidth(), id);
            assertEquals(16, image.getHeight(), id);
        }
    }

    @Test
    void headFitsClearMountedDevicesAndResetBetweenWearers() {
        for (String name : GearModels.LAYERS) {
            if (onBody(name)) continue;
            ModelPart shell = GearModels.createLayer(name).bakeRoot().getChild("head").getChild("shell");
            var bare = shellGeometry(shell);
            for (GearLayer.HeadFit fit : GearLayer.HeadFit.values()) {
                fit.apply(shell, false);
                for (Quad q : shellGeometry(shell)) {
                    for (Vector3f point : q.v) {
                        // Unscaled head shell: Y down. The eyecups start at -9.3 and the thermal body at -3.6 Y.
                        if (fit == GearLayer.HeadFit.DOWN && Math.abs(point.x) <= 7.6F && point.y <= -3.6F) {
                            assertTrue(point.z > -9.3F, () -> name + " through eyecup: " + point);
                        }
                        if (fit == GearLayer.HeadFit.MOUNT && Math.abs(point.x) < 3.01F && point.y <= -10.8F) {
                            assertTrue(point.z > -9.3F, () -> name + " through brow mount: " + point);
                        }
                    }
                }
            }
            if (FITS_UNDER_EYE_PIECES.contains(name)) {
                GearLayer.HeadFit.HELMET.apply(shell, true);
                for (Quad q : shellGeometry(shell)) {
                    for (Vector3f p : q.v) assertTrue(p.z > -10.3F, name + " through visor");
                }
            }
            GearLayer.HeadFit.BARE.apply(shell, false);
            var restored = shellGeometry(shell);
            assertEquals(bare.size(), restored.size(), name);
            for (int i = 0; i < bare.size(); i++) {
                for (int v = 0; v < 4; v++) assertEquals(bare.get(i).v[v], restored.get(i).v[v], name);
            }
        }
    }

    private static List<Quad> shellGeometry(ModelPart shell) {
        QuadCollector collector = new QuadCollector();
        shell.render(new PoseStack(), collector, 0, 0, -1);
        return collector.finish();
    }

    @Test
    void bareAndOverFitsClearSkinAndArmourPlanes() {
        List<Quad> bareSkin = List.of(
                axisQuad(-4.25F, -0.25F, -2.25F, -4.25F, 12.25F, 2.25F, -1, 0, 0),
                axisQuad(4.25F, -0.25F, -2.25F, 4.25F, 12.25F, 2.25F, 1, 0, 0),
                axisQuad(-4.25F, -0.25F, -2.25F, 4.25F, 12.25F, -2.25F, 0, 0, -1),
                axisQuad(-4.25F, -0.25F, 2.25F, 4.25F, 12.25F, 2.25F, 0, 0, 1),
                axisQuad(-4.25F, -0.25F, -2.25F, 4.25F, -0.25F, 2.25F, 0, -1, 0),
                axisQuad(-4.25F, 12.25F, -2.25F, 4.25F, 12.25F, 2.25F, 0, 1, 0));

        // Vanilla chestplates, light/medium vests, SAPI plates, placards, and PC drag handle (vanilla pixel units).
        List<Quad> standardArmour = List.of(
                axisQuad(-5.0F, -1.0F, -3.0F, 5.0F, 12.0F, -3.0F, 0, 0, -1),
                axisQuad(-5.0F, -1.0F, 3.0F, 5.0F, 12.0F, 3.0F, 0, 0, 1),
                axisQuad(-5.0F, -1.0F, -3.0F, -5.0F, 12.0F, 3.0F, -1, 0, 0),
                axisQuad(5.0F, -1.0F, -3.0F, 5.0F, 12.0F, 3.0F, 1, 0, 0),
                axisQuad(-3.0F, 4.0F, -3.03F, 3.0F, 6.0F, -3.03F, 0, 0, -1),
                axisQuad(-1.5F, 1.5F, 3.5F, 1.5F, 2.5F, 3.5F, 0, 0, 1));

        // 6B45 / IOTV / 6B43 Granit plate bags, 6B43 belly pad, and side armour cummerbund planes (vanilla pixel units).
        List<Quad> heavyArmour = List.of(
                axisQuad(-4.0F, 0.75F, -3.5F, 4.0F, 11.5F, -3.5F, 0, 0, -1),
                axisQuad(-4.0F, 0.75F, 3.5F, 4.0F, 11.5F, 3.5F, 0, 0, 1),
                axisQuad(-3.25F, 7.0F, -4.0F, 3.25F, 11.25F, -4.0F, 0, 0, -1),
                axisQuad(-5.02F, 6.0F, -2.5F, -5.02F, 11.5F, 2.5F, -1, 0, 0),
                axisQuad(5.02F, 6.0F, -2.5F, 5.02F, 11.5F, 2.5F, 1, 0, 0));

        // Ghillie jacket foliage tufts, rear bush hump, and hunched shoulder yoke (vanilla pixel units).
        List<Quad> bulkyArmour = List.of(
                axisQuad(-4.5F, 1.75F, -3.58F, 4.5F, 9.9F, -3.58F, 0, 0, -1),
                axisQuad(-2.5F, 2.1F, -4.11F, 2.5F, 7.25F, -4.11F, 0, 0, -1),
                axisQuad(-4.5F, -1.0F, 4.6F, 4.5F, 7.5F, 4.6F, 0, 0, 1),
                axisQuad(-5.56F, 2.5F, -2.0F, -5.56F, 10.0F, 2.0F, -1, 0, 0),
                axisQuad(5.56F, 2.5F, -2.0F, 5.56F, 10.0F, 2.0F, 1, 0, 0),
                axisQuad(-4.5F, -1.17F, -3.0F, 4.5F, -1.17F, 3.0F, 0, -1, 0));

        List<String> failures = new ArrayList<>();
        for (String name : GearModels.LAYERS) {
            if (!RIG_BASES.contains(baseName(name))) continue;
            String tier = name.endsWith("_bulky") ? "bulky" : name.endsWith("_heavy") ? "heavy"
                    : name.endsWith("_over") ? "over" : "bare";
            List<Quad> target = switch (tier) {
                case "bulky" -> bulkyArmour;
                case "heavy" -> heavyArmour;
                case "over" -> standardArmour;
                default -> bareSkin;
            };
            float maxAllowedBackZ = switch (tier) {
                case "bulky" -> 4.90F;
                case "heavy" -> 3.95F;
                case "over" -> 3.60F;
                default -> 3.05F;
            };
            boolean hasButtpack = name.startsWith("6sh117_rig") || name.startsWith("smersh_rig");
            List<Quad> quads = renderQuads(name);
            float maxZ = Float.NEGATIVE_INFINITY;
            for (int i = 0; i < quads.size(); i++) {
                Quad q = quads.get(i);
                for (Vector3f p : q.v) maxZ = Math.max(maxZ, p.z);
                for (Quad ref : target) {
                    if (Math.abs(q.normal.dot(ref.normal)) <= 0.9995F) continue;
                    float dist = Math.abs(ref.normal.dot(new Vector3f(q.v[0]).sub(ref.v[0])));
                    if (dist < 0.01F && coplanarOverlapArea(q, ref) >= 1e-5F) {
                        failures.add(name + " quad #" + i + " coplanar with " + tier + ": " + q.summary());
                    }
                }
            }
            if (!hasButtpack && maxZ > maxAllowedBackZ) {
                failures.add(String.format(Locale.ROOT, "%s back protrudes too far: maxZ=%.3f > %.3f",
                        name, maxZ, maxAllowedBackZ));
            }
        }
        assertTrue(failures.isEmpty(), () -> "Rig fit clearance/protrusion violations:\n" + String.join("\n", failures));
    }

    @Test
    void rigsAndBackpacksCoexistWithoutZFighting() {
        List<String> failures = new ArrayList<>();
        for (String suffix : List.of("", "_over", "_heavy", "_bulky")) {
            for (String rig : RIG_BASES) {
                List<Quad> rigQuads = renderQuads(rig + suffix);
                for (String pack : PACK_BASES) {
                    List<Quad> packQuads = renderQuads(pack + suffix);
                    for (int i = 0; i < rigQuads.size(); i++) {
                        Quad a = rigQuads.get(i);
                        for (int j = 0; j < packQuads.size(); j++) {
                            Quad b = packQuads.get(j);
                            if (a.normal.dot(b.normal) <= 0.9995F) continue;
                            float dist = Math.abs(a.normal.dot(new Vector3f(b.v[0]).sub(a.v[0])));
                            if (dist < 0.008F && coplanarOverlapArea(a, b) >= 1e-5F) {
                                failures.add(rig + suffix + " #" + i + " & " + pack + suffix + " #" + j
                                        + " same-normal coplanar: " + a.summary());
                            }
                        }
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), () -> "Rig + backpack coplanar z-fighting:\n" + String.join("\n", failures));
    }

    @Test
    void carryModelsStandOnTheirActualLowestPointAndKeepAllCargo() {
        assertEquals(PACK_BASES, GearModels.PACKS);
        for (String name : PACK_BASES) {
            var pack = CarrierModel.bake(name);
            assertTrue(pack.pack(), name);
            ModelPart shell = GearModels.createLayer(name).bakeRoot().getChild("body").getChild("shell");
            assertTrue(shell.hasChild("suspension"), name);
            assertTrue(shell.hasChild("cargo"), name);
            QuadCollector bareCargo = new QuadCollector();
            shell.getChild("cargo").render(new PoseStack(), bareCargo, 0, 0);
            PoseStack pose = new PoseStack();
            pack.position(pose, true);
            QuadCollector standing = new QuadCollector();
            pack.mesh().render(pose, standing, 0, 0);
            var quads = standing.finish();
            assertEquals(bareCargo.finish().size(), quads.size(), name);
            assertTrue(quads.size() < renderQuads(name).size(), name + " still has shoulder straps");
            Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
            Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);
            for (Quad q : quads) for (Vector3f v : q.v) {
                min.min(v);
                max.max(v);
            }
            assertEquals(0, min.y, 1e-4, name + " bottom");
            assertEquals(0, min.z + max.z, 1e-4, name + " centre Z");
            assertEquals(0, min.x + max.x, 1e-4, name + " centre X");
            assertTrue(max.y > 4 && max.y < 16, name + " height " + max.y);
        }
    }

    @Test
    void cargoClearsTheRigAndShoulderStrapsStayBelowTheChin() {
        // Bare shell coordinates are half-pixels, with positive Y down from the neckline.
        for (String suffix : List.of("", "_over", "_heavy", "_bulky")) {
            float belt = 0;
            for (String rig : RIG_BASES) {
                var shell = GearModels.createLayer(rig + suffix).bakeRoot().getChild("body").getChild("shell");
                GearLayer.fitCarrier(shell, true, false);
                for (Quad q : shellGeometry(shell)) for (Vector3f v : q.v) belt = Math.max(belt, v.z);
            }
            for (String pack : PACK_BASES) {
                String name = pack + suffix;
                var shell = GearModels.createLayer(name).bakeRoot().getChild("body").getChild("shell");
                for (Quad q : shellGeometry(shell.getChild("suspension"))) for (Vector3f v : q.v) {
                    assertTrue(v.y >= 0, name + " strap above neckline");
                }
                for (Quad q : shellGeometry(shell.getChild("cargo"))) for (Vector3f v : q.v) {
                    assertTrue(v.z > belt, name + " cargo inside belt");
                }
            }
        }
    }

    @Test
    void switchingWearersResetsTheRearPouchAndPackFrame() {
        for (String suffix : List.of("", "_over", "_heavy", "_bulky")) {
            for (String name : List.of("6sh117_rig", "smersh_rig")) {
                var shell = GearModels.createLayer(name + suffix).bakeRoot().getChild("body").getChild("shell");
                GearLayer.fitCarrier(shell, true, false);
                assertFalse(shell.getChild("lumbar").visible);
                GearLayer.fitCarrier(shell, false, false);
                assertTrue(shell.getChild("lumbar").visible);
            }
            for (String name : PACK_BASES) {
                var shell = GearModels.createLayer(name + suffix).bakeRoot().getChild("body").getChild("shell");
                var cargo = shell.getChild("cargo");
                var harness = shell.getChild("suspension");
                float start = cargo.z;
                GearLayer.fitCarrier(shell, true, true);
                assertTrue(cargo.z > 13.3F, name);
                assertEquals(start * harness.zScale + harness.z, cargo.z, 1e-4, name);
                GearLayer.fitCarrier(shell, true, false);
                assertEquals(start, cargo.z, 1e-5, name);
                assertEquals(1, harness.zScale, 1e-5, name);
                assertEquals(0, harness.z, 1e-5, name);
            }
        }
    }

    @Test
    void patternedBackpacksShareUvLayoutAcrossAllFourFits() {
        for (String pack : List.of("ita_bag", "randoseru_pack", "trizip_pack", "delivery_pack")) {
            List<Vector2f> bareUvs = renderQuadUvs(pack);
            float bareMaxU = 0, bareMaxV = 0;
            for (Vector2f uv : bareUvs) {
                bareMaxU = Math.max(bareMaxU, uv.x);
                bareMaxV = Math.max(bareMaxV, uv.y);
            }
            for (String suffix : List.of("_over", "_heavy", "_bulky")) {
                List<Vector2f> fitUvs = renderQuadUvs(pack + suffix);
                // Every non-strap body quad comes first (>= 16 quads = 64 vertices) and must keep identical UVs
                // so companion ArmourFits stays aligned over any chest armour.
                assertTrue(fitUvs.size() >= bareUvs.size(), pack + suffix + " fewer UV entries than bare");
                for (int i = 0; i < 16 * 4; i++) {
                    assertEquals(bareUvs.get(i).x, fitUvs.get(i).x, 1e-4F, pack + suffix + " U diverged at vertex " + i);
                    assertEquals(bareUvs.get(i).y, fitUvs.get(i).y, 1e-4F, pack + suffix + " V diverged at vertex " + i);
                }
                for (int i = 0; i < fitUvs.size(); i++) {
                    assertTrue(fitUvs.get(i).x <= bareMaxU + 1e-4F && fitUvs.get(i).y <= bareMaxV + 1e-4F,
                            pack + suffix + " vertex " + i + " samples outside bare texture bounds");
                }
            }
        }
    }

    private static List<Vector2f> renderQuadUvs(String name) {
        ModelPart root = GearModels.createLayer(name).bakeRoot();
        GearLayer.PieceModel model = new GearLayer.PieceModel(root);
        model.young = false;
        model.setAllVisible(false);
        model.body.visible = true;
        List<Vector2f> uvs = new ArrayList<>();
        model.renderToBuffer(new PoseStack(), new VertexConsumer() {
            @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
            @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
            @Override public VertexConsumer setUv(float u, float v) { uvs.add(new Vector2f(u, v)); return this; }
            @Override public VertexConsumer setUv1(int u, int v) { return this; }
            @Override public VertexConsumer setUv2(int u, int v) { return this; }
            @Override public VertexConsumer setNormal(float nx, float ny, float nz) { return this; }
        }, 0, 0, -1);
        return uvs;
    }

    private static boolean onBody(String name) {
        String base = baseName(name);
        return RIG_BASES.contains(base) || PACK_BASES.contains(base);
    }

    private static List<Quad> renderQuads(String name) {
        ModelPart root = GearModels.createLayer(name).bakeRoot();
        GearLayer.PieceModel model = new GearLayer.PieceModel(root);
        model.young = false;
        model.setAllVisible(false);
        boolean body = onBody(name);
        model.body.visible = body;
        model.head.visible = !body;
        QuadCollector collector = new QuadCollector();
        model.renderToBuffer(new PoseStack(), collector, 0, 0, -1);
        return collector.finish();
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
            if (currIn != prevIn) out.add(intersect(prev, curr, a, b));
            if (currIn) out.add(curr);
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
