package dev.apoc.raid.gate;

import dev.apoc.lib.attach.SpawnOrigin.Kind;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * How many mobs came in, by origin and by mod (the namespace of their entity type). Safe from any thread: mobs placed
 * while the world generates are finalized off the server thread.
 */
public final class GateCounts {
    private record Key(Kind kind, String mod) {}

    private final Map<Key, LongAdder> counts = new ConcurrentHashMap<>();

    public void add(Kind kind, String mod) {
        counts.computeIfAbsent(new Key(kind, mod), k -> new LongAdder()).increment();
    }

    public long get(Kind kind, String mod) {
        LongAdder n = counts.get(new Key(kind, mod));
        return n == null ? 0 : n.sum();
    }

    /** The counts as {@code <origin>/<mod>}, sorted. */
    public SortedMap<String, Long> snapshot() {
        SortedMap<String, Long> out = new TreeMap<>();
        counts.forEach((k, n) -> out.put(k.kind().getSerializedName() + "/" + k.mod(), n.sum()));
        return out;
    }

    public void clear() {
        counts.clear();
    }
}
