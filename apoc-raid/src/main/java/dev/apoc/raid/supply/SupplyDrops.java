package dev.apoc.raid.supply;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

/** The supply drops there are, and when the next may come; kept with the world (the overworld's {@code data/apoc_raid_supply.dat}). */
public final class SupplyDrops extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String ID = "apoc_raid_supply";

    private final DropSchedule schedule = new DropSchedule();
    private final List<Drop> drops = new ArrayList<>();
    private int last;

    public SupplyDrops() {}

    public static SavedData.Factory<SupplyDrops> factory() {
        return new SavedData.Factory<>(SupplyDrops::new, SupplyDrops::load, null);
    }

    public static SupplyDrops of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(factory(), ID);
    }

    public DropSchedule schedule() {
        return schedule;
    }

    public List<Drop> all() {
        return List.copyOf(drops);
    }

    public Optional<Drop> get(int id) {
        return drops.stream().filter(d -> d.id() == id).findFirst();
    }

    /** One more, on its way to somewhere within {@code reach} of {@code centre}. */
    public Drop add(SupplyCrate.Kind kind, ResourceKey<Level> dimension, BlockPos centre, int reach, ResourceLocation theme) {
        Drop drop = new Drop(++last, kind, dimension, schedule.round(), centre.immutable(), reach, theme);
        drops.add(drop);
        setDirty();
        return drop;
    }

    void remove(Drop drop) {
        drops.remove(drop);
        setDirty();
    }

    /** Whether any there is {@code is}. */
    boolean any(Predicate<Drop> is) {
        return drops.stream().anyMatch(is);
    }

    public static SupplyDrops load(CompoundTag tag, HolderLookup.Provider registries) {
        SupplyDrops all = new SupplyDrops();
        all.schedule.load(tag.getCompound("schedule"));
        all.last = tag.getInt("last");
        for (Tag t : tag.getList("drops", Tag.TAG_COMPOUND)) {
            Drop.load((CompoundTag) t, registries).ifPresentOrElse(all.drops::add, () -> LOG.warn("A supply drop could not be read: {}", t));
        }
        return all;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("schedule", schedule.save());
        tag.putInt("last", last);
        ListTag list = new ListTag();
        for (Drop drop : drops) list.add(drop.save(registries));
        tag.put("drops", list);
        return tag;
    }
}
