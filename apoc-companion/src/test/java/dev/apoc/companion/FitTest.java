package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import dev.apoc.companion.client.anim.Animator;
import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.client.fit.BodyFit;
import dev.apoc.companion.client.fit.Covers;
import dev.apoc.companion.client.fit.FittedMesh;
import dev.apoc.companion.client.fit.PlayerPart;
import dev.apoc.companion.client.fit.TextureMask;
import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.GeoJson;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.geo.cache.object.GeoCube;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

/**
 * Her models load, her body maps onto a player's joint to joint, and what she wears hides only what pokes through it.
 * The armour here is vanilla's humanoid model blown up as armour models are (a helmet, a chest piece, trousers).
 */
class FitTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));

    private static JsonObject json(String path) throws Exception {
        try (Reader r = Files.newBufferedReader(RESOURCES.resolve("assets/apoc_companion/" + path))) {
            return GsonHelper.parse(r);
        }
    }

    private static Rig rig(Outfit outfit) throws Exception {
        return new Rig(GeoJson.bake(json("geo/" + outfit.model() + ".geo.json")));
    }

    private static Map<String, Integer> index(Rig rig) {
        Map<String, Integer> index = new LinkedHashMap<>();
        for (String name : rig.bones().keySet()) index.put(name, index.size());
        return index;
    }

    /** Vanilla's humanoid model with every cube grown by {@code grow}: an armour model's shape. */
    private static HumanoidModel<?> armour(float grow) {
        ModelPart root = LayerDefinition.create(HumanoidModel.createMesh(new CubeDeformation(grow), 0), 64, 32).bakeRoot();
        return new HumanoidModel<>(root);
    }

    @Test
    void everyOutfitLoadsOnTheSkeleton() throws Exception {
        for (Outfit outfit : Outfit.values()) {
            Rig rig = rig(outfit);
            for (String bone : List.of("Root", "AllBody", "UpBody", "UpperBody", "DownBody", "Head", "LeftArm", "LeftForeArm", "LeftHand",
                    "RightArm", "RightForeArm", "RightHand", "LeftLeg", "LeftLowerLeg", "LeftFoot", "RightLeg", "RightLowerLeg", "RightFoot",
                    "LeftHandLocator", "RightHandLocator", "BackpackLocator")) {
                assertNotNull(rig.bone(bone), outfit + " has no " + bone);
            }
            assertNotNull(BodyFit.of(rig), outfit + " does not take armour");
            Map<String, Clip> clips = Clip.read(json("animations/" + outfit.model() + ".animation.json"));
            assertTrue(clips.containsKey("idle") && clips.get("idle").loop() == Clip.Loop.LOOP, outfit + " idle");
            assertTrue(clips.containsKey("act_welcome") && clips.get("act_welcome").loop() == Clip.Loop.ONCE, outfit + " welcome");
        }
    }

    @Test
    void herLeftIsMinusXAndHerJointsLineUp() throws Exception {
        Rig rig = rig(Outfit.FIELD);
        BodyFit fit = BodyFit.of(rig);
        BodyFit.Segment upperArm = fit.segments(PlayerPart.LEFT_ARM).get(0);
        assertEquals("LeftArm", upperArm.bone());
        assertTrue(upperArm.cx() < 0, "her left arm is not on -x: " + upperArm);
        List<BodyFit.Segment> leg = fit.segments(PlayerPart.RIGHT_LEG);
        assertEquals(List.of("RightLeg", "RightLowerLeg", "RightFoot"), leg.stream().map(BodyFit.Segment::bone).toList());
        assertTrue(leg.get(0).cx() > 0, "her right leg is not on +x");
        assertEquals(rig.bone("RightLowerLeg").getPivotY(), leg.get(0).yBottom(), 1e-4, "the knee is not at her knee");
        assertEquals(0, leg.get(2).yBottom(), 0.2, "the foot does not reach the ground");
    }

    @Test
    void aBentKneeTakesTheTrousersWithIt() throws Exception {
        Rig rig = rig(Outfit.FIELD);
        BodyFit fit = BodyFit.of(rig);
        BodyFit.Placed p = new BodyFit.Placed();
        fit.place(PlayerPart.LEFT_LEG, 0.25F, 0, 0, 0, 0, 0, 0, p);
        assertEquals("LeftLeg", p.boneA);
        assertEquals(0, p.weightB, 1e-6);
        fit.place(PlayerPart.LEFT_LEG, 0.5F, 0, 0, 0, 0, 0, 0, p);
        assertEquals("LeftLeg", p.boneA);
        assertEquals("LeftLowerLeg", p.boneB);
        assertEquals(0.5, p.weightB, 1e-4, "at the knee both bones carry it");
        fit.place(PlayerPart.LEFT_LEG, 0.7F, 0, 0, 0, 0, 0, 0, p);
        assertEquals("LeftLowerLeg", p.boneA);
        assertEquals(0, p.weightB, 1e-6);
    }

    @Test
    void trousersAreCutAtTheKnee() throws Exception {
        Rig rig = rig(Outfit.FIELD);
        HumanoidModel<?> model = armour(0.5F);
        Map<PlayerPart, List<ModelPart>> parts = new EnumMap<>(PlayerPart.class);
        parts.put(PlayerPart.LEFT_LEG, List.of(model.leftLeg));
        FittedMesh mesh = FittedMesh.build(parts, BodyFit.of(rig), index(rig));
        // A leg's four sides run its length, so each is cut into slices; its top and bottom are not.
        assertTrue(mesh.quads() > 6 * 4, "the trouser leg was not cut: " + mesh.quads() + " faces");
    }

    @Test
    void aHelmetHidesHerEarsAndTheHairItCoversButNotHerFace() throws Exception {
        Rig rig = rig(Outfit.FIELD);
        Map<String, Integer> index = index(rig);
        HumanoidModel<?> model = armour(1.0F);
        Map<PlayerPart, List<ModelPart>> parts = new EnumMap<>(PlayerPart.class);
        parts.put(PlayerPart.HAT, List.of(model.head));
        FittedMesh helmet = FittedMesh.build(parts, BodyFit.of(rig), index);
        Set<GeoCube> hidden = new Covers(rig, index).hidden(List.of(new Covers.Covering(helmet, List.of())), true);
        assertTrue(all(rig, "Ear").stream().allMatch(hidden::contains), "her ears show under a helmet");
        assertTrue(all(rig, "Eyes").stream().noneMatch(hidden::contains), "a helmet hid her eyes");
        assertTrue(all(rig, "Mouth").stream().noneMatch(hidden::contains), "a helmet hid her mouth");
        assertTrue(rig.bone("Head").getCubes().stream().noneMatch(hidden::contains), "a helmet hid her head itself: "
                + rig.bone("Head").getCubes().stream().filter(hidden::contains).map(c -> c.size() + " r" + c.rotation()).toList());
        List<GeoCube> hair = all(rig, "Hair");
        long hid = hair.stream().filter(hidden::contains).count();
        assertTrue(hid > 0, "no hair was hidden under a helmet");
        assertTrue(hid < hair.size(), "all of her hair was hidden under a helmet, none hangs below it");
        assertFalse(new Covers(rig, index).hidden(List.of(), true).isEmpty(), "a hat alone did not hide her ears");
        assertTrue(new Covers(rig, index).hidden(List.of(), false).isEmpty(), "with nothing on, something of her was hidden");
    }

    @Test
    void aChestPieceHidesWhatPokesThroughItButNotHerArms() throws Exception {
        Rig rig = rig(Outfit.FIELD);
        Map<String, Integer> index = index(rig);
        HumanoidModel<?> model = armour(1.0F);
        Map<PlayerPart, List<ModelPart>> parts = new EnumMap<>(PlayerPart.class);
        parts.put(PlayerPart.BODY, List.of(model.body));
        parts.put(PlayerPart.LEFT_ARM, List.of(model.leftArm));
        parts.put(PlayerPart.RIGHT_ARM, List.of(model.rightArm));
        FittedMesh chest = FittedMesh.build(parts, BodyFit.of(rig), index);
        Set<GeoCube> hidden = new Covers(rig, index).hidden(List.of(new Covers.Covering(chest, List.of())), false);
        assertTrue(rig.bone("UpperBody").getCubes().stream().noneMatch(hidden::contains), "a chest piece hid her body itself: "
                + rig.bone("UpperBody").getCubes().stream().filter(hidden::contains).map(c -> c.size() + " r" + c.rotation()).toList() );
        assertTrue(all(rig, "LeftArm").stream().noneMatch(hidden::contains), "a chest piece hid something of her arm");
        assertTrue(all(rig, "FieldTop").stream().anyMatch(hidden::contains), "a chest piece painted all over left her chest poking through");
        assertTrue(all(rig, "Tail").stream().noneMatch(hidden::contains), "a chest piece hid her tail");
        assertTrue(all(rig, "FieldShorts").stream().noneMatch(hidden::contains), "a chest piece hid her shorts");
        assertTrue(all(rig, "Head").stream().noneMatch(hidden::contains), "a chest piece hid something of her head");
    }

    /** Goggles and masks sit on her face: they hide no hair. */
    @Test
    void faceGearHidesNoHair() throws Exception {
        Rig rig = rig(Outfit.FIELD);
        Map<String, Integer> index = index(rig);
        HumanoidModel<?> model = armour(1.0F);
        Map<PlayerPart, List<ModelPart>> parts = new EnumMap<>(PlayerPart.class);
        parts.put(PlayerPart.HEAD, List.of(model.head));
        FittedMesh mask = FittedMesh.build(parts, BodyFit.of(rig), index);
        assertTrue(new Covers(rig, index).hidden(List.of(new Covers.Covering(mask, List.of())), false).isEmpty(), "face gear hid something of her");
    }

    /** Trouser legs meet between her legs and keep to her outer side. */
    @Test
    void trouserLegsMeet() throws Exception {
        Rig rig = rig(Outfit.FIELD);
        BodyFit fit = BodyFit.of(rig);
        for (PlayerPart leg : List.of(PlayerPart.LEFT_LEG, PlayerPart.RIGHT_LEG)) {
            for (BodyFit.Segment s : fit.segments(leg)) {
                float inner = s.cx() < 0 ? s.cx() + s.hx() : s.cx() - s.hx();
                assertEquals(0, inner, 1e-4, s.bone() + " does not reach the middle: " + s);
            }
        }
    }

    /** A 64 by 32 armour texture painted only where {@code painted} says (texel x, y). */
    private static TextureMask mask(java.util.function.BiPredicate<Integer, Integer> painted) {
        boolean[] texels = new boolean[64 * 32];
        for (int y = 0; y < 32; y++) for (int x = 0; x < 64; x++) texels[y * 64 + x] = painted.test(x, y);
        return new TextureMask(64, 32, texels);
    }

    /** Vanilla leggings paint only the bottom of the torso: they do not hide her chest. */
    @Test
    void whatATextureLeavesClearHidesNothing() throws Exception {
        Rig rig = rig(Outfit.FIELD);
        Map<String, Integer> index = index(rig);
        HumanoidModel<?> model = armour(0.5F);
        Map<PlayerPart, List<ModelPart>> parts = new EnumMap<>(PlayerPart.class);
        parts.put(PlayerPart.BODY, List.of(model.body));
        FittedMesh legs = FittedMesh.build(parts, BodyFit.of(rig), index);
        // The torso's faces are rows 20 to 31 (front at 20-27 by 20-31, as vanilla lays them out); only rows 27 and on painted.
        TextureMask bottom = mask((x, y) -> y >= 27);
        Set<GeoCube> painted = new Covers(rig, index).hidden(List.of(new Covers.Covering(legs, List.of())), false);
        Set<GeoCube> clear = new Covers(rig, index).hidden(List.of(new Covers.Covering(legs, List.of(bottom))), false);
        List<GeoCube> top = all(rig, "FieldTop");
        assertTrue(top.stream().anyMatch(painted::contains), "a torso painted all over hid nothing of her top");
        assertTrue(top.stream().noneMatch(clear::contains), "a torso painted at the waist only hid her top: " + top.stream().filter(clear::contains).count());
    }

    /** A chest piece whose sleeves are painted on the upper arm only does not hide her hands. */
    @Test
    void sleevesPaintedAboveHideNoHands() throws Exception {
        Rig rig = rig(Outfit.FIELD);
        Map<String, Integer> index = index(rig);
        HumanoidModel<?> model = armour(1.0F);
        Map<PlayerPart, List<ModelPart>> parts = new EnumMap<>(PlayerPart.class);
        parts.put(PlayerPart.LEFT_ARM, List.of(model.leftArm));
        parts.put(PlayerPart.RIGHT_ARM, List.of(model.rightArm));
        FittedMesh sleeves = FittedMesh.build(parts, BodyFit.of(rig), index);
        TextureMask upper = mask((x, y) -> y < 26);
        Set<GeoCube> hidden = new Covers(rig, index).hidden(List.of(new Covers.Covering(sleeves, List.of(upper))), false);
        assertTrue(all(rig, "LeftHand").stream().noneMatch(hidden::contains), "her left hand was hidden under a sleeve painted above the elbow");
        assertTrue(all(rig, "RightHand").stream().noneMatch(hidden::contains), "her right hand was hidden under a sleeve painted above the elbow");
    }

    @Test
    void layersOverrideOnlyTheBonesTheyKeyAndFade() throws Exception {
        Rig rig = rig(Outfit.FIELD);
        Map<String, Clip> clips = Clip.read(json("animations/senryou_field.animation.json"));
        Animator animator = new Animator("base", "action");
        animator.play("base", clips.get("idle"), 0, 0);
        animator.apply(rig, 1.0F);
        float idleArm = rig.bone("RightArm").getRotZ();
        animator.play("action", clips.get("act_welcome"), 0.2F, 1.0F);
        animator.apply(rig, 1.0F);
        assertEquals(idleArm, rig.bone("RightArm").getRotZ(), 1e-5, "a clip fading in jumped at its first frame");
        animator.apply(rig, 1.8F);
        assertTrue(Math.abs(rig.bone("RightArm").getRotZ() - idleArm) > 1e-3 || Math.abs(rig.bone("LeftArm").getRotZ() - idleArm) > 1e-3,
                "the wave did not move an arm");
        animator.apply(rig, 10F);
        assertEquals(null, animator.playing("action"), "a clip that plays once did not end");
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
}
