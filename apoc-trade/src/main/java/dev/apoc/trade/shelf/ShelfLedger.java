package dev.apoc.trade.shelf;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * How many times each player bought each offer since its shelf last restocked ({@code data/apoc_trade_shelves.dat} beside
 * the overworld). Counts from an earlier restock period read as 0 and are dropped when the shelf is next written.
 */
public final class ShelfLedger extends SavedData {
    private static final String NAME = "apoc_trade_shelves";
    private static final Factory<ShelfLedger> FACTORY = new Factory<>(ShelfLedger::new, ShelfLedger::load, null);

    private static final class Period {
        final long period;
        /** Offer key to player to count. */
        final Map<String, Map<UUID, Integer>> bought = new HashMap<>();

        Period(long period) {
            this.period = period;
        }
    }

    private final Map<ResourceLocation, Period> shelves = new HashMap<>();

    public static ShelfLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public int bought(ResourceLocation shelf, long period, String offer, UUID player) {
        Period p = shelves.get(shelf);
        if (p == null || p.period != period) return 0;
        return p.bought.getOrDefault(offer, Map.of()).getOrDefault(player, 0);
    }

    public void add(ResourceLocation shelf, long period, String offer, UUID player, int count) {
        Period p = shelves.get(shelf);
        if (p == null || p.period != period) {
            p = new Period(period);
            shelves.put(shelf, p);
        }
        p.bought.computeIfAbsent(offer, k -> new HashMap<>()).merge(player, count, Integer::sum);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        shelves.forEach((shelf, p) -> {
            CompoundTag t = new CompoundTag();
            t.putLong("period", p.period);
            CompoundTag offers = new CompoundTag();
            p.bought.forEach((offer, players) -> {
                CompoundTag counts = new CompoundTag();
                players.forEach((id, n) -> counts.putInt(id.toString(), n));
                offers.put(offer, counts);
            });
            t.put("offers", offers);
            all.put(shelf.toString(), t);
        });
        tag.put("shelves", all);
        return tag;
    }

    public static ShelfLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        ShelfLedger data = new ShelfLedger();
        CompoundTag all = tag.getCompound("shelves");
        for (String key : all.getAllKeys()) {
            ResourceLocation shelf = ResourceLocation.tryParse(key);
            if (shelf == null) continue;
            CompoundTag t = all.getCompound(key);
            Period p = new Period(t.getLong("period"));
            CompoundTag offers = t.getCompound("offers");
            for (String offer : offers.getAllKeys()) {
                CompoundTag counts = offers.getCompound(offer);
                Map<UUID, Integer> players = new HashMap<>();
                for (String id : counts.getAllKeys()) {
                    try {
                        players.put(UUID.fromString(id), counts.getInt(id));
                    } catch (IllegalArgumentException notAUuid) {
                        // Edited by hand; skip the entry rather than lose the rest.
                    }
                }
                p.bought.put(offer, players);
            }
            data.shelves.put(shelf, p);
        }
        return data;
    }
}
