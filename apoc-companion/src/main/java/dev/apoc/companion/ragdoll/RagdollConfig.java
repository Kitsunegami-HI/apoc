package dev.apoc.companion.ragdoll;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * A model's ragdoll settings, as the lead's tuning pages write them ({@code assets/apoc_companion/ragdoll/<model>.json};
 * the companion spec, section 12): the world's pull and damping, each body's capsule radius and mass, each joint's limits,
 * and, optionally, how her tail moves on its own ({@link Tail}, V10).
 *
 * @param gravity     times vanilla's pull (0.08 blocks a tick, each tick)
 * @param damping     the share of speed lost each tick
 * @param friction    how much what touches the ground drags along it
 * @param iterations  rounds of constraints a tick
 * @param sleepSpeed  below this (blocks a tick, the fastest part)...
 * @param sleepTicks  ...for this many ticks running, it stops: frozen until hit again or the ground changes
 * @param impulse     a hit's push: its strength times {@code scale}, at most {@code max} blocks a tick
 * @param maxRagdolls how many one client works out at once (the rest lie as their {@code downed} clip has them)
 * @param range       no farther than this from the camera (blocks)
 */
public record RagdollConfig(double gravity, double damping, double friction, int iterations, double sleepSpeed, int sleepTicks,
                            Impulse impulse, int maxRagdolls, double range, Map<String, Body> bodies, Map<String, Joint> joints,
                            @Nullable Tail tail) {
    public record Impulse(double scale, double max) {}

    /** A body's capsule radius (model units) and mass. */
    public record Body(String bone, double radius, double mass) {}

    /**
     * A joint, in the parent's frame. {@code ball}: {@code swing} is the front–back range about x (degrees), {@code twist}
     * the turn about the bone's own y, {@code lateral} the sideways range about z (on the right side; mirrored on the left;
     * the draft had no field for it, so the reference solver's values stand when it is left out). {@code hinge}: only about
     * {@code axis}, within {@code range} (a knee's positive bend is about negative x, opposite an elbow's).
     */
    public record Joint(String bone, String parent, boolean hinge, double[] swing, double[] twist, double[] lateral, int axis, double[] range) {}

    /**
     * Her tail on its own (V10): five guides each leading two tail bones, a chain that follows her body one way only.
     *
     * @param anchor     the bone it hangs from ({@code UpBody})
     * @param gravity    times the body's pull
     * @param curl       how hard it springs back to its own curve
     * @param bend       the most two guide segments bend to each other (degrees)
     * @param radii      the guides' radii, root to tip (six)
     * @param bones      the tail's bones, root to tip (ten)
     */
    public record Tail(boolean enabled, String anchor, double gravity, double damping, double friction, double curl, double bend,
                       int iterations, double[] radii, List<String> bones) {}

    /** The settings in {@code json}; throws {@link IllegalArgumentException} on what it cannot use. */
    public static RagdollConfig read(JsonObject json) {
        JsonObject impulse = json.getAsJsonObject("impulse");
        Map<String, Body> bodies = new LinkedHashMap<>();
        for (JsonElement e : json.getAsJsonArray("bodies")) {
            JsonObject o = e.getAsJsonObject();
            String bone = o.get("bone").getAsString();
            bodies.put(bone, new Body(bone, o.get("radius").getAsDouble(), o.get("mass").getAsDouble()));
        }
        Map<String, Joint> joints = new LinkedHashMap<>();
        for (JsonElement e : json.getAsJsonArray("joints")) {
            JsonObject o = e.getAsJsonObject();
            String bone = o.get("bone").getAsString();
            boolean hinge = "hinge".equals(o.get("type").getAsString());
            String axis = o.has("axis") ? o.get("axis").getAsString() : "x";
            int index = switch (axis) {
                case "x" -> 0;
                case "y" -> 1;
                case "z" -> 2;
                default -> throw new IllegalArgumentException(bone + ": no axis " + axis);
            };
            joints.put(bone, new Joint(bone, o.get("parent").getAsString(), hinge,
                    hinge ? null : pair(o, "swing"), hinge ? null : pair(o, "twist"),
                    hinge ? null : o.has("lateral") ? pair(o, "lateral") : lateral(bone), index, hinge ? pair(o, "range") : null));
        }
        Tail tail = null;
        if (json.has("tail")) {
            JsonObject t = json.getAsJsonObject("tail");
            JsonArray r = t.getAsJsonArray("radii");
            double[] radii = new double[r.size()];
            for (int i = 0; i < radii.length; i++) radii[i] = r.get(i).getAsDouble();
            List<String> bones = new ArrayList<>();
            for (JsonElement b : t.getAsJsonArray("bones")) bones.add(b.getAsString());
            if (radii.length != 6 || bones.size() != 10) throw new IllegalArgumentException("a tail is ten bones on six radii, not " + bones.size() + " on " + radii.length);
            tail = new Tail(!t.has("enabled") || t.get("enabled").getAsBoolean(), t.get("anchor").getAsString(), t.get("gravity").getAsDouble(),
                    t.get("damping").getAsDouble(), t.get("friction").getAsDouble(), t.get("curl").getAsDouble(), t.get("bend").getAsDouble(),
                    t.get("iterations").getAsInt(), radii, List.copyOf(bones));
        }
        return new RagdollConfig(json.get("gravity").getAsDouble(), json.get("damping").getAsDouble(), json.get("friction").getAsDouble(),
                json.get("iterations").getAsInt(), json.get("sleep_speed").getAsDouble(), json.get("sleep_ticks").getAsInt(),
                new Impulse(impulse.get("scale").getAsDouble(), impulse.get("max").getAsDouble()),
                json.has("max_ragdolls") ? json.get("max_ragdolls").getAsInt() : 8, json.has("range") ? json.get("range").getAsDouble() : 48,
                Map.copyOf(bodies), Map.copyOf(joints), tail);
    }

    private static double[] pair(JsonObject o, String key) {
        JsonArray a = o.getAsJsonArray(key);
        return new double[] {a.get(0).getAsDouble(), a.get(1).getAsDouble()};
    }

    /**
     * The sideways range the reference solver gives a ball joint by its bone's name (V9, 调校说明: chest ±21°, neck ±30°,
     * shoulder −13° to 114°, wrist ±26°, hip −7° to 43°), for a joint whose data has none.
     */
    static double[] lateral(String bone) {
        if (bone.equals("Head")) return new double[] {-30, 30};
        if (bone.equals("UpperBody")) return new double[] {-21, 21};
        if (bone.endsWith("Leg")) return new double[] {-7, 43};
        if (bone.endsWith("Arm")) return new double[] {-13, 114};
        return new double[] {-26, 26};
    }
}
