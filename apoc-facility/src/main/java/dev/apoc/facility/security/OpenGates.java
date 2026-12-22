package dev.apoc.facility.security;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.RegionQuery;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The gates standing open, and who opened each. When that player's sortie ends, by extraction or by death, the gates
 * they opened close; so does any gate once the map has been refreshed since it was opened, by the epoch its building goes
 * by ({@link BuildingQuery}), whatever became of who opened it. One whose chunk is not loaded then closes when it loads,
 * one that is jammed when it moves again. Whoever is inside finds their own way out.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class OpenGates extends SavedData {
    private static final String ID = "apoc_facility_open_gates";
    /** How often, in ticks, it is looked whether the map has been refreshed. */
    private static final int EVERY = 20;
    private static Supplier<RegionQuery> regions = RegionQuery::get;

    /**
     * A gate standing open.
     *
     * @param opener who opened it; {@link Util#NIL_UUID} if it is to close as it loads, or moves again
     * @param home   where the time of its building is told
     * @param epoch  the epoch there as it was opened
     */
    private record Open(UUID opener, BlockPos home, long epoch) {}

    private record Entry(GlobalPos gate, Open open) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("gate").forGetter(Entry::gate),
                UUIDUtil.CODEC.fieldOf("opener").forGetter(e -> e.open.opener),
                BlockPos.CODEC.fieldOf("home").forGetter(e -> e.open.home),
                Codec.LONG.fieldOf("epoch").forGetter(e -> e.open.epoch)
        ).apply(i, (gate, opener, home, epoch) -> new Entry(gate, new Open(opener, home, epoch))));
    }

    private final Map<GlobalPos, Open> gates = new HashMap<>();

    public static OpenGates get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(OpenGates::new, OpenGates::load, null), ID);
    }

    void opened(ServerLevel level, BlockPos gate, Player by) {
        BlockPos home = BuildingQuery.get().home(level, gate).immutable();
        gates.put(GlobalPos.of(level.dimension(), gate.immutable()), new Open(by.getUUID(), home, regions.get().at(level, home).epoch()));
        setDirty();
    }

    void closed(ServerLevel level, BlockPos gate) {
        if (gates.remove(GlobalPos.of(level.dimension(), gate)) != null) setDirty();
    }

    private static boolean over(ServerLevel level, Open open) {
        return open.opener.equals(Util.NIL_UUID) || regions.get().at(level, open.home).epoch() != open.epoch;
    }

    /** A gate's block entity loaded, or it moves again: if it is to close, it does so next tick. */
    public void loaded(ServerLevel level, BlockPos gate) {
        Open open = gates.get(GlobalPos.of(level.dimension(), gate));
        if (open != null && over(level, open)) level.scheduleTick(gate, level.getBlockState(gate).getBlock(), 1);
    }

    /** The sortie of {@code player} ended. */
    public void sortieEnded(MinecraftServer server, UUID player) {
        for (Map.Entry<GlobalPos, Open> e : List.copyOf(gates.entrySet())) {
            if (!e.getValue().opener.equals(player)) continue;
            GlobalPos at = e.getKey();
            ServerLevel level = server.getLevel(at.dimension());
            if (level == null || !level.isLoaded(at.pos())) closeAsItLoads(at);
            else close(level, at);
        }
    }

    private void close(ServerLevel level, GlobalPos at) {
        gates.remove(at);
        setDirty();
        SecurityGate gate = SecurityGate.at(level, at.pos());
        if (gate != null) gate.close();
    }

    public void closeAsItLoads(GlobalPos gate) {
        gates.put(gate, new Open(Util.NIL_UUID, gate.pos(), 0));
        setDirty();
    }

    /** Closes those loaded that were opened before the map was last refreshed. One that is jammed waits till it moves again. */
    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % EVERY != 0) return;
        OpenGates all = get(server);
        for (Map.Entry<GlobalPos, Open> e : List.copyOf(all.gates.entrySet())) {
            ServerLevel level = server.getLevel(e.getKey().dimension());
            if (level == null || !level.isLoaded(e.getKey().pos()) || e.getValue().opener.equals(Util.NIL_UUID)) continue;
            if (over(level, e.getValue())) all.close(level, e.getKey());
        }
    }

    /** Who opened {@code gate}; null if it is not on the list. */
    public @Nullable UUID opener(GlobalPos gate) {
        Open open = gates.get(gate);
        return open == null ? null : open.opener;
    }

    /** For tests: the regions, in place of their provider; null puts the provider back. */
    public static void setRegionsForTests(@Nullable RegionQuery query) {
        regions = query == null ? RegionQuery::get : () -> query;
    }

    @SubscribeEvent
    static void onExtract(SortieEvent.Extract event) {
        get(event.player().server).sortieEnded(event.player().server, event.player().getUUID());
    }

    @SubscribeEvent
    static void onFail(SortieEvent.Fail event) {
        get(event.player().server).sortieEnded(event.player().server, event.player().getUUID());
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        List<Entry> entries = gates.entrySet().stream().map(e -> new Entry(e.getKey(), e.getValue())).toList();
        tag.put("gates", Entry.CODEC.listOf().encodeStart(NbtOps.INSTANCE, entries).getOrThrow());
        return tag;
    }

    public static OpenGates load(CompoundTag tag, HolderLookup.Provider registries) {
        OpenGates data = new OpenGates();
        Entry.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("gates")).result()
                .ifPresent(entries -> entries.forEach(e -> data.gates.put(e.gate(), e.open())));
        return data;
    }
}
