package dev.apoc.trade.recycler;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * How much each player got from recyclers today, for the daily cap ({@code data/apoc_trade_recycled.dat} beside the
 * overworld). A count from an earlier day reads as 0 and is dropped when next written.
 */
public final class RecycleLedger extends SavedData {
    private static final String NAME = "apoc_trade_recycled";
    private static final Factory<RecycleLedger> FACTORY = new Factory<>(RecycleLedger::new, RecycleLedger::load, null);

    private record Day(long day, long earned) {}

    private final Map<UUID, Day> earned = new HashMap<>();

    public static RecycleLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** What {@code player} got from recyclers on {@code day}. */
    public long earned(UUID player, long day) {
        Day d = earned.get(player);
        return d == null || d.day() != day ? 0 : d.earned();
    }

    public void add(UUID player, long day, long amount) {
        long before = earned(player, day);
        long after = before + amount < before ? Long.MAX_VALUE : before + amount;
        earned.put(player, new Day(day, after));
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        earned.forEach((id, d) -> {
            CompoundTag t = new CompoundTag();
            t.putLong("day", d.day());
            t.putLong("earned", d.earned());
            all.put(id.toString(), t);
        });
        tag.put("players", all);
        return tag;
    }

    public static RecycleLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        RecycleLedger data = new RecycleLedger();
        CompoundTag all = tag.getCompound("players");
        for (String key : all.getAllKeys()) {
            try {
                CompoundTag t = all.getCompound(key);
                data.earned.put(UUID.fromString(key), new Day(t.getLong("day"), t.getLong("earned")));
            } catch (IllegalArgumentException notAUuid) {
                // Edited by hand; skip the entry rather than lose the rest.
            }
        }
        return data;
    }
}
