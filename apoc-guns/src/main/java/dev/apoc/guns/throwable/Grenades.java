package dev.apoc.guns.throwable;

import dev.apoc.guns.ApocGuns;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The grenades that were here are apoc-gear's ordnance now (design doc, apoc-gear: tactical ordnance): one saved in a
 * world comes back as gear's own (as air without gear). The thrown ones in flight are not kept.
 */
public final class Grenades {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ApocGuns.MODID);

    private Grenades() {}

    public static void register(IEventBus modBus) {
        ITEMS.addAlias(ApocGuns.id("frag_grenade"), ResourceLocation.fromNamespaceAndPath("apoc_gear", "m67_grenade"));
        ITEMS.addAlias(ApocGuns.id("flashbang"), ResourceLocation.fromNamespaceAndPath("apoc_gear", "m84_flashbang"));
        ITEMS.register(modBus);
    }
}
