package dev.apoc.raid;

import dev.apoc.raid.director.PlacedBlocks;
import dev.apoc.raid.gate.SpawnGate;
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
        SpawnGate.register(modBus);
        PlacedBlocks.register(modBus);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
