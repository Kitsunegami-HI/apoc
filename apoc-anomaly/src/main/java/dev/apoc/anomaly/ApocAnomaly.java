package dev.apoc.anomaly;

import dev.apoc.anomaly.field.Anomalies;
import dev.apoc.anomaly.field.Held;
import dev.apoc.anomaly.marker.Markers;
import dev.apoc.anomaly.place.FloatingPiece;
import dev.apoc.anomaly.relic.RelicItems;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/**
 * apoc-anomaly (working name): anomalies ({@code field}), the markers that put them into buildings ({@code marker}), the
 * relics found there ({@code relic}), and what else those buildings are made of ({@code place}). It needs nothing but
 * NeoForge and the embedded apoc-lib and apoc-fx, and reaches the other apoc mods only through the lib's events and
 * service interfaces, never their classes. How to add an anomaly, a relic or a building of them is in {@code docs/anomaly-content.md}.
 */
@Mod(ApocAnomaly.MODID)
public final class ApocAnomaly {
    public static final String MODID = "apoc_anomaly";

    public ApocAnomaly(IEventBus modBus) {
        Anomalies.register(modBus);
        Held.register(modBus);
        Markers.register(modBus);
        RelicItems.register(modBus);
        FloatingPiece.register(modBus);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
