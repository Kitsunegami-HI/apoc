package dev.apoc.companion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.apoc.companion.client.anim.Animator;
import dev.apoc.companion.client.anim.Clip;
import dev.apoc.companion.client.fit.BodyFit;
import dev.apoc.companion.client.fit.Covers;
import dev.apoc.companion.client.fit.FittedMesh;
import dev.apoc.companion.client.fit.PlayerPart;
import dev.apoc.companion.client.render.CompanionRenderer;
import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.GeoJson;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.companion.geo.cache.object.GeoQuad;
import dev.apoc.companion.geo.cache.object.GeoVertex;
import dev.apoc.companion.geo.util.RenderUtil;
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
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Her bangs under a helmet (the companion spec, section 2), in every outfit of every character that takes gear: a helmet goes round her skull and
 * {@code BaseHair}, so it is no bigger for her {@code HelmetFit…} groups; those hold all of her hair that would stand out
 * in front of it, and nothing hides them by itself; her clip {@code gear_helmet}, played while something is on her head
 * and only then, tucks every cube of them in behind the helmet's front.
 */
class HelmetFitTest {
    private static final Path RESOURCES = Path.of(System.getProperty("apoc.resources"));
    /** How far a cube may come up to a helmet's front and still count as behind it, in model units. */
    private static final float SLACK = 0.02F;

    private static JsonObject json(String path) throws Exception {
        try (Reader r = Files.newBufferedReader(RESOURCES.resolve("assets/apoc_companion/" + path))) {
            return GsonHelper.parse(r);
        }
    }

    private record Model(Rig rig, Map<String, Clip> clips, Map<String, Integer> index) {}

    private static Model model(String model) throws Exception {
        Rig rig = new Rig(GeoJson.bake(json("geo/" + model + ".geo.json")));
        Map<String, Integer> index = new LinkedHashMap<>();
        for (String name : rig.bones().keySet()) index.put(name, index.size());
        return new Model(rig, Clip.read(json("animations/" + model + ".animation.json")), index);
    }

    static java.util.List<String> geared() throws Exception {
        return ModelFiles.geared();
    }

    private static boolean fitted(GeoBone bone) {
        for (GeoBone b = bone; b != null; b = b.getParent()) if (b.getName().startsWith(Covers.HELMET_FIT)) return true;
        return false;
    }

    private static boolean hair(GeoBone bone) {
        for (GeoBone b = bone; b != null; b = b.getParent()) if (b.getName().equals("Hair")) return true;
        return false;
    }

    /** Each cube under {@code bone}, with the bone it hangs on. */
    private static void cubes(GeoBone bone, Map<GeoCube, GeoBone> out) {
        for (GeoCube c : bone.getCubes()) out.put(c, bone);
        for (GeoBone child : bone.getChildBones()) cubes(child, out);
    }

    /** Where a cube's corners are, in her model's units, as her renderer poses them now (her bones as they are set). */
    private static List<Vector3f> posed(GeoBone bone, GeoCube cube) {
        List<GeoBone> chain = new ArrayList<>();
        for (GeoBone b = bone; b != null; b = b.getParent()) chain.add(0, b);
        PoseStack pose = new PoseStack();
        for (GeoBone b : chain) RenderUtil.prepMatrixForBone(pose, b);
        RenderUtil.prepMatrixForCube(pose, cube);
        Matrix4f m = pose.last().pose();
        List<Vector3f> out = new ArrayList<>();
        for (GeoQuad q : cube.quads()) {
            if (q == null) continue;
            for (GeoVertex v : q.vertices()) out.add(m.transformPosition(new Vector3f(v.position())).mul(16));
        }
        return out;
    }

    private static float front(List<Vector3f> corners) {
        float z = Float.MAX_VALUE;
        for (Vector3f c : corners) z = Math.min(z, c.z);
        return z;
    }

    /** A vanilla helmet on her (its head cube grown by 1, as armour's outer layer is) and her rest matrices by bone index. */
    private static FittedMesh helmet(Model m) {
        ModelPart root = LayerDefinition.create(HumanoidModel.createMesh(new CubeDeformation(1.0F), 0), 64, 32).bakeRoot();
        Map<PlayerPart, List<ModelPart>> parts = new EnumMap<>(PlayerPart.class);
        parts.put(PlayerPart.HAT, List.of(new HumanoidModel<>(root).head));
        return FittedMesh.build(parts, BodyFit.of(m.rig()), m.index());
    }

