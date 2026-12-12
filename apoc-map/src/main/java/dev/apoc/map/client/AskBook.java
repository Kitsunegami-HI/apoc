package dev.apoc.map.client;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

/**
 * Which tiles a client has asked for and not had answered, with the time each was sent: at most {@link #max} at once
 * per layer, given up after {@link #timeout} and then free to be asked again, whether or not anything still wants that
 * tile (a view that moved on must not keep its slots). What waits to be sent goes out at most a server's worth a tick.
 * Pure bookkeeping, time passed in: tested on its own.
 */
final class AskBook<K> {
    private final ToIntFunction<K> layer;
    private final int[] counts;
    private final int max;
    private final long timeout;
    /** Asking, by when it was last sent (or asked, until sent): oldest first. */
    private final LinkedHashMap<K, Long> since = new LinkedHashMap<>();
    /** Asked and not sent yet, first asked first. */
    private final LinkedHashSet<K> unsent = new LinkedHashSet<>();

    AskBook(int layers, ToIntFunction<K> layer, int max, long timeout) {
        this.layer = layer;
        this.counts = new int[layers];
        this.max = max;
        this.timeout = timeout;
    }

    boolean asking(K key) {
        return since.containsKey(key);
    }

    /** Whether one more of this key's layer may be asked for now. */
    boolean room(K key) {
        return counts[layer.applyAsInt(key)] < max;
    }

    /** Asks for a tile (it goes out with the next {@link #send}); does nothing if it is already being asked for. */
    void ask(K key, long now) {
        if (since.containsKey(key)) return;
        since.put(key, now);
        counts[layer.applyAsInt(key)]++;
        unsent.add(key);
    }

    /** The answer came, or the tile is no longer kept: its slot is free. */
    void done(K key) {
        if (since.remove(key) != null) counts[layer.applyAsInt(key)]--;
        unsent.remove(key);
    }

    /** Gives up the asks sent longer than {@link #timeout} ago (unanswered: the server dropped them); returns them. */
    List<K> sweep(long now) {
        List<K> gone = new ArrayList<>();
        for (Iterator<Map.Entry<K, Long>> it = since.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<K, Long> e = it.next();
            if (now - e.getValue() <= timeout) break;
            if (unsent.contains(e.getKey())) continue;
            it.remove();
            counts[layer.applyAsInt(e.getKey())]--;
            gone.add(e.getKey());
        }
        return gone;
    }

    /** Up to {@code most} asks to send now, oldest asked first; their time-out starts now. */
    List<K> send(int most, long now) {
        List<K> out = new ArrayList<>();
        for (Iterator<K> it = unsent.iterator(); it.hasNext() && out.size() < most; ) {
            K key = it.next();
            it.remove();
            since.remove(key);
            since.put(key, now);
            out.add(key);
        }
        return out;
    }

    /** Asks not answered, all layers. */
    int asking() {
        return since.size();
    }

    int askingIn(int layerIndex) {
        return counts[layerIndex];
    }

    boolean unsent() {
        return !unsent.isEmpty();
    }

    void clear() {
        since.clear();
        unsent.clear();
        java.util.Arrays.fill(counts, 0);
    }
}
