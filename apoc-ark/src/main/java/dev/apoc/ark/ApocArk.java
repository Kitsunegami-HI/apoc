package dev.apoc.ark;

import net.minecraft.resources.ResourceLocation;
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

    public ApocArk(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, ArkConfig.SPEC);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
