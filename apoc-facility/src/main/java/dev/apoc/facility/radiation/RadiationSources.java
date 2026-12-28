package dev.apoc.facility.radiation;

import dev.apoc.facility.ApocFacility;
import dev.apoc.lib.event.ClimateEvent;
import dev.apoc.lib.service.RadiationQuery;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Where the radiation comes from ({@link RadiationQuery}): the radiation sources in loaded chunks, each with its
 * reach. Nothing scans for them, and nobody is told: they are neither seen nor heard, but for one that flares and asks for it
 * ({@link Glow}).
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class RadiationSources {
    private static final Map<ServerLevel, Set<RadiationSourceBlockEntity>> LOADED = new HashMap<>();
    /** What a warm radiator adds to what an entity feels ({@link ClimateEvent}), and how many degrees Celsius that is right by it. */
    public static final ResourceLocation RADIATOR = ApocFacility.id("radiator");
    public static final float RADIATOR_WARMTH = 24;

    /** What apoc-facility answers the other mods with. */
    public static final RadiationQuery QUERY = new RadiationQuery() {
        @Override
        public double at(ServerLevel level, Vec3 pos) {
            double dose = 0;
            for (RadiationSourceBlockEntity source : LOADED.getOrDefault(level, Set.of())) dose += source.at(pos);
            return dose;
        }

        @Override
        public double most(ServerLevel level, Vec3 pos) {
            double dose = 0;
            for (RadiationSourceBlockEntity source : LOADED.getOrDefault(level, Set.of())) dose += source.most(pos);
            return dose;
        }
    };

    private RadiationSources() {}

    /** Those loaded that can blow up. */
    public static List<RadiationSourceBlockEntity> reactors(ServerLevel level) {
        return LOADED.getOrDefault(level, Set.of()).stream().filter(source -> source.reactor() != null).toList();
    }

    static void loaded(ServerLevel level, RadiationSourceBlockEntity source) {
        LOADED.computeIfAbsent(level, l -> new LinkedHashSet<>()).add(source);
    }

    static void unloaded(ServerLevel level, RadiationSourceBlockEntity source) {
        Set<RadiationSourceBlockEntity> there = LOADED.get(level);
        if (there != null) there.remove(source);
    }

    /** Only a radiator with a source in its pipes is warm: there is no power anywhere for the others. */
    @SubscribeEvent
    static void onClimate(ClimateEvent event) {
        if (!(event.entity().level() instanceof ServerLevel level)) return;
        Vec3 at = event.entity().position().add(0, 0.5, 0);
        double warmest = 0;
        for (RadiationSourceBlockEntity source : LOADED.getOrDefault(level, Set.of())) warmest = Math.max(warmest, source.warmth(at));
        if (warmest > 0) event.add(RADIATOR, (float) (warmest * RADIATOR_WARMTH));
    }

    @SubscribeEvent
    static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LOADED.remove(level);
    }
}
