package dev.apoc.lib;

import dev.apoc.lib.attach.ApocAttachments;
import dev.apoc.lib.body.Severing;
import dev.apoc.lib.data.ApocRegistries;
import dev.apoc.lib.hook.FunctionHooks;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

/**
 * apoc-lib: the events, service interfaces, shared tags and data formats the apoc mods talk through. It holds no
 * gameplay, items, state or mixins of its own, and is embedded (Jar-in-Jar) in each mod. What belongs here and what
 * never does: docs/design, the lib paragraph of the architecture section.
 *
 * <p>Until the contracts freeze (M1) the lib is 0.x: names and fields may still change. From 1.0.0 on, one major
 * version only adds.
 */
@Mod(ApocLib.MODID)
public final class ApocLib {
    public static final String MODID = "apoc";

    public ApocLib(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, ApocConfig.SPEC);
        ApocRegistries.register(modBus);
        ApocAttachments.register(modBus);
        Severing.register(modBus);
        FunctionHooks.register();
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
