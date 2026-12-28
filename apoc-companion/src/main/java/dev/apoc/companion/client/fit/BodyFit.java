package dev.apoc.companion.client.fit;

import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.cache.object.GeoBone;
import dev.apoc.companion.geo.cache.object.GeoCube;
import dev.apoc.companion.geo.cache.object.GeoQuad;
import dev.apoc.companion.geo.cache.object.GeoVertex;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * How a player's body maps onto a companion's: for each part of vanilla's humanoid model, the companion's bones it runs
 * down, joint to joint, and how thick she is there. Worked out from her model when it loads, from the bones the skeleton
 * spec names (TLM's: Head, UpperBody, DownBody, LeftArm, LeftForeArm, LeftHand, LeftLeg, LeftLowerLeg, LeftFoot and the
 * right ones) and their own cubes, not their children's (clothes hang on child bones), so any companion built to the spec
 * takes the player's armour without anything written for her.
 *
 * <p>Everything here is in the companion model's units and axes as GeckoLib bakes them: a sixteenth of a block before
 * she is scaled down, y up with her feet at 0, x the Bedrock file's turned round (so her left is -x, as a player's is once
 * vanilla's renderer has turned its model round), z forward negative.
 */
public final class BodyFit {
    /** A stretch of a player part that one of her bones carries. */
    public record Segment(String bone, float tTop, float tBottom, float yTop, float yBottom, float cx, float cz, float hx, float hz) {}

    /** Where along a player part (0 at its top, 1 at its foot) a joint falls, so her joints meet the player's. */
    private static final float ELBOW = 0.5F, WRIST = 10 / 12F, KNEE = 0.5F, ANKLE = 11 / 12F;
    /** How far either side of a joint (along the part) its two bones share the vertices, so a bend has no crack. */
    public static final float BLEND = 0.04F;

    private final Map<PlayerPart, List<Segment>> parts = new EnumMap<>(PlayerPart.class);
    /** The height of her eyes (the middle of the cubes under her bone {@code Eyes}), or NaN if she has none. */
    private float eyes = Float.NaN;

    private BodyFit() {}

    /** Her fit, or null if her model lacks a bone the spec needs. */
    public static @Nullable BodyFit of(Rig rig) {
        BodyFit fit = new BodyFit();
        try {
            Box head = own(rig, "Head");
            fit.parts.put(PlayerPart.HEAD, List.of(seg("Head", 0, 1, head.maxY, head.minY, head)));
            // What goes on her head goes over her hair: round her skull and the bone BaseHair (the bulk of the hair, as
            // TLM's models name it), if she has it. Hair that stands out past that is hers to tuck in ({@link Covers#HELMET_FIT}).
            Box hat = head;
            if (rig.bone("BaseHair") != null && !rig.bone("BaseHair").getCubes().isEmpty()) hat = head.union(own(rig, "BaseHair"));
            fit.parts.put(PlayerPart.HAT, List.of(seg("Head", 0, 1, hat.maxY, head.minY, hat)));
            GeoBone eyes = rig.bone("Eyes");
            if (eyes != null) {
                float[] y = {Float.MAX_VALUE, -Float.MAX_VALUE};
                heights(eyes, y);
                if (y[0] <= y[1]) fit.eyes = (y[0] + y[1]) / 2;
            }
            Box upper = own(rig, "UpperBody"), lower = own(rig, "DownBody");
            float waist = (upper.minY + lower.maxY) / 2, top = upper.maxY, bottom = lower.minY;
            float split = (top - waist) / (top - bottom);
            fit.parts.put(PlayerPart.BODY, List.of(seg("UpperBody", 0, split, top, waist, upper), seg("DownBody", split, 1, waist, bottom, lower)));
            for (String side : new String[] {"Left", "Right"}) {
                Box arm = own(rig, side + "Arm"), fore = own(rig, side + "ForeArm"), hand = own(rig, side + "Hand");
                float elbow = pivotY(rig, side + "ForeArm"), wrist = pivotY(rig, side + "Hand");
                fit.parts.put(side.equals("Left") ? PlayerPart.LEFT_ARM : PlayerPart.RIGHT_ARM, List.of(
                        seg(side + "Arm", 0, ELBOW, arm.maxY, elbow, arm),
                        seg(side + "ForeArm", ELBOW, WRIST, elbow, wrist, fore),
                        seg(side + "Hand", WRIST, 1, wrist, hand.minY, hand)));
                Box thigh = own(rig, side + "Leg"), shin = own(rig, side + "LowerLeg"), foot = own(rig, side + "Foot");
                float hip = pivotY(rig, side + "Leg"), knee = pivotY(rig, side + "LowerLeg"), ankle = pivotY(rig, side + "Foot");
                fit.parts.put(side.equals("Left") ? PlayerPart.LEFT_LEG : PlayerPart.RIGHT_LEG, List.of(
                        fuller(seg(side + "Leg", 0, KNEE, hip, knee, thigh)),
                        fuller(seg(side + "LowerLeg", KNEE, ANKLE, knee, ankle, shin)),
                        fuller(seg(side + "Foot", ANKLE, 1, ankle, foot.minY, foot))));
            }
        } catch (IllegalStateException missing) {
            return null;
        }
        return fit;
    }

