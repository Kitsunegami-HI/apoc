package dev.apoc.ark;

import dev.apoc.ark.battery.Machinery;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.block.Furniture;
import dev.apoc.ark.block.ArkStyleBlocks;
import dev.apoc.ark.boat.BoatBoarding;
import dev.apoc.ark.boat.Boats;
import dev.apoc.ark.cabin.Cabins;
import dev.apoc.ark.cabin.WorkshopMenu;
import dev.apoc.ark.ferry.Ferries;
import dev.apoc.ark.ferry.CraftCabins;
import dev.apoc.ark.ferry.Homecoming;
import dev.apoc.ark.item.ArkItems;
import dev.apoc.ark.moving.MovingJobs;
import dev.apoc.ark.raid.ArkRaids;
import dev.apoc.ark.ship.ArkQueryImpl;
import dev.apoc.ark.ship.ArkRespawns;
import dev.apoc.ark.voyage.Fuel;
import dev.apoc.ark.warehouse.StorageMenu;
import dev.apoc.ark.warehouse.Warehouse;
import dev.apoc.ark.tram.Tram;
import dev.apoc.ark.tram.TramLine;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.MovingStructures;
import dev.apoc.lib.service.CraftCabin;
import dev.apoc.lib.service.PickupCraft;
import dev.apoc.lib.service.Trams;
import dev.apoc.lib.service.WalkableBoats;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

/**
 * apoc-ark (working name). It needs nothing but NeoForge and the embedded apoc-lib, and reaches the other apoc mods only
 * through the lib's events and service interfaces, never their classes.
 */
@Mod(ApocArk.MODID)
public final class ApocArk {
    public static final String MODID = "apoc_ark";

    public ApocArk(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, ArkConfig.SPEC);
        ArkBlocks.register(modBus);
        Furniture.register(modBus);
        Machinery.register(modBus);
        ArkStyleBlocks.register(modBus);
        ArkItems.register(modBus);
        Ferries.register(modBus);
        Homecoming.register(modBus);
        Boats.register(modBus);
        TramLine.register(modBus);
        ArkRaids.register(modBus);
        ArkRespawns.register(modBus);
        Warehouse.register(modBus);
        Cabins.register(modBus);
        WorkshopMenu.register(modBus);
        StorageMenu.register(modBus);
        modBus.addListener(Fuel::register);
        ApocServices.provide(ArkQuery.KEY, new ArkQueryImpl(), MODID);
        ApocServices.provide(MovingStructures.KEY, MovingJobs::standing, MODID);
        ApocServices.provide(PickupCraft.KEY, Ferries::aboard, MODID);
        ApocServices.provide(CraftCabin.KEY, new CraftCabins(), MODID);
        ApocServices.provide(WalkableBoats.KEY, new BoatBoarding(), MODID);
        ApocServices.provide(Trams.KEY, (level, track, trip) -> Tram.send(level, track, trip, false).map(tram -> tram), MODID);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
