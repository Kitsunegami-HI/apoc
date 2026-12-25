package dev.apoc.trade.commission;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.MapLike;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;

/**
 * Reads JSON as {@link JsonOps} does, and remembers which fields of each object the codecs asked for. A codec says nothing
 * of a field it does not know, so a misspelt one is left out without a word, and with it what it was to say: those nobody
 * asked for are what {@link #unheeded} tells. One for each file.
 */
final class HeededOps extends JsonOps {
    /** The objects read as such, each by itself: two may be alike. */
    private final Map<JsonObject, Set<String>> asked = new IdentityHashMap<>();

    HeededOps() {
        super(false);
    }

    @Override
    public DataResult<MapLike<JsonElement>> getMap(JsonElement input) {
        DataResult<MapLike<JsonElement>> its = super.getMap(input);
        if (!(input instanceof JsonObject object)) return its;
        Set<String> heeded = asked.computeIfAbsent(object, o -> new HashSet<>());
        return its.map(map -> new MapLike<>() {
            @Override
            public @Nullable JsonElement get(JsonElement key) {
                heeded.add(key.getAsString());
                return map.get(key);
            }

            @Override
            public @Nullable JsonElement get(String key) {
                heeded.add(key);
                return map.get(key);
            }

            @Override
            public Stream<Pair<JsonElement, JsonElement>> entries() {
                heeded.addAll(object.keySet());
                return map.entries();
            }

            /** As it stands in the messages about it. */
            @Override
            public String toString() {
                return map.toString();
            }
        });
    }

    /** The fields nobody asked for, by name. */
    List<String> unheeded() {
        return asked.entrySet().stream().flatMap(e -> e.getKey().keySet().stream().filter(key -> !e.getValue().contains(key))).distinct().sorted().toList();
    }
}
