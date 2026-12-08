package dev.apoc.ark;

import net.neoforged.fml.common.Mod;

/**
 * apoc-ark (working name). It needs nothing but NeoForge and the embedded apoc-lib, and reaches the other apoc mods only
 * through the lib's events and service interfaces, never their classes.
 */
@Mod(ApocArk.MODID)
public final class ApocArk {
    public static final String MODID = "apoc_ark";
}
