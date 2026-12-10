package dev.apoc.trade.buyback;

import dev.apoc.trade.TradeClock;
import dev.apoc.trade.TradeConfig;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * How full each group of each {@link BuybackList} is ({@code data/apoc_trade_market.dat} beside the overworld): what
 * players sold into it, in money's worth. It empties with real time, at a pace that takes a full one
 * {@code recoverHours} to empty.
 */
public final class Market extends SavedData {
    private static final String NAME = "apoc_trade_market";
    private static final Factory<Market> FACTORY = new Factory<>(Market::new, Market::load, null);

    /** {@code fill} at {@code at} (milliseconds). */
    private record State(double fill, long at) {}

    private final Map<String, State> groups = new HashMap<>();

    public static Market get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    private double now(String key, int full) {
        State s = groups.get(key);
        if (s == null) return 0;
        double hours = Math.max(0, TradeClock.millis() - s.at()) / 3_600_000.0;
        return Math.clamp(s.fill() - full * hours / TradeConfig.rules().market().recoverHours(), 0, full);
    }

    /** How full a group that takes {@code full} is, in whole money; rounded up, so selling bit by bit gains nothing. */
    public int fill(ResourceLocation list, String group, int full) {
        return (int) Math.ceil(now(list + "#" + group, full));
    }

    public void add(ResourceLocation list, String group, int full, double worth) {
        String key = list + "#" + group;
        groups.put(key, new State(now(key, full) + worth, TradeClock.millis()));
        setDirty();
    }

    /** For GameTests: empties every group. */
    public void clear() {
        groups.clear();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        groups.forEach((key, s) -> {
            CompoundTag t = new CompoundTag();
            t.putDouble("fill", s.fill());
            t.putLong("at", s.at());
            tag.put(key, t);
        });
        return tag;
    }

    public static Market load(CompoundTag tag, HolderLookup.Provider registries) {
        Market data = new Market();
        for (String key : tag.getAllKeys()) {
            CompoundTag t = tag.getCompound(key);
            data.groups.put(key, new State(t.getDouble("fill"), t.getLong("at")));
        }
        return data;
    }
}
