package dev.apoc.companion.client.motion;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import dev.apoc.companion.client.anim.Animator;
import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.client.ragdoll.RigFrames;
import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.GeoJson;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.ragdoll.Maths;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

class SecondaryMotionTest {
    private static final Path ROOT = Path.of(System.getProperty("apoc.resources"), "assets/apoc_companion");

    record Fixture(Rig rig, MotionProfile profile) {}

    private static JsonObject json(String path) throws Exception {
        return GsonHelper.parse(Files.readString(ROOT.resolve(path)));
    }

    private static Fixture open(String model) throws Exception {
        Rig rig = new Rig(GeoJson.bake(json("geo/" + model + ".geo.json")));
        return new Fixture(rig, MotionProfile.read(rig, json("secondary_motion/" + model + ".json")));
    }

    private static double turn(double[] a, GeoBone bone) {
        return Maths.len(Maths.log(Maths.qmul(Maths.inv(a), RigFrames.local(bone))));
    }

    @Test
    void everyOutfitRunsOverRealClipsWithoutMovingBodyOrSockets() throws Exception {
        for (String character : new String[]{"nekoyashiki", "kotoba", "kosaka_akane", "senryou"}) {
            for (String outfit : new String[]{"field", "shop", "beach", "swim"}) {
                String model = character + "_" + outfit;
                Fixture f = open(model);
                Map<String, Clip> clips = Clip.read(json("animations/" + model + ".animation.json"));
                Animator player = new Animator("rest", "base", "face");
                player.play("rest", clips.get("face_rest"), 0, 0);
                player.play("base", clips.get("run"), 0, 0);
                player.play("face", clips.get("face_happy"), 0, 0);
                SecondaryMotion motion = new SecondaryMotion();
                Map<String, Double> limits = new HashMap<>();
                for (var joint : f.profile.joints) limits.put(joint.bone().getName(), joint.limit());
                assertTrue(limits.containsKey("Right_ear") && limits.containsKey("Tail"));
                boolean moved = false;
                Map<String, double[]> raw = new HashMap<>();
                for (int i = 0; i <= 48; i++) {
                    float time = i / 40F;
                    player.apply(f.rig, time);
                    f.rig.bones().forEach((n,b) -> raw.put(n, RigFrames.local(b)));
                    motion.apply(f.profile, time, 1000, 64, Math.min(time * 5, 3), i * 2, 1, false, false, false);
                    for (GeoBone bone : f.rig.bones().values()) {
                        String n = bone.getName();
                        double angle = turn(raw.get(n), bone);
                        assertTrue(angle <= limits.getOrDefault(n, 0.0) + 1e-5, () -> model + " " + n + ": " + angle);
                        if (angle > .01) moved = true;
                    }
                }
                assertTrue(moved, model);
            }
        }
    }

    private static double[] pose(Fixture f, SecondaryMotion m, double t, double x, boolean wet) {
        f.rig.toRest();
        m.apply(f.profile, t, x, 64, 0, 180, 1, wet, false, false);
        return RigFrames.local(f.rig.bone("Right_ear"));
    }

    @Test
    void sameRigDifferentEntitiesNoFeedbackOrStaleKick() throws Exception {
        Fixture f = open("kotoba_beach");
        SecondaryMotion a = new SecondaryMotion(), b = new SecondaryMotion();
        double[] rest = pose(f, a, 0, 0, false);
        pose(f, b, 0, 100, false);
        double[] kicked = pose(f, a, .05, .2, false);
        assertTrue(turn(rest, f.rig.bone("Right_ear")) > .01);
        assertArrayEquals(rest, pose(f, b, .05, 100, false), 1e-6);
        assertArrayEquals(kicked, pose(f, a, .05, .2, false), 1e-6);
        assertArrayEquals(rest, pose(f, a, .10, 12, false), 1e-6);
        pose(f, a, .15, 12.2, false);
        assertArrayEquals(rest, pose(f, a, 2, 12.2, false), 1e-6);
        pose(f, a, 2.05, 12.5, false);
        a.reset();
        assertArrayEquals(rest, pose(f, a, 2.10, 12.5, false), 1e-6);
        pose(f, a, 2.15, 12.8, false);
        assertArrayEquals(rest, pose(open("kotoba_swim"), a, 2.2, 12.8, false), 1e-6);
    }

