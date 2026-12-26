package dev.apoc.trade.value;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The disasters {@link DisasterPrices} goes by, kept through a restart in {@code data/apoc_trade_disasters.dat} beside the
 * overworld. Whoever runs them says so only as they move on a phase.
 */
public final class DisastersOn extends SavedData {
    private static final String NAME = "apoc_trade_disasters";
    private static final Factory<DisastersOn> FACTORY = new Factory<>(DisastersOn::new, DisastersOn::load, null);

    private final Set<ResourceLocation> on = new HashSet<>();

    public static DisastersOn get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    public Set<ResourceLocation> on() {
        return Set.copyOf(on);
    }

    void set(Collection<ResourceLocation> now) {
        on.clear();
        on.addAll(now);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        on.forEach(id -> list.add(StringTag.valueOf(id.toString())));
        tag.put("on", list);
        return tag;
    }

    public static DisastersOn load(CompoundTag tag, HolderLookup.Provider registries) {
        DisastersOn data = new DisastersOn();
        for (Tag id : tag.getList("on", Tag.TAG_STRING)) {
            ResourceLocation disaster = ResourceLocation.tryParse(id.getAsString());
            if (disaster != null) data.on.add(disaster);
        }
        return data;
    }
}
