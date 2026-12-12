package dev.apoc.map.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.apoc.map.ApocMap;
import dev.apoc.map.compat.distanthorizons.DhCompat;
import java.io.IOException;
import javax.annotation.Nullable;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.ShaderInstance;
import org.slf4j.Logger;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/**
 * The far view's programs (compiled with every resource reload): the ground as blocks, the silhouettes, and the
 * composite; and its optional interop: Iris's public API and Distant Horizons' API, each only when that mod is loaded.
 */
@EventBusSubscriber(modid = ApocMap.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FarSetup {
    static final boolean IRIS = ModList.get().isLoaded("iris");
    /**
     * Iris 1.8.x: the versions the shader-pack projection of DH's depth was read from and tested with (DhCompat). Any
     * other Iris may build it differently, so then the far view gives way wherever DH drew, under a pack.
     */
    static final boolean IRIS_TESTED = ModList.get().getModContainerById("iris")
            .map(c -> c.getModInfo().getVersion())
            .map(v -> v.getMajorVersion() == 1 && v.getMinorVersion() == 8)
            .orElse(false);
    private static final boolean DISTANT_HORIZONS_LOADED = ModList.get().isLoaded("distanthorizons");
    /** DH's API matched what this was built against and its listeners are bound. */
    private static volatile boolean distantHorizonsReady;
    @Nullable
    static ShaderInstance terrain, blocks, composite;

    private static final Logger LOG = LogUtils.getLogger();

    private FarSetup() {}

    @SubscribeEvent
    static void shaders(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocMap.id("far_terrain"), DefaultVertexFormat.POSITION_COLOR_NORMAL),
                s -> terrain = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocMap.id("far_blocks"), DefaultVertexFormat.POSITION_COLOR),
                s -> blocks = s);
        event.registerShader(new ShaderInstance(event.getResourceProvider(), ApocMap.id("far_composite"), DefaultVertexFormat.POSITION),
                s -> composite = s);
    }

    @SubscribeEvent
    static void clientSetup(FMLClientSetupEvent event) {
        if (DISTANT_HORIZONS_LOADED && IRIS && !IRIS_TESTED) {
            LOG.warn("apoc-map: Iris {} is not one the far view was tested with (1.8.x); under a shader pack it gives way wherever Distant Horizons drew",
                    ModList.get().getModContainerById("iris").map(c -> c.getModInfo().getVersion().toString()).orElse("?"));
        }
        if (DISTANT_HORIZONS_LOADED) {
            event.enqueueWork(() -> {
                // DhCompat itself may fail to link (a type its listeners or bind need is missing or changed), before its
                // own version check can run: catch that here too, so it neither fails mod loading nor vanishes unlogged.
                try {
                    distantHorizonsReady = DhCompat.init(FarTerrain::anythingShown, FarTerrain::afterDistantHorizons);
                } catch (LinkageError e) {
                    distantHorizonsReady = false;
                    LOG.warn("apoc-map: Distant Horizons' API could not be linked; the far view ignores Distant Horizons", e);
                }
            });
        }
    }

    /** Whether the far view works with Distant Horizons: loaded, its API one this was built for, and nothing failed since. */
    static boolean distantHorizons() {
        return distantHorizonsReady && DhCompat.usable();
    }
}