    /** Optional lower edge for a worn pack. Shorten its fit at the waist, leaving the tail rig intact. */
    public BodyFit forBackpack(Rig rig) {
        GeoBone floor = rig.bone("BackpackFloor");
        if (floor == null) return this;
        Segment upper = parts.get(PlayerPart.BODY).getFirst();
        float y = floor.getPivotY();
        if (!(y > parts.get(PlayerPart.BODY).getLast().yBottom() && y < upper.yTop() - 1)) return this;
        BodyFit pack = new BodyFit();
        pack.parts.putAll(parts);
        pack.eyes = eyes;
        pack.parts.put(PlayerPart.BODY, List.of(new Segment(upper.bone(), 0, 1, upper.yTop(), y,
                upper.cx(), upper.cz(), upper.hx(), upper.hz())));
        return pack;
    }

    public List<Segment> segments(PlayerPart part) {
        return parts.get(part);
    }

    /** The height of her eyes, in her model's units; NaN if her model has no bone {@code Eyes} with cubes under it. */
    public float eyes() {
        return eyes;
    }

    /** The lowest and highest of the cubes of {@code bone} and those under it, into {@code y}. */
    private static void heights(GeoBone bone, float[] y) {
        for (GeoCube cube : bone.getCubes()) {
            Matrix4f m = Covers.cubeMatrix(cube);
            for (GeoQuad quad : cube.quads()) {
                if (quad == null) continue;
                for (GeoVertex v : quad.vertices()) {
                    float h = m.transformPosition(new Vector3f(v.position()).mul(16)).y;
                    y[0] = Math.min(y[0], h);
                    y[1] = Math.max(y[1], h);
                }
            }
        }
        for (GeoBone child : bone.getChildBones()) heights(child, y);
    }

