package dev.apoc.facility;

import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.security.SurgeRelockTracker;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

/**
 * apoc-facility: modular military and facility structures, double-layer indestructible restricted zones, and dual-track
 * physical-key / electronic-keycard access control. Depends only on NeoForge and the embedded apoc-lib.
 */
@Mod(ApocFacility.MODID)
public final class ApocFacility {
    public static final String MODID = "apoc_facility";

    public ApocFacility(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, FacilityConfig.SPEC);
        FacilityItems.register(modBus);
        FacilityBlocks.register(modBus);
        MilitaryBlocks.register(modBus);
        FacilityCreativeTabs.register(modBus);
        SurgeRelockTracker.register();
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
