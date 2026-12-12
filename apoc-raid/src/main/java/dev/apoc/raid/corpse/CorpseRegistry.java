package dev.apoc.raid.corpse;

import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.region.Regions;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Every player's corpse still lying somewhere, kept with the world ({@code data/apoc_raid_corpses.dat} beside the
 * overworld), so they are known where their chunks are not loaded: the lib's {@link CorpseQuery}. A corpse comes in as it
 * is made ({@link Corpses}), or as its chunk loads (corpses from before this list); it moves with it when it comes to
 * rest somewhere new, and goes when it does: emptied, its time up, destroyed. Unloading is not going. One whose time is
 * up while its chunk is not loaded (it goes as soon as it is) is not lying any more.
 */
public final class CorpseRegistry extends SavedData {
    private static final String NAME = "apoc_raid_corpses";
    private static final Factory<CorpseRegistry> FACTORY = new Factory<>(CorpseRegistry::new, CorpseRegistry::load, null);

    /** One corpse: whose, where it was last seen, and when they died (active time, as {@link Corpse#diedAt}). */
    private record Entry(UUID owner, String ownerName, GlobalPos pos, long diedAt) {}

    private final Map<UUID, Entry> corpses = new LinkedHashMap<>();

    private CorpseRegistry() {}

    public static CorpseRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** {@code corpse} lies where it is now: noted, or moved there. Nothing for one with no owner (it goes at once). */
    void put(CorpseEntity corpse) {
        UUID owner = corpse.owner().orElse(null);
        if (owner == null) return;
        Entry entry = new Entry(owner, corpse.ownerName(), GlobalPos.of(corpse.level().dimension(), corpse.blockPosition()), corpse.diedAt());
        if (!entry.equals(corpses.put(corpse.getUUID(), entry))) setDirty();
    }

    /** As {@link #put}, but only for a corpse already noted: one being laid out before it is in the level is not yet. */
    void moved(CorpseEntity corpse) {
        if (corpses.containsKey(corpse.getUUID())) put(corpse);
    }

    /** The corpse is gone. */
    void remove(UUID corpse) {
        if (corpses.remove(corpse) != null) setDirty();
    }

    /** The corpses still lying, oldest first. */
    public List<CorpseQuery.Corpse> lying(MinecraftServer server) {
        long now = Regions.now(server), lifetime = RaidConfig.corpseLifetimeMinutes() * 60L * 20L;
        List<CorpseQuery.Corpse> out = new ArrayList<>();
        corpses.forEach((id, e) -> {
            if (now - e.diedAt() < lifetime) out.add(new CorpseQuery.Corpse(id, e.owner(), e.ownerName(), e.pos()));
        });
        return out;
    }

    /** For the GameTests: the list saved and read back in its place, as a restart does; what was read. */
    public static CorpseRegistry reloadForTests(MinecraftServer server) {
        CorpseRegistry loaded = load(get(server).save(new CompoundTag(), server.registryAccess()), server.registryAccess());
        server.overworld().getDataStorage().set(NAME, loaded);
        return loaded;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        corpses.forEach((id, e) -> {
            CompoundTag c = new CompoundTag();
            c.putUUID("corpse", id);
            c.putUUID("owner", e.owner());
            c.putString("owner_name", e.ownerName());
            c.putString("dimension", e.pos().dimension().location().toString());
            c.putLong("pos", e.pos().pos().asLong());
            c.putLong("died_at", e.diedAt());
            list.add(c);
        });
        tag.put("corpses", list);
        return tag;
    }

    static CorpseRegistry load(CompoundTag tag, HolderLookup.Provider registries) {
        CorpseRegistry registry = new CorpseRegistry();
        for (Tag t : tag.getList("corpses", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            ResourceLocation dimension = ResourceLocation.tryParse(c.getString("dimension"));
            if (dimension == null || !c.hasUUID("corpse") || !c.hasUUID("owner")) continue;
            GlobalPos pos = GlobalPos.of(ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(c.getLong("pos")));
            registry.corpses.put(c.getUUID("corpse"), new Entry(c.getUUID("owner"), c.getString("owner_name"), pos, c.getLong("died_at")));
        }
        return registry;
    }
}