    private static Matrix4f[] rest(Model m) {
        Map<String, Matrix4f> rest = Covers.restMatrices(m.rig());
        Matrix4f[] out = new Matrix4f[m.index().size()];
        for (Map.Entry<String, Integer> e : m.index().entrySet()) out[e.getValue()] = rest.getOrDefault(e.getKey(), new Matrix4f());
        return out;
    }

    /** The front of a helmet on her at rest: the z of its face that looks forward (her front is -z). */
    private static float helmetFront(Model m) {
        FittedMesh helmet = helmet(m);
        Matrix4f[] rest = rest(m);
        Vector3f n = new Vector3f(), c = new Vector3f();
        float z = Float.NaN;
        for (int q = 0; q < helmet.quads(); q++) {
            helmet.restNormal(q, rest, n);
            if (n.z > -0.9F) continue;
            helmet.restCorner(q, 0, rest, c);
            z = Float.isNaN(z) ? c.z : Math.min(z, c.z);
        }
        assertFalse(Float.isNaN(z), "the helmet has no face looking forward");
        return z;
    }

    /** The lowest and foremost of a bone's own cubes at rest. */
    private static float[] own(Model m, String bone) {
        m.rig().toRest();
        float y = Float.MAX_VALUE, z = Float.MAX_VALUE;
        for (GeoCube c : m.rig().bone(bone).getCubes()) {
            for (Vector3f p : posed(m.rig().bone(bone), c)) {
                y = Math.min(y, p.y);
                z = Math.min(z, p.z);
            }
        }
        return new float[] {y, z};
    }

    @ParameterizedTest
    @MethodSource("geared")
    void herHelmetGoesRoundHerSkullAndBaseHairOnly(String model) throws Exception {
        Model m = model(model);
        float skull = Math.min(own(m, "Head")[1], own(m, "BaseHair")[1]);
        // Armour keeps its thickness: the helmet's front is the outer layer's 1 before them, however much hair is in HelmetFit.
        assertEquals(skull - 1, helmetFront(m), 0.01F, "the helmet does not sit round her skull and BaseHair");
    }

    @ParameterizedTest
    @MethodSource("geared")
    void herClipTucksInOnlyHelmetFitAndLoops(String model) throws Exception {
        Model m = model(model);
        Clip tuck = m.clips().get(CompanionRenderer.GEAR_HELMET);
        assertNotNull(tuck, model + " has no " + CompanionRenderer.GEAR_HELMET);
        assertEquals(Clip.Loop.LOOP, tuck.loop(), CompanionRenderer.GEAR_HELMET + " does not loop");
        assertFalse(tuck.tracks().isEmpty(), CompanionRenderer.GEAR_HELMET + " moves nothing");
        for (String bone : tuck.tracks().keySet()) {
            assertNotNull(m.rig().bone(bone), CompanionRenderer.GEAR_HELMET + " keys " + bone + ", which she has not");
            assertTrue(bone.startsWith(Covers.HELMET_FIT), CompanionRenderer.GEAR_HELMET + " keys " + bone + ", not hair in HelmetFit");
        }
    }

    @ParameterizedTest
    @MethodSource("geared")
    void allTheHairThatStandsOutPastAHelmetIsInHelmetFit(String model) throws Exception {
        Model m = model(model);
        float front = helmetFront(m), chin = own(m, "Head")[0];
        m.rig().toRest();
        Map<GeoCube, GeoBone> all = new LinkedHashMap<>();
        cubes(m.rig().bone("Head"), all);
        int out = 0;
        for (Map.Entry<GeoCube, GeoBone> e : all.entrySet()) {
            if (!hair(e.getValue())) continue;
            List<Vector3f> c = posed(e.getValue(), e.getKey());
            float top = -Float.MAX_VALUE;
            for (Vector3f p : c) top = Math.max(top, p.y);
            boolean past = front(c) < front - SLACK && top > chin;
            if (past) out++;
            assertTrue(!past || fitted(e.getValue()), e.getValue().getName() + "'s hair stands out past a helmet and is not in HelmetFit");
        }
        assertTrue(out > 0, "none of her hair stands out past a helmet: this test tests nothing");
    }

