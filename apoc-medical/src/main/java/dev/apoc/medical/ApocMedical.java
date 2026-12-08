package dev.apoc.medical;

import net.neoforged.fml.common.Mod;

/**
 * apoc-medical (working name). It needs nothing but NeoForge and the embedded apoc-lib, and reaches the other apoc mods only
 * through the lib's events and service interfaces, never their classes.
 */
@Mod(ApocMedical.MODID)
public final class ApocMedical {
    public static final String MODID = "apoc_medical";
}
