package dev.apoc.companion.bond;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

/** An immutable history for a hire, independent of its current body and of which dimension is ticking it. */
public record Bond(int affection, int trust, int feeling, long changed, Map<Event, Memory> memories) {
    public static final Bond NEW = new Bond(0, 0, 0, 0, Map.of());
    public static final int FADE = 600;
    public static final int LIMIT = 50;

    /** Minimum game ticks between two meaningful occurrences, including across recall and logout. */
    public enum Event {
        FOOD(12000), MEAL(8000), COMPANY(12000), POINT(6000), COVER(3600), RESCUE(18000), AID(12000), HIT(1200),
        // Optional specialty memory, appended to keep all previous wire ordinals stable.
        BREACH(12000), JOINT_RESCUE(12000), SHARED_FIND(12000), RECOVERY(24000), MUSIC(12000);

        final int interval;
        Event(int interval) { this.interval = interval; }

        public String key() { return name().toLowerCase(Locale.ROOT); }
    }

    /** Keep the first time, the latest occasion and total per kind. A snack can never evict a rescue. */
    public record Memory(Event event, long first, long last, int times, ResourceLocation dimension, BlockPos place) {}

    public Bond {
        affection = Math.clamp(affection, 0, 100);
        trust = Math.clamp(trust, 0, 100);
        feeling = Math.clamp(feeling, -LIMIT, LIMIT);
        changed = Math.max(0, changed);
        memories = Map.copyOf(memories);
    }

    /** Neutral over time, never across zero. This is a read, not a timer that dirties a chunk every tick. */
    public int mood(long now) {
        long fade = Math.max(0, now - changed) / FADE;
        return Integer.signum(feeling) * (int) Math.max(0, Math.abs(feeling) - fade);
    }

    public enum Rapport { NEW, FAMILIAR, TRUSTED;
        public String key() { return name().toLowerCase(Locale.ROOT); }
    }

    /** Derived from shared experiences. Temporary moods affect responses, not the journal heading. */
    public Rapport rapport() {
        if (close() && confides()) return Rapport.TRUSTED;
        if (close() || confides() || memories.keySet().stream().anyMatch(e -> e != Event.HIT)) return Rapport.FAMILIAR;
        return Rapport.NEW;
    }

    public boolean close() { return affection >= 16; }
    public boolean confides() { return trust >= 12; }

    public List<Memory> recent() {
        return memories.values().stream().sorted(Comparator.comparingLong(Memory::last).reversed()
                .thenComparing(Memory::event)).toList();
    }

    public boolean recent(Event event, long now, int interval) {
        Memory past = memories.get(event);
        return past != null && now >= past.last && now - past.last < interval;
    }

    public Bond remember(Event event, Disposition.Response response, long now, ResourceLocation dimension, BlockPos at) {
        if (recent(event, now, event.interval)) return this;
        // Hurting her and immediately helping her back up is not an act of trust.
        if (event == Event.RESCUE && recent(Event.HIT, now, 2400)) return this;
        Memory previous = memories.get(event);
        var updated = new EnumMap<Event, Memory>(Event.class);
        updated.putAll(memories);
        long first = previous == null ? now : Math.min(now, previous.first);
        int count = previous == null ? 1 : Math.min(9999, previous.times + 1);
        updated.put(event, new Memory(event, first, now, count, dimension, at.immutable()));
        return new Bond(affection + response.affection(), trust + response.trust(), mood(now) + response.mood(), now, updated);
    }

    public CompoundTag save() {
        CompoundTag out = new CompoundTag();
        out.putInt("affection", affection);
        out.putInt("trust", trust);
        out.putInt("feeling", feeling);
        out.putLong("changed", changed);
        for (Memory memory : memories.values()) {
            CompoundTag item = new CompoundTag();
            item.putLong("first", memory.first);
            item.putLong("last", memory.last);
            item.putInt("times", memory.times);
            item.putString("dimension", memory.dimension.toString());
            item.putLong("place", memory.place.asLong());
            out.put(memory.event.key(), item);
        }
        return out;
    }

    public static Bond load(CompoundTag tag) {
        var past = new EnumMap<Event, Memory>(Event.class);
        for (Event event : Event.values()) {
            if (!tag.contains(event.key(), Tag.TAG_COMPOUND)) continue;
            CompoundTag item = tag.getCompound(event.key());
            ResourceLocation world = ResourceLocation.tryParse(item.getString("dimension"));
            if (world == null || world.getPath().isEmpty() || item.getInt("times") <= 0
                    || !item.contains("place", Tag.TAG_LONG) || !item.contains("last", Tag.TAG_LONG)) continue;
            long last = Math.max(0, item.getLong("last"));
            past.put(event, new Memory(event, Math.clamp(item.getLong("first"), 0, last), last,
                    Math.min(9999, item.getInt("times")), world, BlockPos.of(item.getLong("place"))));
        }
        return new Bond(tag.getInt("affection"), tag.getInt("trust"), tag.getInt("feeling"), tag.getLong("changed"), past);
    }
}
