package dev.apoc.city;

import dev.apoc.city.dressing.TownBanks;
import dev.apoc.city.dressing.TownDressing;
import dev.apoc.city.lost.Hook;
import dev.apoc.city.lost.KeepOff;
import dev.apoc.city.lost.TownProfile;
import dev.apoc.city.lost.Towns;
import dev.apoc.city.town.Houses;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.TownQuery;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Ruined towns, made by The Lost Cities from this mod's streets and buildings, and what the other mods ask of them. */
@Mod(ApocCity.MODID)
public final class ApocCity {
    public static final String MODID = "apoc_city";

    private static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, MODID);
    public static final DeferredHolder<Feature<?>, TownDressing> TOWN_DRESSING = FEATURES.register("town_dressing", TownDressing::new);
    public static final DeferredHolder<Feature<?>, TownBanks> TOWN_BANKS = FEATURES.register("town_banks", TownBanks::new);

    public ApocCity(IEventBus modBus, ModContainer container) {
        FEATURES.register(modBus);
        Houses.register(modBus);
        container.registerConfig(ModConfig.Type.SERVER, CityConfig.SPEC);
        Hook.start();
        TownProfile.register();
        ApocServices.provide(TownQuery.KEY, new Towns(), MODID);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ApocCity::onLevelLoad);
        NeoForge.EVENT_BUS.addListener(ApocCity::onLevelUnload);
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
