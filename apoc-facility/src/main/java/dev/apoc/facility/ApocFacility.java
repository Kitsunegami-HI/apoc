package dev.apoc.facility;

import dev.apoc.facility.coastal.CoastalBlocks;
import dev.apoc.facility.commercial.CommercialBlocks;
import dev.apoc.facility.crossing.Crossings;
import dev.apoc.facility.gas.GasProtection;
import dev.apoc.facility.interior.InteriorBlocks;
import dev.apoc.facility.jam.Jams;
import dev.apoc.facility.land.LandBlocks;
import dev.apoc.facility.light.FacilityLights;
import dev.apoc.facility.manor.ManorBlocks;
import dev.apoc.facility.medical.MedicalBlocks;
import dev.apoc.facility.military.CeilingRailNetwork;
import dev.apoc.facility.military.MilitaryBlocks;
import dev.apoc.facility.radiation.FlareSounds;
import dev.apoc.facility.radiation.RadiationSources;
import dev.apoc.facility.reactor.ReactorSounds;
import dev.apoc.facility.safehouse.Safehouses;
import dev.apoc.facility.sea.SeaBlocks;
import dev.apoc.facility.stop.StopBlocks;
import dev.apoc.facility.site.SiteKeys;
import dev.apoc.facility.spring.Springs;
import dev.apoc.facility.town.TownBlocks;
import dev.apoc.facility.weapon.FixedWeapons;
import dev.apoc.facility.weapon.Gunners;
import dev.apoc.facility.wild.BellBlock;
import dev.apoc.facility.wild.WildBlocks;
import dev.apoc.facility.worldgen.FacilityProcessors;
import dev.apoc.facility.worldgen.LevelGroundStructure;
import dev.apoc.facility.worldgen.SunkPoolElement;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.DoorJams;
import dev.apoc.lib.service.FixedWeaponQuery;
import dev.apoc.lib.service.LockQuery;
import dev.apoc.lib.service.RadiationQuery;
import dev.apoc.lib.service.SafehouseQuery;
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
        ApocServices.provide(DoorJams.KEY, Jams.INSTANCE, MODID);
        ApocServices.provide(SafehouseQuery.KEY, Safehouses.QUERY, MODID);
        ApocServices.provide(LockQuery.KEY, SiteKeys::categoriesRound, MODID);
        ApocServices.provide(RadiationQuery.KEY, RadiationSources.QUERY, MODID);
        ApocServices.provide(FixedWeaponQuery.KEY, Gunners.QUERY, MODID);
        FacilityItems.register(modBus);
        FacilityBlocks.register(modBus);
        MilitaryBlocks.register(modBus);
        MedicalBlocks.register(modBus);
        CommercialBlocks.register(modBus);
        CoastalBlocks.register(modBus);
        TownBlocks.TOWN.register(modBus);
        LandBlocks.LAND.register(modBus);
        WildBlocks.WILD.register(modBus);
        InteriorBlocks.INTERIOR.register(modBus);
        ManorBlocks.MANOR.register(modBus);
        SeaBlocks.SEA.register(modBus);
        StopBlocks.STOP.register(modBus);
        FacilityLights.register(modBus);
        Crossings.register(modBus);
        Springs.register(modBus);
        FlareSounds.register(modBus);
        ReactorSounds.register(modBus);
        BellBlock.register(modBus);
        FixedWeapons.register(modBus);
        FacilityCreativeTabs.register(modBus);
        FacilityProcessors.register(modBus);
        LevelGroundStructure.register(modBus);
        SunkPoolElement.register(modBus);
        SiteKeys.register(modBus);
        GasProtection.register(modBus);
        CeilingRailNetwork.register();
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
