package dev.apoc.instance;

import dev.apoc.instance.world.PlotGenerator;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

/**
 * apoc-instance: dungeons and other places too big or too short-lived for the world itself. Each is a building and a data
 * file ({@link InstanceKind}, docs/instance-content.md); it is put up on a plot of a dimension of its own when it is
 * wanted, and struck out of the save when it is over ({@link Instances}). Depends only on NeoForge and the embedded
 * apoc-lib.
 */
@Mod(ApocInstance.MODID)
public final class ApocInstance {
    public static final String MODID = "apoc_instance";

    public ApocInstance(IEventBus modBus, ModContainer container) {
        PlotGenerator.register(modBus);
        Visits.register(modBus);
        container.registerConfig(ModConfig.Type.SERVER, InstanceConfig.SPEC);
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
