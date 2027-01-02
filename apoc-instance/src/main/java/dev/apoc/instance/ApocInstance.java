package dev.apoc.instance;

import dev.apoc.instance.blueprint.Drawing;
import dev.apoc.instance.line.TramStops;
import dev.apoc.instance.story.Acts;
import dev.apoc.instance.story.Looks;
import dev.apoc.instance.world.PlotGenerator;
import dev.apoc.instance.world.Shallows;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.FerryDestinations;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * apoc-instance: dungeons and other places too big or too short-lived for the world itself. Each is a building and a data
 * file ({@link InstanceKind}, docs/instance-content.md); it is put up on a plot of a dimension of its own when it is
 * wanted, and struck out of the save when it is over ({@link Instances}). One goes in by apoc-ark's ferry ({@link FerryDesk}).
 * What happens in one, if anything is to, is a data file too ({@link dev.apoc.instance.story.Story}).
 * Depends only on NeoForge and the embedded libraries.
 */
@Mod(ApocInstance.MODID)
public final class ApocInstance {
    public static final String MODID = "apoc_instance";

    public ApocInstance(IEventBus modBus, ModContainer container) {
        PlotGenerator.register(modBus);
        Visits.register(modBus);
        DeployPoints.register(modBus);
        TramStops.register(modBus);
        Shallows.register(modBus);
        Acts.register(modBus);
        Looks.register(modBus);
        FerryDestinations.add(new FerryDesk());
        BuildingQuery.add(new Buildings());
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(Drawing::fillTables));
        container.registerConfig(ModConfig.Type.SERVER, InstanceConfig.SPEC);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