    /**
     * Where a point of a player part goes on her: {@code t} along the part (0 top, 1 foot; past either end goes on at the
     * player's own scale), {@code u}, {@code w} across it (the part's half widths are 1; past them, the player's own scale,
     * so armour keeps its thickness), {@code over} how far past the ends in the player's units. Writes her position and the
     * two bones (and the second's weight) that carry it.
     */
    public void place(PlayerPart part, float t, float overTop, float overBottom, float u, float w, float overX, float overZ, Placed out) {
        List<Segment> segs = parts.get(part);
        float tc = Mth.clamp(t, 0, 1);
        int i = 0;
        while (i < segs.size() - 1 && tc > segs.get(i).tBottom()) i++;
        Segment s = segs.get(i);
        float f = s.tBottom() == s.tTop() ? 0 : (tc - s.tTop()) / (s.tBottom() - s.tTop());
        float y = Mth.lerp(f, s.yTop(), s.yBottom()) + overTop - overBottom;
        // Across a joint the shape moves from one bone's to the next's, and so does the weight.
        Segment a = s, b = s;
        float blend = 0;
        if (i > 0 && tc < s.tTop() + BLEND) {
            a = segs.get(i - 1);
            blend = 0.5F + (tc - s.tTop()) / (2 * BLEND);
        } else if (i < segs.size() - 1 && tc > s.tBottom() - BLEND) {
            b = segs.get(i + 1);
            blend = (tc - (s.tBottom() - BLEND)) / (2 * BLEND);
        }
        blend = Mth.clamp(blend, 0, 1);
        float cx = Mth.lerp(blend, a.cx(), b.cx()), cz = Mth.lerp(blend, a.cz(), b.cz());
        float hx = Mth.lerp(blend, a.hx(), b.hx()), hz = Mth.lerp(blend, a.hz(), b.hz());
        out.x = cx + u * hx + overX;
        out.y = y;
        out.z = cz + w * hz + overZ;
        out.boneA = a.bone();
        out.boneB = b.bone();
        out.weightB = a == b ? 0 : blend;
    }

    /** Where {@link #place} put a point. */
    public static final class Placed {
        public float x, y, z, weightB;
        public String boneA, boneB;
    }

    /**
     * A leg made fuller for trousers and boots: from its outer side in to the middle between her legs, so the two legs of a
     * pair of trousers meet, and as much deeper. Her legs are slimmer than a player's; what she wears over them need not
     * follow them closely, only look right (the lead, 2026-12-17).
     */
    private static Segment fuller(Segment s) {
        float outer = s.cx() < 0 ? s.cx() - s.hx() : s.cx() + s.hx();
        float hx = Math.abs(outer) / 2;
        if (hx <= s.hx()) return s;
        return new Segment(s.bone(), s.tTop(), s.tBottom(), s.yTop(), s.yBottom(), outer / 2, s.cz(), hx, s.hz() * hx / s.hx());
    }

    private static Segment seg(String bone, float tTop, float tBottom, float yTop, float yBottom, Box box) {
        return new Segment(bone, tTop, tBottom, yTop, yBottom, (box.minX + box.maxX) / 2, (box.minZ + box.maxZ) / 2,
                (box.maxX - box.minX) / 2, (box.maxZ - box.minZ) / 2);
    }

    private static float pivotY(Rig rig, String name) {
        GeoBone bone = rig.bone(name);
        if (bone == null) throw new IllegalStateException(name);
        return bone.getPivotY();
    }

    private record Box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        Box union(Box o) {
            return new Box(Math.min(minX, o.minX), Math.min(minY, o.minY), Math.min(minZ, o.minZ), Math.max(maxX, o.maxX), Math.max(maxY, o.maxY),
                    Math.max(maxZ, o.maxZ));
        }
    }

    /** The box round a bone's own cubes (each turned by its own rotation), in model units. */
    private static Box own(Rig rig, String name) {
        GeoBone bone = rig.bone(name);
        if (bone == null || bone.getCubes().isEmpty()) throw new IllegalStateException(name);
        float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE}, max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (GeoCube cube : bone.getCubes()) {
            Matrix4f m = Covers.cubeMatrix(cube);
            for (GeoQuad quad : cube.quads()) {
                if (quad == null) continue;
                for (GeoVertex v : quad.vertices()) {
                    Vector3f p = m.transformPosition(new Vector3f(v.position()).mul(16));
                    min[0] = Math.min(min[0], p.x); min[1] = Math.min(min[1], p.y); min[2] = Math.min(min[2], p.z);
                    max[0] = Math.max(max[0], p.x); max[1] = Math.max(max[1], p.y); max[2] = Math.max(max[2], p.z);
                }
            }
        }
        return new Box(min[0], min[1], min[2], max[0], max[1], max[2]);
    }
}
