package dev.apoc.companion.client.motion;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.apoc.companion.client.render.Rig;
import dev.apoc.companion.geo.cache.object.GeoBone;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.util.GsonHelper;

/** Resource-pack data bound to a baked rig. The tips are virtual levers, not extra rendered bones. */
public final class MotionProfile {
    public static final MotionProfile OFF = new MotionProfile(List.of());
    private static final int MAX_NODES = 64;
    private static final Set<String> FIXED = Set.of("Root", "AllBody", "UpBody", "UpperBody", "DownBody", "Arm",
            "AllHead", "Head", "BaseHair", "Hair", "Eyes", "Eyelid", "Brows", "Marks", "Mouth", "Blush", "cast_point",
            "LeftArm", "RightArm", "LeftForeArm", "RightForeArm", "LeftHand", "RightHand",
            "LeftLeg", "RightLeg", "LeftLowerLeg", "RightLowerLeg", "LeftFoot", "RightFoot");

    private static final Set<String> FACE = Set.of("Eyes", "Eyelid", "Mouth", "Brows", "Blush", "Marks");

    enum Kind { HAIR, EAR, CLOTH, CHARM, TAIL, CHEST }

    record Joint(GeoBone bone, Kind kind, double x, double y, double z, double hz, double damping,
                 double inertia, double limit, double sag) {}

    final List<Joint> joints;

    private MotionProfile(List<Joint> joints) {
        this.joints = List.copyOf(joints);
    }

    /** Never move a load-bearing bone, face control or weapon socket, including through a parent. */
    private static void checkBranch(GeoBone bone) {
        String name = bone.getName();
        if (FIXED.contains(name) || name.endsWith("Locator")) throw new IllegalArgumentException("protected bone " + name);
        for (GeoBone child : bone.getChildBones()) checkBranch(child);
    }

    private static double number(JsonElement value, String key, double min, double max) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("number required for " + key);
        double n = value.getAsDouble();
        if (!Double.isFinite(n) || n < min || n > max) throw new IllegalArgumentException("out of range: " + key);
        return n;
    }

    public static MotionProfile read(Rig rig, JsonObject file) {
        number(file.get("version"), "version", 1, 1);
        var entries = GsonHelper.getAsJsonArray(file, "bones");
        if (entries.size() > MAX_NODES) throw new IllegalArgumentException("too many secondary bones");
        List<Joint> joints = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (JsonElement entry : entries) {
            JsonObject o = entry.getAsJsonObject();
            String name = GsonHelper.getAsString(o, "bone");
            GeoBone bone = rig.bone(name);
            if (bone == null || !names.add(name)) throw new IllegalArgumentException("unknown or repeated bone " + name);
            for (GeoBone p = bone; p != null; p = p.getParent()) {
                if (FACE.contains(p.getName()) || p.getName().startsWith("HelmetFit"))
                    throw new IllegalArgumentException("face or helmet control " + name);
            }
            checkBranch(bone);
            Kind kind = Kind.valueOf(GsonHelper.getAsString(o, "kind").toUpperCase(Locale.ROOT));
            var tip = GsonHelper.getAsJsonArray(o, "tip");
            if (tip.size() != 3) throw new IllegalArgumentException("expected a 3D tip for " + name);
            double x = number(tip.get(0), "tip.x", -48, 48);
            double y = number(tip.get(1), "tip.y", -48, 48);
            double z = number(tip.get(2), "tip.z", -48, 48);
            if (x * x + y * y + z * z < 0.25) throw new IllegalArgumentException("short lever for " + name);
            joints.add(new Joint(bone, kind, x, y, z, number(o.get("hz"), "hz", 0.5, 8),
                    number(o.get("damping"), "damping", 0.2, 2), number(o.get("inertia"), "inertia", 0, 1),
                    Math.toRadians(number(o.get("limit"), "limit", 0, kind == Kind.CHEST ? 3 : 35)),
                    o.has("sag") ? number(o.get("sag"), "sag", 0, 8) : 0));
        }
        return joints.isEmpty() ? OFF : new MotionProfile(joints);
    }
}
