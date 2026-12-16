// Adapted from GeckoLib 4.9.6 (https://github.com/bernie-g/geckolib, branch 1.21.1), under the MIT License,
// Copyright (c) 2026 GeckoLib; the licence is in GECKOLIB_LICENSE in this mod's resources. Changed: only the geometry
// adapters of KeyFramesAdapter.GEO_GSON; animations are read by the companion's own loader.
package dev.apoc.companion.geo;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import dev.apoc.companion.geo.cache.object.BakedGeoModel;
import dev.apoc.companion.geo.loading.json.raw.Bone;
import dev.apoc.companion.geo.loading.json.raw.Cube;
import dev.apoc.companion.geo.loading.json.raw.FaceUV;
import dev.apoc.companion.geo.loading.json.raw.LocatorClass;
import dev.apoc.companion.geo.loading.json.raw.LocatorValue;
import dev.apoc.companion.geo.loading.json.raw.MinecraftGeometry;
import dev.apoc.companion.geo.loading.json.raw.Model;
import dev.apoc.companion.geo.loading.json.raw.ModelProperties;
import dev.apoc.companion.geo.loading.json.raw.PolyMesh;
import dev.apoc.companion.geo.loading.json.raw.PolysUnion;
import dev.apoc.companion.geo.loading.json.raw.TextureMesh;
import dev.apoc.companion.geo.loading.json.raw.UVFaces;
import dev.apoc.companion.geo.loading.json.raw.UVUnion;
import dev.apoc.companion.geo.loading.object.BakedModelFactory;
import dev.apoc.companion.geo.loading.object.GeometryTree;

/** Reads a Bedrock geometry file (as Blockbench exports it for GeckoLib) and bakes it. */
public final class GeoJson {
    public static final Gson GSON = new GsonBuilder().setLenient()
            .registerTypeAdapter(Bone.class, Bone.deserializer())
            .registerTypeAdapter(Cube.class, Cube.deserializer())
            .registerTypeAdapter(FaceUV.class, FaceUV.deserializer())
            .registerTypeAdapter(LocatorClass.class, LocatorClass.deserializer())
            .registerTypeAdapter(LocatorValue.class, LocatorValue.deserializer())
            .registerTypeAdapter(MinecraftGeometry.class, MinecraftGeometry.deserializer())
            .registerTypeAdapter(Model.class, Model.deserializer())
            .registerTypeAdapter(ModelProperties.class, ModelProperties.deserializer())
            .registerTypeAdapter(PolyMesh.class, PolyMesh.deserializer())
            .registerTypeAdapter(PolysUnion.class, PolysUnion.deserializer())
            .registerTypeAdapter(TextureMesh.class, TextureMesh.deserializer())
            .registerTypeAdapter(UVFaces.class, UVFaces.deserializer())
            .registerTypeAdapter(UVUnion.class, UVUnion.deserializer())
            .create();

    private GeoJson() {}

    /** The baked model of a geometry file's first geometry. */
    public static BakedGeoModel bake(JsonObject json) {
        Model model = GSON.fromJson(json, Model.class);
        return BakedModelFactory.DEFAULT_FACTORY.constructGeoModel(GeometryTree.fromModel(model));
    }
}
