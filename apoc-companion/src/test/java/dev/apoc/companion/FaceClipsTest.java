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
import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.face.Face;
import dev.apoc.companion.geo.GeoJson;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.companion.geo.cache.object.GeoQuad;
import dev.apoc.companion.geo.cache.object.GeoVertex;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.GsonHelper;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * Her faces' data (the companion spec, 表情), in every character's models, each outfit: a clip for each face, each keying only bones her model
 * has and only her head's (her ears and tail too); {@code face_rest} hides every part hidden by default and nothing of
 * her everyday face; each face shows what it keys; and the parts hidden by default do not move her eyes' height, which
 * goggles are fitted to.
 */
class FaceClipsTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));

    private static JsonObject json(String path) throws Exception {
        try (Reader r = Files.newBufferedReader(RESOURCES.resolve("assets/apoc_companion/" + path))) {
            return GsonHelper.parse(r);
        }
    }

    private record Model(Rig rig, Map<String, Clip> clips) {}

    private static Model model(String name) throws Exception {
        return new Model(new Rig(GeoJson.bake(json("geo/" + name + ".geo.json"))), Clip.read(json("animations/" + name + ".animation.json")));
    }

    /** {@code bone} and everything under it. */
    private static Set<String> under(Rig rig, String bone) {
        Set<String> out = new HashSet<>();
        collect(rig.bone(bone), out);
        return out;
    }

    // The first five never had the two dog expressions. Their own variants still have to be present.
    private static boolean optional(String model, Face face) {
        if (face == Face.COLLECT || face == Face.PECKISH) return !model.startsWith("haibara_yui_");
        if (face == face.fallback() || model.startsWith("makino_haru_") || model.startsWith("haibara_yui_")) return false;
        return !model.startsWith("uzuki_akari_") || face == Face.WELCOME || face == Face.WAIT;
    }

    private static void collect(GeoBone b, Set<String> out) {
        out.add(b.getName());
        for (GeoBone c : b.getChildBones()) collect(c, out);
    }

    /** A bone's scale times its parents': whether it is drawn at all. */
    private static float shown(GeoBone b) {
        float s = 1;
        for (GeoBone p = b; p != null; p = p.getParent()) s *= Math.abs(p.getScaleX() * p.getScaleY() * p.getScaleZ());
        return s;
    }

    /** {@code face} posed over {@code face_rest}, {@code at} seconds in, as her renderer layers them. */
    private static void pose(Model m, String face, float at) {
        Animator a = new Animator("rest", "face");
        a.play("rest", m.clips().get(Face.REST), 0, 0);
        a.play("face", m.clips().get(face), 0, 0);
        a.apply(m.rig(), at);
    }

    @Test
    void haruAlwaysHasEyesOrClosedLidsDuringABlink() throws Exception {
        for (String outfit : java.util.List.of("makino_haru_shop", "makino_haru_field", "makino_haru_beach", "makino_haru_swim")) {
            var blink = model(outfit).clips().get("act_blink");
            for (String side : java.util.List.of("Right", "Left")) {
                float[] eye = new float[3], lid = new float[3];
                for (int ms = 0; ms <= 210; ms++) {
                    blink.tracks().get(side + "Eye").position().sample(ms / 1000f, eye);
                    blink.tracks().get(side + "Lid").position().sample(ms / 1000f, lid);
                    assertTrue((eye[2] < .03f) != (lid[2] < -1.16f), outfit + " at " + ms + "ms");
                }
            }
        }
    }

    @Test
    void everyFaceIsThereAndKeysOnlyHerHead() throws Exception {
        for (String outfit : ModelFiles.all()) {
            Model m = model(outfit);
            Set<String> head = under(m.rig(), "Head");
            head.add("Tail");
            assertNotNull(m.clips().get(Face.REST), outfit + " has no " + Face.REST);
            for (Face f : Face.values()) {
                Clip c = m.clips().get(f.clip());
                if (c == null && optional(outfit, f)) {
                    assertNotNull(m.clips().get(f.fallback().clip()));
                    continue;
                }
                assertNotNull(c, outfit + " has no " + f.clip());
                assertEquals(Clip.Loop.LOOP, c.loop(), f.clip() + " does not loop");
                assertTrue(c.length() > 0 && c.length() <= 10, f.clip() + " is " + c.length() + " s long");
            }
            for (Clip c : m.clips().values()) {
                if (!c.name().startsWith("face_")) continue;
                for (String bone : c.tracks().keySet()) {
                    assertNotNull(m.rig().bone(bone), outfit + ": " + c.name() + " keys " + bone + ", which her model has not");
                    assertTrue(head.contains(bone), outfit + ": " + c.name() + " keys " + bone + ", not of her head");
                }
            }
            for (Map.Entry<String, Clip.Track> e : m.clips().get(Face.REST).tracks().entrySet()) {
                Clip.Track t = e.getValue();
                assertTrue(t.rotation() == null && t.position() == null && t.scale() != null, Face.REST + " does more than hide " + e.getKey());
            }
        }
    }

    @Test
    void theEverydayFaceHidesWhatIsHiddenAndNothingElse() throws Exception {
        for (String outfit : ModelFiles.all()) {
            Model m = model(outfit);
            Set<String> hidden = m.clips().get(Face.REST).tracks().keySet();
            assertTrue(hidden.size() > 30, outfit + ": only " + hidden.size() + " parts hidden by default");
            pose(m, Face.DEFAULT.clip(), 0.5F);
            for (Map.Entry<String, GeoBone> e : m.rig().bones().entrySet()) {
                boolean drawn = shown(e.getValue()) > 0;
                if (hidden.contains(e.getKey())) assertFalse(drawn, outfit + ": " + e.getKey() + " shows in her everyday face");
            }
            for (String everyday : new String[] {"RightEye", "LeftEye", "RightIris", "LeftIris", "RightEyeShine", "RightLash", "LeftLash", "SmileSoft",
                    "RightLid", "SmileOpen", "Head", "Hair"}) {
                assertTrue(shown(m.rig().bone(everyday)) > 0, outfit + ": " + everyday + " is hidden in her everyday face");
            }
            // No part hidden by default sits under another: a face shows a part by its own bone.
            for (String h : hidden) {
                for (GeoBone p = m.rig().bone(h).getParent(); p != null; p = p.getParent()) {
                    assertFalse(hidden.contains(p.getName()), outfit + ": " + h + " is under " + p.getName() + ", also hidden");
                }
            }
        }
    }

    @Test
    void eachFaceShowsWhatItKeys() throws Exception {
        for (String outfit : ModelFiles.all()) {
            Model m = model(outfit);
            for (Face f : Face.values()) {
                Clip c = m.clips().get(f.clip());
                if (c == null && optional(outfit, f)) {
                    assertNotNull(m.clips().get(f.fallback().clip()));
                    continue;
                }
                pose(m, f.clip(), 0.01F);
                float[] v = new float[3];
                for (Map.Entry<String, Clip.Track> e : c.tracks().entrySet()) {
                    if (e.getValue().scale() == null) continue;
                    e.getValue().scale().sample(0, v);
                    if (v[0] < 0.5F) continue;
                    assertTrue(shown(m.rig().bone(e.getKey())) > 0, outfit + ": " + f.clip() + " keys " + e.getKey() + " up, but it is not drawn");
                }
            }
        }
    }

    @Test
    void whatIsHiddenDoesNotMoveHerEyes() throws Exception {
        for (String outfit : ModelFiles.all()) {
            Model m = model(outfit);
            Set<String> hidden = m.clips().get(Face.REST).tracks().keySet();
            float[] y = {Float.MAX_VALUE, -Float.MAX_VALUE};
            heights(m.rig().bone("Eyes"), hidden, y);
            BodyFit fit = BodyFit.of(m.rig());
            assertNotNull(fit);
            assertEquals((y[0] + y[1]) / 2, fit.eyes(), 1e-4, outfit + ": the parts hidden by default move her eyes' height");
        }
    }

    private static void heights(GeoBone bone, Set<String> hidden, float[] y) {
        if (hidden.contains(bone.getName())) return;
        for (GeoCube cube : bone.getCubes()) {
            for (GeoQuad quad : cube.quads()) {
                if (quad == null) continue;
                for (GeoVertex v : quad.vertices()) {
                    float h = Covers.cubeMatrix(cube).transformPosition(new Vector3f(v.position()).mul(16)).y;
                    y[0] = Math.min(y[0], h);
                    y[1] = Math.max(y[1], h);
                }
            }
        }
        for (GeoBone c : bone.getChildBones()) heights(c, hidden, y);
    }
}
