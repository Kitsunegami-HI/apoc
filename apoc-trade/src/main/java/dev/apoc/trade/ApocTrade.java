package dev.apoc.trade;

import net.neoforged.fml.common.Mod;

/**
 * apoc-trade (working name). It needs nothing but NeoForge and the embedded apoc-lib, and reaches the other apoc mods only
 * through the lib's events and service interfaces, never their classes.
 */
@Mod(ApocTrade.MODID)
public final class ApocTrade {
    public static final String MODID = "apoc_trade";
}
