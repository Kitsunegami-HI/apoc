package dev.apoc.companion;

import static dev.apoc.companion.ragdoll.Maths.len;
import static dev.apoc.companion.ragdoll.Maths.rot;
import static dev.apoc.companion.ragdoll.Maths.sub;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.apoc.companion.client.anim.Animator;
import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.client.ragdoll.RagdollSetup;
import dev.apoc.companion.client.ragdoll.RigFrames;
import dev.apoc.companion.client.ragdoll.RigPoser;
import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.GeoJson;
import dev.apoc.companion.ragdoll.Box;
import dev.apoc.companion.ragdoll.CompanionDoll;
import dev.apoc.companion.ragdoll.Doll;
import dev.apoc.companion.ragdoll.Maths;
import dev.apoc.companion.ragdoll.RagdollConfig;
import dev.apoc.companion.ragdoll.Seg;
import dev.apoc.companion.ragdoll.Skeleton;
import dev.apoc.companion.ragdoll.TailChain;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Between her bones and the ragdoll: the pose her clips give is the pose the lead's tools start from (her skeleton files'
 * idle pose, and V10's frames of her clips); what the ragdoll writes back is drawn where it lies; her skeleton files fit
 * her models (and what is worked out from the bones agrees with them where it can); and her tail on her clips (V10's four
 * previews) stays out of the ground.
 */
class RagdollRigTest {
    static final String[] OUTFITS = RagdollRegressionTest.OUTFITS;

    static Rig rig(String outfit) throws Exception {
        return new Rig(GeoJson.bake(RagdollRegressionTest.json(RagdollRegressionTest.MAIN.resolve("assets/apoc_companion/geo/senryou_" + outfit + ".geo.json")).getAsJsonObject()));
    }

    static Map<String, Clip> clips(String outfit) throws Exception {
        return Clip.read(RagdollRegressionTest.json(RagdollRegressionTest.MAIN.resolve("assets/apoc_companion/animations/senryou_" + outfit + ".animation.json")).getAsJsonObject());
    }

    static RagdollSetup setup(String outfit, Rig rig) throws Exception {
        return RagdollSetup.of(rig, RagdollRegressionTest.config(outfit), RagdollRegressionTest.skeleton(outfit));
    }

    /** Her bones at {@code time} seconds into {@code clip}. */
    static void play(Rig rig, Clip clip, float time) {
        Animator animator = new Animator("base");
        animator.play("base", clip, 0, 0);
        animator.apply(rig, time);
    }

