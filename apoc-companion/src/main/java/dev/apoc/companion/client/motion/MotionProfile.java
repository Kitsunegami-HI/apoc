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
import org.joml.Vector3d;
import org.joml.Vector3dc;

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

    record Contact(GeoBone body, Vector3dc from, Vector3dc to, double radius, Vector3dc probe) {}

    record Joint(GeoBone bone, Kind kind, double x, double y, double z, double hz, double damping,
                 double inertia, double limit, double sag, double trail, double halfSpan, List<Contact> contacts) {}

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

    private static Vector3dc vector(JsonObject o, String key) {
        var v = GsonHelper.getAsJsonArray(o, key);
        if (v.size() != 3) throw new IllegalArgumentException("expected a 3D " + key);
        return new Vector3d(number(v.get(0), key, -48, 48), number(v.get(1), key, -48, 48), number(v.get(2), key, -48, 48));
    }

    private static List<Contact> contacts(Rig rig, JsonObject o, Kind kind, Vector3dc tip) {
        if (!o.has("contacts")) return List.of();
        var entries = GsonHelper.getAsJsonArray(o, "contacts");
        if (kind != Kind.CLOTH || entries.size() > 6) throw new IllegalArgumentException("expected up to six cloth contacts");
        List<Contact> result = new ArrayList<>();
        for (JsonElement entry : entries) {
            var c = entry.getAsJsonObject();
            String name = GsonHelper.getAsString(c, "body");
            GeoBone body = rig.bone(name);
            if (body == null || !FIXED.contains(name) || FACE.contains(name))
                throw new IllegalArgumentException("unknown body collider " + name);
            Vector3dc probe = c.has("probe") ? vector(c, "probe") : tip;
            if (probe.lengthSquared() < .25) throw new IllegalArgumentException("short contact probe");
            result.add(new Contact(body, vector(c, "from"), vector(c, "to"), number(c.get("radius"), "radius", .05, 12), probe));
        }
        return List.copyOf(result);
    }

    public static MotionProfile read(Rig rig, JsonObject file) {
        double version = number(file.get("version"), "version", 1, 2);
        if (version != 1 && version != 2) throw new IllegalArgumentException("expected version 1 or 2");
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
            Vector3dc tip = vector(o, "tip");
            if (tip.lengthSquared() < .25) throw new IllegalArgumentException("short lever for " + name);
            if (version == 1 && (o.has("contacts") || o.has("halfSpan") || o.has("trail")))
                throw new IllegalArgumentException("contacts, halfSpan and trail require version 2");
            if (o.has("halfSpan") && kind != Kind.CHEST) throw new IllegalArgumentException("halfSpan requires chest");
            double halfSpan = o.has("halfSpan") ? number(o.get("halfSpan"), "halfSpan", .5, 6) : 0;
            joints.add(new Joint(bone, kind, tip.x(), tip.y(), tip.z(), number(o.get("hz"), "hz", 0.5, 8),
                    number(o.get("damping"), "damping", 0.2, 2), number(o.get("inertia"), "inertia", 0, 1),
                    Math.toRadians(number(o.get("limit"), "limit", 0, kind == Kind.CHEST ? (halfSpan > 0 ? 10 : 3) : 35)),
                    o.has("sag") ? number(o.get("sag"), "sag", 0, 8) : 0,
                    o.has("trail") ? Math.toRadians(number(o.get("trail"), "trail", 0, 30)) : 0,
                    halfSpan, contacts(rig, o, kind, tip)));
        }
        return joints.isEmpty() ? OFF : new MotionProfile(joints);
    }
}