    @ParameterizedTest
    @MethodSource("geared")
    void aHelmetHidesNothingOfHelmetFitItself(String model) throws Exception {
        Model m = model(model);
        Set<GeoCube> hidden = new Covers(m.rig(), m.index()).hidden(List.of(new Covers.Covering(helmet(m), List.of())), true);
        Map<GeoCube, GeoBone> all = new LinkedHashMap<>();
        cubes(m.rig().bone("Head"), all);
        all.forEach((cube, bone) -> assertFalse(fitted(bone) && hidden.contains(cube), "a helmet hid " + bone.getName() + " by itself"));
    }

    @ParameterizedTest
    @MethodSource("geared")
    void underAHelmetEveryCubeOfHelmetFitIsTuckedInBehindItsFront(String model) throws Exception {
        Model m = model(model);
        float front = helmetFront(m);
        Animator animator = new Animator(CompanionRenderer.GEAR);
        CompanionRenderer.helmet(animator, m.clips(), true, 0);
        animator.apply(m.rig(), 0.5F);
        Map<GeoCube, GeoBone> all = new LinkedHashMap<>();
        cubes(m.rig().bone("Head"), all);
        int tucked = 0;
        for (Map.Entry<GeoCube, GeoBone> e : all.entrySet()) {
            if (!fitted(e.getValue())) continue;
            tucked++;
            float z = front(posed(e.getValue(), e.getKey()));
            assertTrue(z >= front + SLACK, e.getValue().getName() + " is still " + (front - z) + " out in front of a helmet");
        }
        assertTrue(tucked > 0, "she has nothing in HelmetFit");
    }

    /** A lock buried inside the face passes the helmet clearance test but leaves a bare forehead. */
    @ParameterizedTest
    @ValueSource(strings = {"uzuki_akari_field", "uzuki_akari_beach", "uzuki_akari_swim", "makino_haru_field", "makino_haru_beach", "makino_haru_swim", "haibara_yui_field", "haibara_yui_beach", "haibara_yui_swim",
            "reserve_assault_field", "reserve_marksman_field", "reserve_support_field", "reserve_medic_field",
            "reserve_breacher_field", "reserve_scout_field", "reserve_reclaimer_field"})
    void newcomersStillHaveBangsBelowTheRim(String model) throws Exception {
        Model m = model(model);
        float forehead = own(m, "Head")[1];
        Animator animator = new Animator(CompanionRenderer.GEAR);
        CompanionRenderer.helmet(animator, m.clips(), true, 0);
        animator.apply(m.rig(), 0.5F);
        for (int i = 0; i < 7; i++) {
            GeoBone lock = m.rig().bone("HelmetFitFringe" + i);
            boolean visible = lock.getCubes().stream().flatMap(c -> posed(lock, c).stream())
                    .anyMatch(v -> v.y < 40 && v.z < forehead - 0.15F);
            assertTrue(visible, model + ": " + lock.getName() + " is buried in her head");
        }
    }

    @ParameterizedTest
    @MethodSource("geared")
    void herHairIsTuckedInOnlyWhileSomethingIsOnHerHead(String model) throws Exception {
        Model m = model(model);
        Animator animator = new Animator(CompanionRenderer.GEAR);
        CompanionRenderer.helmet(animator, m.clips(), true, 0);
        assertSame(m.clips().get(CompanionRenderer.GEAR_HELMET), animator.playing(CompanionRenderer.GEAR), "a helmet on did not tuck her hair in");
        CompanionRenderer.helmet(animator, m.clips(), false, 1);
        assertNull(animator.playing(CompanionRenderer.GEAR), "her hair stayed tucked in with nothing on her head");
        animator.apply(m.rig(), 1);
        for (GeoBone bone : m.rig().bones().values()) {
            if (bone.getName().startsWith(Covers.HELMET_FIT)) assertEquals(1, bone.getScaleZ(), 1e-6, bone.getName() + " stayed squeezed");
        }
    }
}