    @Test
    void fixedStepsMatchAtDifferentRenderRatesAndSettleAtRest() throws Exception {
        Fixture f = open("senryou_swim");
        double[] reference = null;
        for (int fps : new int[]{20, 30, 60, 144}) {
            SecondaryMotion m = new SecondaryMotion();
            double[] rest = pose(f, m, 0, 0, false);
            for (int i = 1; i <= fps; i++) pose(f, m, (double)i / fps, 3.0 * i / fps, false);
            double[] stopped = pose(f, m, 1.05, 3, false);
            assertTrue(turn(rest, f.rig.bone("Right_ear")) > .005);
            if (reference == null) reference = stopped;
            assertArrayEquals(reference, stopped, 1e-6);
            for (int i = 22; i <= 55; i++) pose(f, m, i / 20., 3, false);
            assertEquals(0, turn(rest, f.rig.bone("Right_ear")), 1e-5);
        }
    }

    @Test
    void wetMotionIsDampedAndGearLocksTheRightParts() throws Exception {
        Fixture f = open("kosaka_akane_beach");
        SecondaryMotion m = new SecondaryMotion();
        GeoBone ear = f.rig.bone("Right_ear"), chest = f.rig.bone("ChestFront");
        double[] rest = pose(f, m, 0, 0, false);
        double[] top = RigFrames.local(chest);
        pose(f, m, .05, .1, false);
        double dry = turn(rest, ear);
        m.reset();
        pose(f, m, 0, 0, true);
        pose(f, m, .05, .1, true);
        assertTrue(turn(rest, ear) > 0 && turn(rest, ear) < dry);
        f.rig.toRest();
        m.apply(f.profile, .10, .1, 64.18, 0, 180, 1, false, false, false);
        assertTrue(turn(top, chest) > .001);
        f.rig.toRest();
        m.apply(f.profile, .15, .2, 64, 0, 180, 1, false, true, true);
        assertEquals(0, turn(rest, ear), 1e-6);
        assertEquals(0, turn(top, chest), 1e-6);
        assertArrayEquals(rest, pose(f, m, .20, .2, false), 1e-6);
    }

    @Test
    void differentStrandsLagSeparatelyAndTheFrontRespondsToRollWithoutTiltingTheWaist() throws Exception {
        Fixture f = open("kotoba_beach");
        SecondaryMotion m = new SecondaryMotion();
        pose(f, m, 0, 0, false);
        GeoBone trunk = f.rig.bone("UpperBody"), top = f.rig.bone("FieldTop"), front = f.rig.bone("ChestFront");
        double[] fixed = RigFrames.local(top);
        trunk.setRotZ(.17f);
        m.apply(f.profile, .05, 0, 64, 0, 180, 1, false, false, false);
        assertTrue(Math.abs(front.getRotZ()) > .002);
        assertEquals(0, turn(fixed, top), 1e-6);
        for (int i = 2; i <= 5; i++) pose(f, m, i * .05, .25, false);
        assertTrue(turn(RigFrames.local(f.rig.bone("Fall3End")), f.rig.bone("Fall0End")) > .001);
    }

    @Test
    void sustainedRunSweepsHairBackUntilSheStops() throws Exception {
        Fixture f = open("kotoba_beach");
        SecondaryMotion m = new SecondaryMotion();
        GeoBone strand = f.rig.bone("Fall3");
        double[] rest = RigFrames.local(strand);
        for (int i = 0; i <= 120; i++) {
            f.rig.toRest();
            m.apply(f.profile, i / 60., 0, 64, -i / 12., 180, 1, false, false, false);
        }
        assertTrue(strand.getRotX() < -.06);
        for (int i = 121; i <= 270; i++) {
            f.rig.toRest();
            m.apply(f.profile, i / 60., 0, 64, -10, 180, 1, false, false, false);
        }
        assertEquals(0, turn(rest, strand), 1e-4);
    }

