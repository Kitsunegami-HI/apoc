package dev.apoc.companion.ragdoll;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

/**
 * Where a model's ragdoll lies on its bones, at rest, in model units in the frame Blockbench and the tuning pages use (y
 * up, front −z; the geometry file's x the other way, as GeckoLib bakes it): each body's joint (its anchor, the pivot of the
 * bone it turns at), its capsule's middle {@code c} and half axis {@code h}; and her tail's bones ({@link TailBone}).
 * Read from the lead's skeleton files ({@code ragdoll/skeleton/<model>.json}, as her pages write them), or worked out from
 * the model's bones.
 *
 * @param segments parents before children; the first is the pelvis
 * @param chain    her tail's bones, root to tip; empty for none
 */
public record Skeleton(List<Segment> segments, List<TailBone> chain) {
    /**
     * A body of the ragdoll. {@code pos} and {@code rot} are where the tuning pages start it (her idle pose): the tests
     * start there, the game from the pose she is drawn in.
     */
    public record Segment(String name, @Nullable String parent, double[] anchor, double[] c, double[] h,
                          @Nullable double[] pos, @Nullable double[][] rot) {}

    /** A tail bone: its pivot {@code c}, the way to the next one's {@code axis}, and its cubes' corners (eight each) from its pivot. */
    public record TailBone(String name, double[] c, double[] axis, double[][] verts) {}

    public @Nullable Segment segment(String name) {
        for (Segment s : segments) if (s.name.equals(name)) return s;
        return null;
    }

    /** A skeleton file: the V10 form ({@code {"rig": [...], "chain": [...]}}) or V9's bare list of bodies. */
    public static Skeleton read(JsonElement json) {
        JsonArray rig = json.isJsonArray() ? json.getAsJsonArray() : json.getAsJsonObject().getAsJsonArray("rig");
        List<Segment> segments = new ArrayList<>();
        for (JsonElement e : rig) {
            JsonObject o = e.getAsJsonObject();
            String parent = o.has("parent") && !o.get("parent").isJsonNull() ? o.get("parent").getAsString() : null;
            double[][] rot = null;
            if (o.has("rot")) {
                JsonArray m = o.getAsJsonArray("rot");
                rot = new double[][] {vector(m.get(0)), vector(m.get(1)), vector(m.get(2))};
            }
            segments.add(new Segment(o.get("name").getAsString(), parent, vector(o.get("anchor")), vector(o.get("c")), vector(o.get("h")),
                    o.has("pos") ? vector(o.get("pos")) : null, rot));
        }
        List<TailBone> chain = new ArrayList<>();
        if (json.isJsonObject() && json.getAsJsonObject().has("chain")) {
            for (JsonElement e : json.getAsJsonObject().getAsJsonArray("chain")) {
                JsonObject o = e.getAsJsonObject();
                JsonArray v = o.getAsJsonArray("verts");
                double[][] verts = new double[v.size()][];
                for (int i = 0; i < verts.length; i++) verts[i] = vector(v.get(i));
                chain.add(new TailBone(o.get("name").getAsString(), vector(o.get("c")), vector(o.get("axis")), verts));
            }
        }
        return new Skeleton(List.copyOf(segments), List.copyOf(chain));
    }

    private static double[] vector(JsonElement json) {
        JsonArray a = json.getAsJsonArray();
        return new double[] {a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
    }
}
