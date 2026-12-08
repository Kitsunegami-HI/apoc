package dev.apoc.raid;

import net.neoforged.fml.common.Mod;

/**
 * apoc-raid (working name). It needs nothing but NeoForge and the embedded apoc-lib, and reaches the other apoc mods only
 * through the lib's events and service interfaces, never their classes.
 */
@Mod(ApocRaid.MODID)
public final class ApocRaid {
    public static final String MODID = "apoc_raid";
}
