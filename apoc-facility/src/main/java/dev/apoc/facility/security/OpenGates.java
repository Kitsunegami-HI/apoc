package dev.apoc.facility.security;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.facility.ApocFacility;
import dev.apoc.lib.event.SortieEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

/**
 * The gates standing open, and who opened each. When that player's sortie ends, by extraction or by death, the gates
 * they opened close; one whose chunk is not loaded then closes when it loads, one that is jammed when it moves again. Whoever is inside finds their own way out.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class OpenGates extends SavedData {
    private static final String ID = "apoc_facility_open_gates";

    private record Entry(GlobalPos gate, UUID opener) {
        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("gate").forGetter(Entry::gate),
                UUIDUtil.CODEC.fieldOf("opener").forGetter(Entry::opener)
        ).apply(i, Entry::new));
    }

    /** Who opened each gate; {@link Util#NIL_UUID} for one that is to close as it loads, or moves again. */
    private final Map<GlobalPos, UUID> openers = new HashMap<>();

    public static OpenGates get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(OpenGates::new, OpenGates::load, null), ID);
    }

    void opened(ServerLevel level, BlockPos gate, Player by) {
        openers.put(GlobalPos.of(level.dimension(), gate.immutable()), by.getUUID());
        setDirty();
    }

    void closed(ServerLevel level, BlockPos gate) {
        if (openers.remove(GlobalPos.of(level.dimension(), gate)) != null) setDirty();
    }

    /** A gate's block entity loaded, or it moves again: if it is to close, it does so next tick. */
    public void loaded(ServerLevel level, BlockPos gate) {
        if (!Util.NIL_UUID.equals(openers.get(GlobalPos.of(level.dimension(), gate)))) return;
        level.scheduleTick(gate, level.getBlockState(gate).getBlock(), 1);
    }

    /** The sortie of {@code player} ended. */
    public void sortieEnded(MinecraftServer server, UUID player) {
        for (Map.Entry<GlobalPos, UUID> e : List.copyOf(openers.entrySet())) {
            if (!e.getValue().equals(player)) continue;
            GlobalPos at = e.getKey();
            ServerLevel level = server.getLevel(at.dimension());
            if (level == null || !level.isLoaded(at.pos())) {
                closeAsItLoads(at);
            } else {
                openers.remove(at);
                SecurityGate gate = SecurityGate.at(level, at.pos());
                if (gate != null) gate.close();
            }
            setDirty();
        }
    }

    public void closeAsItLoads(GlobalPos gate) {
        openers.put(gate, Util.NIL_UUID);
        setDirty();
    }

    /** Who opened {@code gate}; null if it is not on the list. */
    public @Nullable UUID opener(GlobalPos gate) {
        return openers.get(gate);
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
        List<Entry> entries = openers.entrySet().stream().map(e -> new Entry(e.getKey(), e.getValue())).toList();
        tag.put("gates", Entry.CODEC.listOf().encodeStart(NbtOps.INSTANCE, entries).getOrThrow());
        return tag;
    }

    public static OpenGates load(CompoundTag tag, HolderLookup.Provider registries) {
        OpenGates data = new OpenGates();
        Entry.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("gates")).result()
                .ifPresent(entries -> entries.forEach(e -> data.openers.put(e.gate(), e.opener())));
        return data;
    }
}