    /** Whether two turns are the same, by where they take three axes. */
    static double turnGap(double[] q, double[] r) {
        double worst = 0;
        for (double[] axis : new double[][] {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}}) worst = Math.max(worst, len(sub(rot(q, axis), rot(r, axis))));
        return worst;
    }

    @Test
    void herSkeletonFilesFitHerModels() throws Exception {
        for (String k : OUTFITS) {
            Rig rig = rig(k);
            RagdollSetup setup = setup(k, rig);
            assertFalse(setup.derived, k + ": her skeleton file does not fit her model");
            assertTrue(setup.hasTail(), k + " has no tail");
            assertEquals(15, setup.skeleton.segments().size());
            // The other settings file, default.json, has no tail: her body alone.
            RagdollConfig plain = RagdollConfig.read(RagdollRegressionTest.json(RagdollRegressionTest.MAIN.resolve("assets/apoc_companion/ragdoll/default.json")).getAsJsonObject());
            assertTrue(plain.tail() == null && !RagdollSetup.of(rig, plain, RagdollRegressionTest.skeleton(k)).hasTail(), "default.json moves a tail");
        }
    }

    /** What is worked out from her bones: the joints on her skeleton files' anchors, her tail's pivots, ways and corners as hers. */
    @Test
    void whatIsWorkedOutFromHerBonesAgreesWithHerFiles() throws Exception {
        for (String k : OUTFITS) {
            Rig rig = rig(k);
            Skeleton hers = RagdollRegressionTest.skeleton(k), ours = RagdollSetup.derive(rig, RagdollRegressionTest.config(k));
            for (int i = 0; i < 15; i++) {
                Skeleton.Segment a = hers.segments().get(i), b = ours.segments().get(i);
                assertEquals(a.name(), b.name());
                assertEquals(a.parent(), b.parent(), a.name() + "'s parent");
                assertTrue(len(sub(a.anchor(), b.anchor())) < 1e-4, k + " " + a.name() + "'s joint");
            }
            assertEquals(10, ours.chain().size());
            for (int i = 0; i < 10; i++) {
                Skeleton.TailBone a = hers.chain().get(i), b = ours.chain().get(i);
                assertTrue(len(sub(a.c(), b.c())) < 1e-4, k + " " + a.name() + "'s pivot");
                if (i < 9) assertTrue(len(sub(a.axis(), b.axis())) < 1e-4, k + " " + a.name() + "'s way");
                assertEquals(a.verts().length, b.verts().length, a.name() + "'s corners");
                for (int v = 0; v < a.verts().length; v++) assertTrue(len(sub(a.verts()[v], b.verts()[v])) < 1e-3, k + " " + a.name() + " corner " + v);
            }
            // A model with no skeleton file of its own takes the worked-out one, and it works.
            RagdollSetup derived = RagdollSetup.of(rig, RagdollRegressionTest.config(k), null);
            assertTrue(derived.derived && derived.hasTail());
        }
    }

    /** Her idle at its start, as her clips pose her, is the pose the lead's pages and tests start from. */
    @Test
    void herClipsPoseHerAsTheLeadsToolsDo() throws Exception {
        for (String k : OUTFITS) {
            Rig rig = rig(k);
            RagdollSetup setup = setup(k, rig);
            play(rig, clips(k).get("idle"), 0);
            List<Seg> body = RigPoser.body(rig, setup);
            for (int i = 0; i < 15; i++) {
                Skeleton.Segment g = setup.skeleton.segments().get(i);
                assertTrue(len(sub(body.get(i).p, g.pos())) < 2e-4, k + " " + g.name() + " at " + java.util.Arrays.toString(body.get(i).p));
                assertTrue(turnGap(body.get(i).q, Maths.fromMat(g.rot())) < 2e-4, k + " " + g.name() + "'s turn");
            }
        }
    }

    /** V10's frames of her clips (every fifth, 20 a second; not the carried preview): each body and the tail's root, as her clips pose her. */
    @Test
    void herClipsPoseHerAsV10sFrames() throws Exception {
        for (String k : OUTFITS) {
            Rig rig = rig(k);
            RagdollSetup setup = setup(k, rig);
            Map<String, Clip> clips = clips(k);
            JsonObject frames = RagdollRegressionTest.json(RagdollRegressionTest.TEST.resolve("ragdoll/motion_" + k + ".json")).getAsJsonObject();
            int checked = 0;
            double worst = 0, worstTurn = 0;
            for (Map.Entry<String, JsonElement> clip : frames.entrySet()) {
                // Her carried preview swings the body along a shoulder's path besides the clip: not her clip's pose alone.
                if (clip.getKey().equals("carried_shoulder")) continue;
                for (Map.Entry<String, JsonElement> frame : clip.getValue().getAsJsonObject().entrySet()) {
                    // Her preview steps a looping clip at 20 a second, and spreads one that plays once over its length.
                    Clip c = clips.get(clip.getKey());
                    int n = (int) Math.ceil(c.length() * 20), i0 = Integer.parseInt(frame.getKey());
                    play(rig, c, c.loop() == Clip.Loop.LOOP ? i0 / 20F : i0 * c.length() / (n - 1));
                    List<Seg> body = RigPoser.body(rig, setup);
                    double[][] root = RigPoser.tailRoot(rig, setup);
                    JsonArray entries = frame.getValue().getAsJsonArray();
                    for (int i = 0; i < 16; i++) {
                        double[] e = new double[12];
                        for (int j = 0; j < 12; j++) e[j] = entries.get(i).getAsJsonArray().get(j).getAsDouble();
                        double[] p = {e[0], e[1], e[2]}, q = Maths.fromMat(new double[][] {{e[3], e[4], e[5]}, {e[6], e[7], e[8]}, {e[9], e[10], e[11]}});
                        double[] ourP = i < 15 ? body.get(i).p : root[0], ourQ = i < 15 ? body.get(i).q : root[1];
                        double gap = len(sub(p, ourP)), turn = turnGap(q, ourQ);
                        worst = Math.max(worst, gap);
                        worstTurn = Math.max(worstTurn, turn);
                    }
                    checked++;
                }
            }
            assertTrue(worst < 1e-4 && worstTurn < 1e-4, k + ": her clips pose her off V10's frames by " + worst + ", turned " + worstTurn);
            assertTrue(checked > 30, "too few frames: " + checked);
        }
    }

    /**
     * What the ragdoll writes back is drawn where it lies: after a fall, each body drawn from the bones is the ragdoll's
     * body, and each tail bone hangs as the tail lies.
     */
    @Test
    void whatIsWrittenBackIsWhereItLies() throws Exception {
        for (String k : OUTFITS) {
            Rig rig = rig(k);
            RagdollSetup setup = setup(k, rig);
            for (int ground = 0; ground < 5; ground += 2) {
                List<Box> boxes = RagdollRegressionTest.scene(ground);
                CompanionDoll doll = new CompanionDoll(Doll.fromRig(setup.skeleton, setup.config, boxes, RagdollRegressionTest.HITS[ground % 4], 2.3), setup.skeleton.chain(), boxes);
                for (int t = 0; t < 30; t++) doll.tick();
                play(rig, clips(k).get("downed"), 0.3F);
                RigPoser.write(rig, setup, doll.b);
                RigPoser.TailPose.of(doll.tail, doll.tail.mesh).write(rig, setup);
                List<Seg> drawn = RigPoser.body(rig, setup);
                for (int i = 0; i < 15; i++) {
                    assertTrue(len(sub(drawn.get(i).p, doll.b.get(i).p)) < 2e-3, k + " " + doll.b.get(i).name + " drawn " + len(sub(drawn.get(i).p, doll.b.get(i).p)) + " off");
                    assertTrue(turnGap(drawn.get(i).q, doll.b.get(i).q) < 2e-4, k + " " + doll.b.get(i).name + "'s turn");
                }
                RigFrames frames = new RigFrames(rig);
                for (int i = 0; i < 10; i++) {
                    Seg want = doll.tail.mesh.get(i);
                    RigFrames.Frame f = frames.of(setup.skeleton.chain().get(i).name());
                    double[] pivot = f.apply(setup.skeleton.chain().get(i).c());
                    assertTrue(len(sub(pivot, want.p)) < 2e-3, k + " tail " + i + " drawn " + len(sub(pivot, want.p)) + " off");
                    assertTrue(turnGap(f.q(), want.q) < 2e-4, k + " tail " + i + "'s turn");
                }
            }
        }
    }

    /** GeckoLib's angles and quaternions, both ways. */
    @Test
    void anglesGoBothWays() {
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < 1000; i++) {
            double x = (random.nextDouble() - .5) * 6, y = (random.nextDouble() - .5) * 3, z = (random.nextDouble() - .5) * 6;
            double[] q = RigFrames.euler(x, y, z);
            float[] a = RigFrames.angles(q);
            assertTrue(turnGap(q, RigFrames.euler(a[0], a[1], a[2])) < 1e-5, "angles " + x + " " + y + " " + z);
        }
        // As JOML turns them (GeckoLib's draw): z, then y, then x.
        org.joml.Quaternionf joml = new org.joml.Quaternionf().rotationZYX(0.3F, -0.7F, 1.1F);
        double[] ours = RigFrames.euler(1.1, -0.7, 0.3);
        assertTrue(turnGap(new double[] {joml.x, joml.y, joml.z, joml.w}, ours) < 1e-6);
    }

    /**
     * V10's previews of her tail on her clips (104 ticks each, on flat ground): down but awake, it moves and stays out of
     * the ground; getting up ({@code downed}, then {@code act_get_up}, then {@code idle}), it goes back to its own curve;
     * carried, it hangs; standing, it is as her model has it.
     */
    @Test
    void herTailOnHerClipsStaysOutOfTheGround() throws Exception {
        for (String k : OUTFITS) {
            Rig rig = rig(k);
            RagdollSetup setup = setup(k, rig);
            Map<String, Clip> clips = clips(k);
            List<Box> ground = RagdollRegressionTest.scene(0);
            for (String mode : List.of("downed", "act_get_up", "carried_shoulder")) {
                TailChain tail = null;
                double peak = 0;
                int ticks = mode.equals("downed") ? 35 + 104 : 104;
                for (int age = 0; age < ticks; age++) {
                    String clip = mode;
                    int index = age;
                    if (mode.equals("act_get_up")) {
                        if (age < 35) clip = "downed";
                        else if (age < 73) index -= 35;
                        else {
                            clip = "idle";
                            index -= 73;
                        }
                    }
                    play(rig, clips.get(clip), index / 20F);
                    List<Seg> segs = RigPoser.body(rig, setup);
                    double[][] root = RigPoser.tailRoot(rig, setup);
                    TailChain.Body body = new TailChain.Body(segs, root[0], root[1]);
                    if (tail == null) tail = new TailChain(setup.skeleton.chain(), setup.config.tail(), body, ground);
                    tail.integrate(body, ground, setup.config.gravity(), false);
                    List<Seg> mesh = tail.mesh;
                    if (mode.equals("act_get_up") && age >= 56) {
                        double t = Math.min(1, (age - 56) / 27.0);
                        mesh = tail.recovered(t * t * (3 - 2 * t));
                    }
                    if (mode.equals("downed") && age < 35) continue;
                    for (int i = 0; i < 10; i++) {
                        assertTrue(Double.isFinite(mesh.get(i).p[0]) && Double.isFinite(mesh.get(i).q[3]));
                        peak = Math.max(peak, tail.depth(i, mesh.get(i), ground));
                    }
                }
                assertTrue(peak < .01, k + " " + mode + ": her tail " + peak + " into the ground");
                if (mode.equals("act_get_up")) {
                    // Back on her own curve: as her model has it on its root.
                    List<Seg> fixed = tail.fixed(), back = tail.recovered(1);
                    for (int i = 0; i < 10; i++) assertTrue(len(sub(fixed.get(i).p, back.get(i).p)) < 1e-6 && turnGap(fixed.get(i).q, back.get(i).q) < 1e-6);
                }
            }
        }
    }
}
