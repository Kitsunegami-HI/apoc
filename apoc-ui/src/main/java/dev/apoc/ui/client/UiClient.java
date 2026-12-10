package dev.apoc.ui.client;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.apoc.ui.ApocUi;
import dev.apoc.ui.SkinSpec;
import dev.apoc.ui.Skins;
import java.io.IOException;
import java.io.Reader;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import org.slf4j.Logger;

/**
 * The library's client hooks: reading the skins on each resource reload, the skin of the screen showing, and tooltips
 * on the skin's sprite.
 */
@EventBusSubscriber(modid = ApocUi.MODID, value = Dist.CLIENT)
public final class UiClient {
    private static final Logger LOG = LogUtils.getLogger();
    /** @deprecated each skin has a file: {@link Skins#styleFile}; this is the default skin's. */
    @Deprecated
    public static final ResourceLocation SKIN_FILE = Skins.styleFile(Skins.DEFAULT);

    static {
        UiSkin.screenSkin(() -> {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.screen instanceof UiHost host ? host.skin() : null;
        });
    }

    private UiClient() {}

    @SubscribeEvent
    static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new SkinLoader());
    }

    /**
     * Tooltips over an apoc-ui screen (items' too) are drawn on the skin's {@code tooltip} sprite instead of vanilla's
     * frame: vanilla still places them and draws their lines, with its own background made transparent. Early, so a mod
     * that restyles tooltips still has the last word.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void tooltipBackground(RenderTooltipEvent.Color event) {
        if (!(Minecraft.getInstance().screen instanceof UiHost)) return;
        // The text block's size, as vanilla works it out.
        int width = 0, height = event.getComponents().size() == 1 ? -2 : 0;
        for (ClientTooltipComponent c : event.getComponents()) {
            width = Math.max(width, c.getWidth(event.getFont()));
            height += c.getHeight();
        }
        GuiGraphics g = event.getGraphics();
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        UiDraw.sprite(g, UiSprites.TOOLTIP, event.getX() - 6, event.getY() - 5, width + 12, height + 10);
        g.pose().popPose();
        event.setBackground(0);
        event.setBorderStart(0);
        event.setBorderEnd(0);
    }

    /** What a reload found: each skin's style (every pack's json, each over the ones below) and the skin sprites. */
    record Found(Map<ResourceLocation, SkinSpec> styles, Set<ResourceLocation> sprites) {}

    /** Every skin's style json in every pack, bottom of the pack list first, each over the ones below; and every skin sprite. */
    static final class SkinLoader extends SimplePreparableReloadListener<Found> {
        @Override
        protected Found prepare(ResourceManager resources, ProfilerFiller profiler) {
            Map<ResourceLocation, SkinSpec> styles = new LinkedHashMap<>();
            for (Map.Entry<ResourceLocation, List<Resource>> file
                    : resources.listResourceStacks(Skins.STYLE_FOLDER, f -> f.getPath().endsWith(".json")).entrySet()) {
                Optional<ResourceLocation> id = Skins.ofStyleFile(file.getKey());
                if (id.isEmpty()) continue;
                SkinSpec skin = SkinSpec.EMPTY;
                for (Resource resource : file.getValue()) {
                    try (Reader reader = resource.openAsReader()) {
                        SkinSpec.Parsed parsed = SkinSpec.parse(JsonParser.parseReader(reader));
                        for (String problem : parsed.problems()) LOG.warn("apoc-ui skin {} in pack {}: {}", id.get(), resource.sourcePackId(), problem);
                        skin = parsed.spec().over(skin);
                    } catch (IOException | JsonParseException e) {
                        LOG.warn("apoc-ui skin {} in pack {} could not be read: {}", id.get(), resource.sourcePackId(), e.toString());
                    }
                }
                styles.put(id.get(), skin);
            }
            if (!styles.containsKey(Skins.DEFAULT)) LOG.warn("apoc-ui: no pack has the default skin's style {}", Skins.styleFile(Skins.DEFAULT));
            Set<ResourceLocation> sprites = new HashSet<>();
            for (ResourceLocation picture : resources.listResources(Skins.GUI_SPRITES + Skins.SPRITE_FOLDER, f -> f.getPath().endsWith(".png")).keySet()) {
                Skins.ofSpriteFile(picture).ifPresent(sprites::add);
            }
            return new Found(styles, sprites);
        }

        @Override
        protected void apply(Found found, ResourceManager resources, ProfilerFiller profiler) {
            UiSkin.load(found.styles(), found.sprites());
            LOG.debug("apoc-ui skins: {}", found.styles().keySet());
        }
    }
}
