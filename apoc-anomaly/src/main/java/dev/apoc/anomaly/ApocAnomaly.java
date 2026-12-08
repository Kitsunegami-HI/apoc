package dev.apoc.anomaly;

import net.neoforged.fml.common.Mod;

/**
 * apoc-anomaly (working name). It needs nothing but NeoForge and the embedded apoc-lib, and reaches the other apoc mods only
 * through the lib's events and service interfaces, never their classes.
 */
@Mod(ApocAnomaly.MODID)
public final class ApocAnomaly {
    public static final String MODID = "apoc_anomaly";
}
