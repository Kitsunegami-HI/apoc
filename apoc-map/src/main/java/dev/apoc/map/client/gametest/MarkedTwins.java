package dev.apoc.map.client.gametest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.apoc.map.ApocMap;
import dev.apoc.map.client.FarTerrain;
import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.slf4j.Logger;

/**
 * Development only (not in the jar): tinted twins of another mod's scene pictures, so they show where the survey ends
 * without a second run. With the environment variable {@code APOC_MAP_MARKED_TWINS} set to a folder under
 * {@code screenshots} and the starts of picture names ({@code voyage_flight:05,09}), each new picture there whose name
 * starts so gets a twin a frame later, the estimated ground tinted ({@link FarTerrain#markEstimated}), saved beside it
 * as {@code <name>-marked.png}. A scene moves its camera on ticks, so the twin is taken from the same place.
 */
@EventBusSubscriber(modid = ApocMap.MODID, value = Dist.CLIENT)
final class MarkedTwins {
    private static final Logger LOG = LogUtils.getLogger();
    @Nullable
    private static final String SPEC = System.getenv("APOC_MAP_MARKED_TWINS");
    private static final Set<String> twinned = new HashSet<>();
    /** Pictures older than the game's start are from earlier runs. */
    private static final long STARTED = System.currentTimeMillis();
    private static long seen;
    @Nullable
    private static String pending;

    private MarkedTwins() {}

    @SubscribeEvent
    static void frame(RenderFrameEvent.Post event) {
        if (SPEC == null) return;
        Minecraft mc = Minecraft.getInstance();
        String[] spec = SPEC.split(":", 2);
        File dir = mc.gameDirectory.toPath().resolve("screenshots").resolve(spec[0]).toFile();
        if (pending != null) {
            // This frame was drawn tinted.
            try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                image.writeToFile(new File(dir, pending + "-marked.png"));
                LOG.info("apoc-map: a tinted twin of {}", pending);
            } catch (IOException e) {
                LOG.error("apoc-map: could not save the tinted twin of {}", pending, e);
            }
            FarTerrain.markEstimated(false);
            pending = null;
            return;
        }
        long modified = dir.lastModified();
        if (modified == seen) return;
        seen = modified;
        List<String> starts = spec.length < 2 ? List.of("") : List.of(spec[1].split(","));
        File[] pictures = dir.listFiles((d, name) -> name.endsWith(".png") && !name.endsWith("-marked.png"));
        if (pictures == null) return;
        for (File picture : pictures) {
            String name = picture.getName().substring(0, picture.getName().length() - 4);
            if (picture.lastModified() < STARTED || twinned.contains(name) || starts.stream().noneMatch(name::startsWith)) continue;
            twinned.add(name);
            pending = name;
            FarTerrain.markEstimated(true);
            return;
        }
    }
}
