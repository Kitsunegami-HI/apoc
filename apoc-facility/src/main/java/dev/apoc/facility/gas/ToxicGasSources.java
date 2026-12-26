package dev.apoc.facility.gas;

import dev.apoc.facility.ApocFacility;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Tracks loaded {@link ToxicGasSourceBlockEntity} instances per level so mist handles are cleanly released on unload. */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class ToxicGasSources {
    private static final Map<ServerLevel, Set<ToxicGasSourceBlockEntity>> LOADED = new HashMap<>();

    private ToxicGasSources() {}

    static void loaded(ServerLevel level, ToxicGasSourceBlockEntity source) {
        LOADED.computeIfAbsent(level, l -> new LinkedHashSet<>()).add(source);
    }

    static void unloaded(ServerLevel level, ToxicGasSourceBlockEntity source) {
        Set<ToxicGasSourceBlockEntity> there = LOADED.get(level);
        if (there != null) there.remove(source);
    }

    public static Set<ToxicGasSourceBlockEntity> all(ServerLevel level) {
        return Set.copyOf(LOADED.getOrDefault(level, Set.of()));
    }

    @SubscribeEvent
    static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            Set<ToxicGasSourceBlockEntity> there = LOADED.remove(level);
            if (there != null) {
                for (ToxicGasSourceBlockEntity source : there) source.clearSmokes();
            }
        }
    }
}