    @Test
    void animatedLegPushesClothOutEvenWithoutSpringInertia() throws Exception {
        Fixture f = open("kotoba_beach");
        JsonObject file = GsonHelper.parse("""
                {"version":2,"bones":[{"bone":"RightBreeze","kind":"cloth","tip":[0,-4,-2.85],
                "hz":3,"damping":0.7,"inertia":0,"limit":25,"contacts":[
                {"body":"RightLeg","from":[0,0,0],"to":[0,-8,0],"radius":2.52}]}]}
                """);
        MotionProfile profile = MotionProfile.read(f.rig, file);
        SecondaryMotion m = new SecondaryMotion();
        GeoBone hem = f.rig.bone("RightBreeze");
        double[] raw = RigFrames.local(hem);
        m.apply(profile, 0, 0, 64, 0, 180, 1, false, false, false);
        assertEquals(0, turn(raw, hem), 1e-6);
        f.rig.toRest();
        GeoBone leg = f.rig.bone("RightLeg");
        leg.setRotX(.46f);
        m.apply(profile, .05, 0, 64, 0, 180, 1, false, false, false);
        assertTrue(hem.getRotX() > .02 && hem.getRotX() <= Math.toRadians(25));
        assertEquals(.46f, leg.getRotX());
        var contact = file.getAsJsonArray("bones").get(0).getAsJsonObject().getAsJsonArray("contacts").get(0).getAsJsonObject();
        contact.addProperty("radius", -1);
        assertThrows(IllegalArgumentException.class, () -> MotionProfile.read(f.rig, file));
        contact.addProperty("radius", 2);
        contact.addProperty("body", "missing");
        assertThrows(IllegalArgumentException.class, () -> MotionProfile.read(f.rig, file));
    }

    @Test
    void noMotionWhenDisabledAndNoStaleHistoryOnReturn() throws Exception {
        assertEquals(1, MotionConfig.fade(24, 40));
        assertEquals(.5, MotionConfig.fade(32, 40));
        assertEquals(0, MotionConfig.fade(48, 40));
        Fixture f = open("nekoyashiki_beach");
        SecondaryMotion m = new SecondaryMotion();
        double[] original = pose(f, m, 0, 0, false);
        pose(f, m, .05, .1, false);
        f.rig.toRest();
        m.apply(f.profile, .10, 0, 64, 0, 180, 0, false, false, false);
        assertEquals(0, turn(original, f.rig.bone("Right_ear")), 1e-6);
        assertArrayEquals(original, pose(f, m, .15, .3, false), 1e-6);
        m.apply(MotionProfile.OFF, .17, 0, 64, 0, 180, 1, false, false, false);
        assertArrayEquals(original, pose(f, m, .19, .6, false), 1e-6);
    }

    @Test
    void invalidProfilesCannotDriveTheSkeletonOrBreakTheRig() throws Exception {
        Fixture f = open("nekoyashiki_beach");
        for (String name : new String[]{"Root", "RightHand", "PistolLocator", "RightEye", "SmileSoft", "Head", "Unknown", "HelmetFitBangs"}) {
            JsonObject o = json("secondary_motion/nekoyashiki_beach.json");
            o.getAsJsonArray("bones").get(0).getAsJsonObject().addProperty("bone", name);
            assertThrows(IllegalArgumentException.class, () -> MotionProfile.read(f.rig, o));
        }
        JsonObject o = json("secondary_motion/nekoyashiki_beach.json");
        var bones = o.getAsJsonArray("bones");
        bones.add(bones.get(0));
        assertThrows(IllegalArgumentException.class, () -> MotionProfile.read(f.rig, o));
        bones.remove(bones.size() - 1);
        bones.get(0).getAsJsonObject().addProperty("hz", Double.NaN);
        assertThrows(IllegalArgumentException.class, () -> MotionProfile.read(f.rig, o));
    }
}
