package dev.apoc.raid.corpse;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.apoc.lib.event.CorpseEvent;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.raid.ApocRaid;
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
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Every player's corpse still lying somewhere, kept with the world ({@code data/apoc_raid_corpses.dat} beside the
 * overworld), so they are known where their chunks are not loaded: the lib's {@link CorpseQuery}. A corpse comes in as it
 * is made ({@link Corpses}), or as its chunk loads (corpses from before this list); it moves with it when it comes to
 * rest somewhere new, and goes when it does: emptied, its time up, destroyed. Unloading is not going. One whose time is
 * up while its chunk is not loaded goes from here at once, and whoever listens is told what was on it ({@link
 * CorpseEvent.Expired}); the body itself goes, without a word, as soon as its chunk loads.
 */
public final class CorpseRegistry extends SavedData {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Codec<List<ItemStack>> ITEMS = ItemStack.CODEC.listOf();
    private static final String NAME = "apoc_raid_corpses";
    private static final Factory<CorpseRegistry> FACTORY = new Factory<>(CorpseRegistry::new, CorpseRegistry::load, null);

    /** One corpse: whose, where it was last seen, when they died (active time, as {@link Corpse#diedAt}), and what is on it. */
    private record Entry(UUID owner, String ownerName, GlobalPos pos, long diedAt, List<ItemStack> items) {}

    /** How often those are looked at whose time may be up where nothing is loaded, in ticks. */
    private static final int LOOK = 100;

    private final Map<UUID, Entry> corpses = new LinkedHashMap<>();

    private CorpseRegistry() {}

    public static CorpseRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
    }

    /** {@code corpse} lies where it is now: noted, or moved there. Nothing for one with no owner (it goes at once). */
    void put(CorpseEntity corpse) {
        UUID owner = corpse.owner().orElse(null);
        if (owner == null) return;
        Entry entry = new Entry(owner, corpse.ownerName(), GlobalPos.of(corpse.level().dimension(), corpse.blockPosition()), corpse.diedAt(), Corpses.items(corpse));
        corpses.put(corpse.getUUID(), entry);
        setDirty();
    }

    /** As {@link #put}, but only for a corpse already noted: one being laid out before it is in the level is not yet. */
    void moved(CorpseEntity corpse) {
        if (corpses.containsKey(corpse.getUUID())) put(corpse);
    }

    /** The corpse is gone. Whether it was here still. */
    boolean remove(UUID corpse) {
        if (corpses.remove(corpse) == null) return false;
        setDirty();
        return true;
    }

    @EventBusSubscriber(modid = ApocRaid.MODID)
    static final class Clock {
        private Clock() {}

        @SubscribeEvent
        static void tick(ServerTickEvent.Post event) {
            if (event.getServer().getTickCount() % LOOK == 0) get(event.getServer()).expire(event.getServer());
        }
    }

    /** Those whose time is up where nothing is loaded are gone. One that is loaded sees to it itself. */
    void expire(MinecraftServer server) {
        long now = Regions.now(server), lifetime = RaidConfig.corpseLifetimeMinutes() * 60L * 20L;
        for (UUID id : List.copyOf(corpses.keySet())) {
            Entry e = corpses.get(id);
            if (e == null || now - e.diedAt() < lifetime) continue;
            ServerLevel level = server.getLevel(e.pos().dimension());
            if (level != null && level.getEntity(id) != null) continue;
            remove(id);
            if (level != null) NeoForge.EVENT_BUS.post(new CorpseEvent.Expired(level, e.pos().pos(), id, e.owner(), e.items()));
        }
    }

    /** For the GameTests: looks at once for those whose time is up where nothing is loaded. */
    public static void expireForTests(MinecraftServer server) {
        get(server).expire(server);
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
            c.put("items", ITEMS.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), e.items()).resultOrPartial(m -> LOG.warn("Could not keep what is on corpse {}: {}", id, m)).orElseGet(ListTag::new));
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
            registry.corpses.put(c.getUUID("corpse"), new Entry(c.getUUID("owner"), c.getString("owner_name"), pos, c.getLong("died_at"),
                    ITEMS.parse(registries.createSerializationContext(NbtOps.INSTANCE), c.get("items")).resultOrPartial(m -> LOG.warn("Could not read what is on a corpse: {}", m)).orElse(List.of())));
        }
        return registry;
    }
}
