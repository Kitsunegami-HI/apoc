package dev.apoc.map.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.apoc.map.ApocMap;
import dev.apoc.map.compat.distanthorizons.DhCompat;
import java.io.IOException;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * The far view's programs (compiled with every resource reload) and its optional interop: Iris's public API and Distant
 * Horizons' API, each only when that mod is loaded.
 */
@EventBusSubscriber(modid = ApocMap.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FarSetup {
    static final boolean IRIS = ModList.get().isLoaded("iris");
    static final boolean DISTANT_HORIZONS = ModList.get().isLoaded("distanthorizons");
    @Nullable
    static ShaderInstance terrain, composite;

    private FarSetup() {}

    @SubscribeEvent
    static void shaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocMap.id("far_terrain"), DefaultVertexFormat.POSITION_COLOR_NORMAL),
                s -> terrain = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocMap.id("far_composite"), DefaultVertexFormat.POSITION),
                s -> composite = s);
    }

    @SubscribeEvent
    static void clientSetup(FMLClientSetupEvent event) {
        if (DISTANT_HORIZONS) event.enqueueWork(() -> DhCompat.init(FarTerrain::afterDistantHorizons));
    }
}
