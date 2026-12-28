package dev.apoc.companion.client.wet;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import dev.apoc.companion.client.anim.Animator;
import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.client.motion.MotionProfile;
import dev.apoc.companion.client.motion.SecondaryMotion;
import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.GeoJson;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.util.GsonHelper;
import org.junit.jupiter.api.Test;

class ShoreActionTest {
    private static final Path ROOT = Path.of(System.getProperty("apoc.resources"), "assets/apoc_companion");

    private static JsonObject read(String path) throws Exception {
        return GsonHelper.parse(Files.readString(ROOT.resolve(path)));
    }

    private record Model(Rig rig, Map<String, Clip> clips, ShoreAction action, MotionProfile motion) {}

    private static Model model(String name) throws Exception {
        Rig rig = new Rig(GeoJson.bake(read("geo/" + name + ".geo.json")));
        var clips = Clip.read(read("animations/" + name + ".animation.json"));
        String key = read("wetness/" + name + ".json").get("response").getAsString();
        return new Model(rig, clips, ShoreAction.read(read("shore/" + key + ".animation.json"), rig, clips),
                MotionProfile.read(rig, read("secondary_motion/" + name + ".json")));
    }

    @Test
    void oneTakePerImmersionWaitsForAFootingAndNeverResumes() throws Exception {
        var m = model("senryou_beach");
        var clock = new ShoreAction.Playback();
        Wetness wet = new Wetness();
        for (int i = 0; i < 200; i++) {
            wet.tick(.25, true, false);
            clock.tick(m.action, wet.shoreTicks(), true, false);
            assertFalse(clock.playing(m.action));
        }
        for (int i = 0; i < 25; i++) wet.tick(2, false, false);
        for (int i = 0; i <= 11; i++) {
            wet.tick(0, false, false);
            clock.tick(m.action, wet.shoreTicks(), i >= 8, false);
            assertEquals(i == 11, clock.playing(m.action));
        }
        assertEquals(0, clock.elapsed());
        for (int i = 12; i < 160; i++) {
            wet.tick(0, false, false);
            clock.tick(m.action, wet.shoreTicks(), true, i == 15);
            assertEquals(i < 15, clock.playing(m.action));
        }
        for (int i = 0; i < 100; i++) {
            clock.tick(m.action, i, i > 56, false);
            assertFalse(clock.playing(m.action));
        }
    }

    @Test
    void brieflySteppingBackIntoWaterDoesNotRestartWhileStillWet() {
        Wetness wet = new Wetness();
        for (int i = 0; i < 20; i++) wet.tick(1.8, false, false);
        wet.tick(0, false, false);
        assertEquals(0, wet.shoreTicks());
        wet.tick(1, false, false);
        wet.tick(0, false, false);
        assertTrue(wet.shoreTicks() > 100);
    }

    @Test
    void equipmentMotionAndChangingOutfitsCancelWithoutAReplay() throws Exception {
        var a = model("nekoyashiki_swim").action;
        var b = model("nekoyashiki_beach").action;
        var play = new ShoreAction.Playback();
        for (int test = 0; test < 4; test++) {
            for (int t = 0; t < 8; t++) play.tick(a, t, true, false);
            assertTrue(play.playing(a));
            play.tick(test == 1 ? b : a, test == 2 ? 1000 : 8, test != 0, test == 3);
            assertFalse(play.playing(a));
            assertFalse(play.playing(b));
            for (int t = 9; t < 24; t++) play.tick(a, t, true, false);
            assertFalse(play.playing(a));
        }
    }

    @Test
    void haruShakesHerEarsBeforeHerPonytailAndFinishesWithAWag() throws Exception {
        for (String outfit : List.of("shop", "field", "beach", "swim")) {
            var m = model("makino_haru_" + outfit);
            var action = m.action;
            assertTrue(action.body().tracks().keySet().containsAll(List.of("RightVelvet", "LeftVelvet", "Pony6", "Tail10")));
            var first = new java.util.HashMap<Integer, Integer>();
            for (var cue : action.sprays()) first.merge(cue.tip(), cue.tick(), Math::min);
            int hair = first.get(ShoreAction.PONY);
            assertTrue(first.get(0) < hair && first.get(1) < hair && hair < first.get(3));
            assertTrue(action.faces().stream().anyMatch(f -> f.clip().name().equals("face_praise")));
            float[] right = new float[3], left = new float[3];
            var head = action.body().tracks().get("Head").rotation();
            head.sample(.50F, right);
            head.sample(.68F, left);
            assertTrue(right[1] * left[1] < 0 && Math.abs(right[1] - left[1]) > 30, "no side-to-side shake");
        }
    }

    @Test
    void allOutfitsSampleAllFacialAndBodyCuesAndReturnToIdle() throws Exception {
        for (String name : dev.apoc.companion.ModelFiles.all()) {
            Model m = model(name);
            var clip = m.action.body();
            assertTrue(clip.tracks().keySet().containsAll(List.of("RightArm", "LeftArm", "Head", "Tail", "Right_ear", "Left_ear")), name);
            assertFalse(clip.tracks().containsKey("Root"));
            assertEquals("face_default", m.action.face(clip.length()).name());
            assertTrue(m.action.faces().size() >= 5);
            assertFalse(m.action.sprays().isEmpty());
            var animator = new Animator("rest", "base", "face", "shore");
            animator.play("rest", m.clips.get("face_rest"), 0, 0);
            animator.play("base", m.clips.get("idle"), 0, 0);
            var physics = new SecondaryMotion();
            Wetness wet = new Wetness();
            for (int i = 0; i < 25; i++) wet.tick(2, false, false);
            var clock = new ShoreAction.Playback();
            for (int tick = 0; tick <= 110; tick++) {
                wet.tick(0, false, false);
                clock.tick(m.action, wet.shoreTicks(), true, false);
                float now = tick / 20F;
                if (clock.playing(m.action)) {
                    animator.play("shore", clip, .12F, now, clock.time(0));
                    animator.play("face", m.action.face(clock.time(0)), 0, now);
                } else {
                    animator.stop("shore", .14F, now);
                    animator.play("face", m.clips.get("face_default"), .12F, now);
                }
                animator.apply(m.rig, now);
                physics.apply(m.motion, now, 0, 64, 0, 180, 1, false, false, false, wet);
                for (var bone : m.rig.bones().values()) {
                    assertTrue(Float.isFinite(bone.getRotX() + bone.getRotY() + bone.getRotZ() + bone.getPosY()), name);
                }
            }
            assertNull(animator.playing("shore"));
            assertEquals(0, m.rig.bone("AllBody").getPosY(), .001);
            assertEquals(0, m.rig.bone("RightArm").getRotX(), .001);
        }
    }
}
