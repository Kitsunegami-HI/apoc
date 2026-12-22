package dev.apoc.city;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

/** Ruined towns, made by The Lost Cities from this mod's streets and buildings, and what the other mods ask of them. */
@Mod(ApocCity.MODID)
public final class ApocCity {
    public static final String MODID = "apoc_city";

    public ApocCity(IEventBus modBus) {}

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
