package dev.apoc.city;

import dev.apoc.city.lost.Fronts;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.KeepOff;
import dev.apoc.city.lost.TownProfile;
import dev.apoc.city.lost.Towns;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.TownQuery;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Ruined towns, made by The Lost Cities from this mod's streets and buildings, and what the other mods ask of them. */
@Mod(ApocCity.MODID)
public final class ApocCity {
    public static final String MODID = "apoc_city";

    public ApocCity(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, CityConfig.SPEC);
        Hook.start();
        TownProfile.register();
        ApocServices.provide(TownQuery.KEY, new Towns(), MODID);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ApocCity::onLevelLoad);
        NeoForge.EVENT_BUS.addListener(ApocCity::onLevelUnload);
        NeoForge.EVENT_BUS.addListener(Fronts::turn);
    }

    /** Before the level's spawn is looked for, which is the first that is generated of it. */
    private static void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Towns.loaded(level);
        KeepOff.loaded(level);
        TownProfile.choose(level);
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) Towns.unloaded(level);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
