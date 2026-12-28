package dev.apoc.raid;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.lib.service.DifficultyQuery;
import dev.apoc.lib.service.PickupQuery;
import dev.apoc.lib.service.SquadControl;
import dev.apoc.lib.service.SquadView;
import dev.apoc.raid.arcade.ArcadeLoot;
import dev.apoc.raid.collectible.Collectibles;
import dev.apoc.raid.collectible.MedicalCollectibles;
import dev.apoc.raid.collectible.NeuralyzerFlash;
import dev.apoc.raid.compat.GunMods;
import dev.apoc.raid.disaster.Disasters;
import dev.apoc.raid.extraction.Extractions;
import dev.apoc.raid.extraction.Pickups;
import dev.apoc.raid.food.RaidFoods;
import dev.apoc.raid.food.UnstoppableDrink;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.difficulty.PlayerDifficulty;
import dev.apoc.raid.difficulty.RaidDifficultyQuery;
import dev.apoc.lib.service.RegionQuery;
import dev.apoc.lib.service.SecureStorage;
import dev.apoc.raid.director.DirectorIndex;
import dev.apoc.raid.director.PlacedBlocks;
import dev.apoc.raid.director.SpawnMarkers;
import dev.apoc.raid.gate.SpawnGate;
import dev.apoc.raid.loot.Loot;
import dev.apoc.raid.loot.LootMaterials;
import dev.apoc.raid.loot.MedicalLoot;
import dev.apoc.raid.loot.MilitaryGoods;
import dev.apoc.raid.loot.world.SearchableBlocks;
import dev.apoc.raid.region.RegionType;
import dev.apoc.raid.nest.Nesting;
import dev.apoc.raid.region.RaidRegionQuery;
import dev.apoc.raid.renewal.Buildings;
import dev.apoc.raid.renewal.Renewals;
import dev.apoc.raid.search.SearchHints;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.secure.OpenSecureBox;
import dev.apoc.raid.secure.SecureBox;
import dev.apoc.raid.disaster.AshProtection;
import dev.apoc.raid.secure.SecureBoxMenu;
import dev.apoc.raid.secure.SecureBoxStorage;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.Sorties;
import dev.apoc.raid.squad.RaidSquadControl;
import dev.apoc.raid.squad.RaidSquadView;
import dev.apoc.raid.supply.Supplies;
import dev.apoc.raid.supply.PodAccess;
import dev.apoc.lib.service.SupplyPod;
import dev.apoc.raid.surge.Surges;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

/**
 * apoc-raid (working name). It needs nothing but NeoForge and the embedded apoc-lib, and reaches the other apoc mods only
 * through the lib's events and service interfaces, never their classes. Its game-event listeners register themselves
 * ({@code @EventBusSubscriber}).
 */
@Mod(ApocRaid.MODID)
public final class ApocRaid {
    public static final String MODID = "apoc_raid";

    public ApocRaid(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, RaidConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, RaidClientConfig.SPEC);
        GunMods.init();
        SpawnGate.register(modBus);
        SearchMenu.register(modBus);
        SearchHints.register(modBus);
        Loot.register(modBus);
        MilitaryGoods.register(modBus);
        LootMaterials.register(modBus);
        RaidFoods.register(modBus);
        UnstoppableDrink.register(modBus);
        MedicalLoot.register(modBus);
        MedicalCollectibles.load();
        Collectibles.register(modBus);
        ArcadeLoot.register(modBus);
        modBus.addListener(NeuralyzerFlash::register);
        SearchableBlocks.register(modBus);
        Sorties.register(modBus);
        PlayerDifficulty.register(modBus);
        Intel.register(modBus);
        Extractions.register(modBus);
        Corpses.register(modBus);
        SecureBox.register(modBus);
        SecureBoxMenu.register(modBus);
        modBus.addListener(OpenSecureBox::register);
        AshProtection.register(modBus);
        // ...shown on apoc-gear's inventory screen too (lib 1.17.0).
        ApocServices.provide(SecureStorage.KEY, SecureBoxStorage.INSTANCE, MODID);
        modBus.addListener(SortieSummary::register);
        ApocServices.provide(SquadView.KEY, RaidSquadView.INSTANCE, MODID);
        // A squad as a screen shows it, and what is done about it there (lib 1.25.0): the squad commands' rules.
        ApocServices.provide(SquadControl.KEY, RaidSquadControl.INSTANCE, MODID);
        ApocServices.provide(dev.apoc.lib.service.FieldSearch.KEY, new dev.apoc.raid.loot.world.FieldSearchAccess(), MODID);
        ApocServices.provide(SupplyPod.KEY, PodAccess.INSTANCE, MODID);
        RegionType.register(modBus);
        Surges.register(modBus);
        Disasters.register(modBus);
        DirectorIndex.register(modBus);
        SpawnMarkers.register(modBus);
        Supplies.register(modBus);
        Nesting.register(modBus);
        Renewals.register(modBus);
        // raid owns regions; the other mods ask through the lib.
        ApocServices.provide(RegionQuery.KEY, RaidRegionQuery.INSTANCE, MODID);
        // ...and the buildings the world was made with, whose time those regions tell (lib 1.47.0).
        ApocServices.provide(BuildingQuery.KEY, new Buildings(Buildings.RENEWED), MODID);
        // ...and players' own difficulty (#87, lib 1.2.0).
        ApocServices.provide(DifficultyQuery.KEY, RaidDifficultyQuery.INSTANCE, MODID);
        // ...and the pads pickups come to (lib 1.5.0).
        ApocServices.provide(PickupQuery.KEY, Pickups::pads, MODID);
        // ...and where players' corpses lie (lib 1.14.0).
        ApocServices.provide(CorpseQuery.KEY, Corpses.QUERY, MODID);
        PlacedBlocks.register(modBus);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
