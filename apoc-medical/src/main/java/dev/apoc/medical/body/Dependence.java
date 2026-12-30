package dev.apoc.medical.body;

import dev.apoc.medical.MedicalConfig;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;

/** Dependence persists below the level at which it began. A course can outlast even the last point. */
public final class Dependence {
    public record Habit(double level, boolean dependent, int since, int course) {
        public boolean bad() {
            return dependent && level >= MedicalConfig.value(MedicalConfig.BAD_AT);
        }

        Habit change(double value, int elapsed, int left) {
            double next = Math.clamp(value, 0, 100);
            boolean hooked = next >= MedicalConfig.value(MedicalConfig.DEPENDENT_AT)
                    || dependent && next >= MedicalConfig.value(MedicalConfig.FREE_BELOW);
            return new Habit(next, hooked, elapsed, left);
        }
    }

    private static final Habit NONE = new Habit(0, false, 0, 0);
    private final Map<String, Habit> habits = new LinkedHashMap<>();

    public Map<String, Habit> all() {
        return Collections.unmodifiableMap(habits);
    }

    public void clear() {
        habits.clear();
    }

    public void copyFrom(Dependence other) {
        clear();
        habits.putAll(other.habits);
    }

    public void set(String kind, double level) {
        Habit old = habits.getOrDefault(kind, NONE);
        if (level <= 0 && old.course == 0) habits.remove(kind);
        else habits.put(kind, old.change(level, old.since, old.course));
    }

    /** Taking another dose gives relief even during the delay before it starts to work. */
    public void take(String kind, double amount) {
        Habit old = habits.getOrDefault(kind, NONE);
        if (old != NONE || amount > 0) habits.put(kind, old.change(old.level + amount, 0, old.course));
    }

    public float strength(List<String> classes) {
        float factor = 1;
        for (String kind : classes) {
            Habit habit = habits.get(kind);
            if (habit == null) continue;
            if (habit.course > 0) return 0;
            if (habit.dependent) factor = Math.min(factor, habit.bad() ? 0.5f : 0.7f);
        }
        return factor;
    }

    /** No second course until the whole day has run, even for a different class. */
    public @Nullable String highest() {
        String highest = null;
        double most = 0;
        for (var entry : habits.entrySet()) {
            Habit h = entry.getValue();
            if (h.course > 0) return null;
            if (h.level > most) {
                highest = entry.getKey();
                most = h.level;
            }
        }
        return highest;
    }

    public void detox(double amount) {
        String kind = highest();
        if (kind == null) return;
        Habit h = habits.get(kind);
        habits.put(kind, h.change(h.level - amount, h.since, 24000));
    }

    /** Advance while the same classes are working. The dose clock advances just afterwards. */
    public void advance(int ticks, Predicate<String> working) {
        double fall = MedicalConfig.value(MedicalConfig.FALL_PER_MINUTE) * ticks / 1200;
        habits.replaceAll((kind, h) -> h.change(h.level - fall,
                working.test(kind) ? 0 : (int) Math.min(Integer.MAX_VALUE, (long) h.since + ticks),
                Math.max(0, h.course - ticks)));
        habits.values().removeIf(h -> h.level <= 0 && h.course == 0);
    }

    public int withdrawal(Predicate<String> working) {
        if (habits.isEmpty() || !MedicalConfig.value(MedicalConfig.ADDICTION)) return 0;
        int wait = 20 * MedicalConfig.value(MedicalConfig.WITHDRAWAL_AFTER);
        int worst = 0;
        for (var entry : habits.entrySet()) {
            Habit h = entry.getValue();
            if (!h.dependent || h.course > 0 || h.since < wait || working.test(entry.getKey())) continue;
            worst = Math.max(worst, h.bad() ? 2 : 1);
        }
        return worst;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        habits.forEach((kind, h) -> {
            CompoundTag one = new CompoundTag();
            one.putDouble("level", h.level);
            one.putBoolean("dependent", h.dependent);
            one.putInt("since", h.since);
            one.putInt("course", h.course);
            tag.put(kind, one);
        });
        return tag;
    }

    void load(CompoundTag tag) {
        clear();
        for (String kind : tag.getAllKeys()) {
            CompoundTag one = tag.getCompound(kind);
            habits.put(kind, new Habit(one.getDouble("level"), one.getBoolean("dependent"), one.getInt("since"), one.getInt("course")));
        }
    }
}
