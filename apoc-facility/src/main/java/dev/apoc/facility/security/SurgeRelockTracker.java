package dev.apoc.facility.security;

import dev.apoc.facility.FacilityConfig;
import dev.apoc.lib.event.SurgeEvent;
import dev.apoc.lib.region.SurgePhase;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Tracks opened security doors and shutters that opted into {@code relockOnSurge}, and automatically closes them when
 * {@link SurgeEvent.PhaseChanged} enters {@link SurgePhase#AFTERMATH} (event-driven, zero per-tick scanning).
 */
public final class SurgeRelockTracker {
    private static final Map<ResourceKey<Level>, Set<BlockPos>> OPEN_GATES = new HashMap<>();

    private SurgeRelockTracker() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SurgeRelockTracker::onSurgePhaseChanged);
    }

    public static void trackOpened(ServerLevel level, BlockPos pos) {
        OPEN_GATES.computeIfAbsent(level.dimension(), k -> new HashSet<>()).add(pos.immutable());
    }

    public static void untrack(ServerLevel level, BlockPos pos) {
        Set<BlockPos> set = OPEN_GATES.get(level.dimension());
        if (set != null) set.remove(pos);
    }

    private static void onSurgePhaseChanged(SurgeEvent.PhaseChanged event) {
        if (event.to() != SurgePhase.AFTERMATH || !FacilityConfig.relockOnSurgeAftermath()) return;
        relockAll(event.server());
    }

    public static void relockAll(MinecraftServer server) {
        for (Map.Entry<ResourceKey<Level>, Set<BlockPos>> entry : List.copyOf(OPEN_GATES.entrySet())) {
            ServerLevel level = server.getLevel(entry.getKey());
            if (level == null) continue;
            for (BlockPos pos : List.copyOf(entry.getValue())) {
                if (!level.isLoaded(pos)) continue;
                BlockState state = level.getBlockState(pos);
                if (state.getBlock() instanceof SecurityDoorBlock door) {
                    if (level.getBlockEntity(pos) instanceof SecurityLockBlockEntity be && be.lock().relockOnSurge()) {
                        door.closeFromSystem(level, pos, state);
                    }
                    entry.getValue().remove(pos);
                } else if (state.getBlock() instanceof SecurityShutterTopBlock shutterTop) {
                    if (level.getBlockEntity(pos) instanceof SecurityLockBlockEntity be && be.lock().relockOnSurge()) {
                        shutterTop.closeFromSystem(level, pos, state);
                    }
                    entry.getValue().remove(pos);
                } else {
                    entry.getValue().remove(pos);
                }
            }
        }
    }
}
