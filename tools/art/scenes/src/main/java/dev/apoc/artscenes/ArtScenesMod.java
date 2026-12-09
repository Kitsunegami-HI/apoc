package dev.apoc.artscenes;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Development only: photographs apoc's art samples in a client (tools/art/README.md). Never built into anything players
 * get. It registers stand-in items for the trade icons, since apoc-trade's screens show vanilla items today; everything
 * else it shows is the real mods (jars in run/mods) wearing the sample resource packs.
 */
@Mod(ArtScenesMod.MODID)
public final class ArtScenesMod {
    public static final String MODID = "apoc_art_scenes";
    static final String[] TRADE_ICONS = {"balance", "sell", "info", "unavailable", "restock", "previous", "next", "missing",
            "filler", "point"};
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);

    static {
        for (String name : TRADE_ICONS) ITEMS.registerSimpleItem("trade_" + name);
    }

    public ArtScenesMod(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
