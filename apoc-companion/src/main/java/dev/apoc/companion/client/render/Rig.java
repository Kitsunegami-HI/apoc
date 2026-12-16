package dev.apoc.companion.client.render;

import dev.apoc.companion.geo.cache.object.BakedGeoModel;
import dev.apoc.companion.geo.cache.object.GeoBone;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.annotation.Nullable;

/** A baked companion model with its bones by name and each bone's rest rotation, as baked. */
public final class Rig {
    private final BakedGeoModel model;
    private final Map<String, GeoBone> bones;
    private final Map<String, float[]> rest;

    public Rig(BakedGeoModel model) {
        this.model = model;
        Map<String, GeoBone> bones = new LinkedHashMap<>();
        Map<String, float[]> rest = new LinkedHashMap<>();
        for (GeoBone b : model.topLevelBones()) collect(b, bones, rest);
        this.bones = Collections.unmodifiableMap(bones);
        this.rest = rest;
    }

    private static void collect(GeoBone bone, Map<String, GeoBone> bones, Map<String, float[]> rest) {
        bones.put(bone.getName(), bone);
        rest.put(bone.getName(), new float[] {bone.getRotX(), bone.getRotY(), bone.getRotZ()});
        for (GeoBone child : bone.getChildBones()) collect(child, bones, rest);
    }

    public BakedGeoModel model() {
        return model;
    }

    public Map<String, GeoBone> bones() {
        return bones;
    }

    public @Nullable GeoBone bone(String name) {
        return bones.get(name);
    }

    /** A bone's rest rotation (radians, GeckoLib's axes). */
    public float[] rest(String name) {
        return rest.get(name);
    }

    /** Every bone back at rest: its own rotation, no offset, unscaled, shown. */
    public void toRest() {
        for (Map.Entry<String, GeoBone> e : bones.entrySet()) {
            GeoBone b = e.getValue();
            float[] r = rest.get(e.getKey());
            b.updateRotation(r[0], r[1], r[2]);
            b.updatePosition(0, 0, 0);
            b.updateScale(1, 1, 1);
            b.setHidden(false);
            b.setChildrenHidden(false);
        }
    }
}
