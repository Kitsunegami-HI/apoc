package dev.apoc.lib;

import net.neoforged.fml.common.Mod;

/**
 * apoc-lib: the events, service interfaces, shared tags and data formats the apoc mods talk through. It holds no
 * gameplay, items, state or mixins of its own, and is embedded (Jar-in-Jar) in each mod. What belongs here and what
 * never does: docs/design, the lib paragraph of the architecture section.
 */
@Mod(ApocLib.MODID)
public final class ApocLib {
    public static final String MODID = "apoc";
}
