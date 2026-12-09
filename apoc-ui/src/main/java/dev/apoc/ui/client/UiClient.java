package dev.apoc.ui.client;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import dev.apoc.ui.ApocUi;
import dev.apoc.ui.SkinSpec;
import java.io.IOException;
import java.io.Reader;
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

/** The library's client hooks: reading the skin on each resource reload, and tooltips on the skin's sprite. */
@EventBusSubscriber(modid = ApocUi.MODID, value = Dist.CLIENT)
public final class UiClient {
    private static final Logger LOG = LogUtils.getLogger();
    /** Where a skin's json is, in every resource pack. */
    public static final ResourceLocation SKIN_FILE = ApocUi.id("ui_style.json");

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

    /** Every pack's ui_style.json, bottom of the pack list first, each over the ones below. */
    static final class SkinLoader extends SimplePreparableReloadListener<SkinSpec> {
        @Override
        protected SkinSpec prepare(ResourceManager resources, ProfilerFiller profiler) {
            SkinSpec skin = SkinSpec.EMPTY;
            for (Resource resource : resources.getResourceStack(SKIN_FILE)) {
                try (Reader reader = resource.openAsReader()) {
                    SkinSpec.Parsed parsed = SkinSpec.parse(JsonParser.parseReader(reader));
                    for (String problem : parsed.problems()) LOG.warn("apoc-ui style in pack {}: {}", resource.sourcePackId(), problem);
                    skin = parsed.spec().over(skin);
                } catch (IOException | JsonParseException e) {
                    LOG.warn("apoc-ui style in pack {} could not be read: {}", resource.sourcePackId(), e.toString());
                }
            }
            return skin;
        }

        @Override
        protected void apply(SkinSpec skin, ResourceManager resources, ProfilerFiller profiler) {
            UiSkin.set(skin);
        }
    }
}
