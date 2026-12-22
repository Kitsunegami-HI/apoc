package dev.apoc.facility.safehouse;

import dev.apoc.facility.FacilityConfig;
import dev.apoc.lib.service.SafehouseQuery;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The safehouse generators that are on in one dimension, kept with its saved data, so that they count in unloaded
 * chunks too. The generators themselves keep it up to date ({@link SafehouseGeneratorBlock}).
 */
public final class Safehouses extends SavedData {
    private static final String ID = "apoc_facility_safehouses";

    /** What apoc-facility answers the other mods with. */
    public static final SafehouseQuery QUERY = new SafehouseQuery() {
        @Override
        public List<Safehouse> active(ServerLevel level) {
            return of(level).on.longStream().mapToObj(pos -> safehouse(BlockPos.of(pos))).toList();
        }

        @Override
        public boolean hit(ServerLevel level, BlockPos generator, float damage, @Nullable Entity by) {
            return level.isLoaded(generator) && level.getBlockEntity(generator) instanceof SafehouseGeneratorBlockEntity e
                    && e.hit(level, damage, by);
        }
    };

    final LongSet on = new LongLinkedOpenHashSet();

    Safehouses() {}

    static Safehouses of(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(Safehouses::new, Safehouses::load, null), ID);
    }

    /** The safehouse of the generator at {@code generator}. */
    static SafehouseQuery.Safehouse safehouse(BlockPos generator) {
        return new SafehouseQuery.Safehouse(generator, FacilityConfig.safehouseRadius());
    }

    /** The generator at {@code generator} is now on, or is not (any more). Whether that is news. */
    static boolean note(ServerLevel level, BlockPos generator, boolean isOn) {
        Safehouses data = of(level);
        if (!(isOn ? data.on.add(generator.asLong()) : data.on.remove(generator.asLong()))) return false;
        data.setDirty();
        return true;
    }

    static Safehouses load(CompoundTag tag, HolderLookup.Provider registries) {
        Safehouses data = new Safehouses();
        for (long pos : tag.getLongArray("on")) data.on.add(pos);
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLongArray("on", on.toLongArray());
        return tag;
    }
}
