package dev.apoc.ark.client.voyage;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.voyage.VoyagePlan;
import dev.apoc.ui.client.Rect;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * One line at the top of the screen aboard while a voyage is under way, in apoc-ui's plain style: the countdown to
 * setting off, how far there is still to go, how far the landing area there has been prepared while it holds, and that it
 * is about to moor.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: these are mod-bus events
@EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class VoyageHud {
    private static final int TOP = 4, PADDING = 6, HEIGHT = 15;

    private VoyageHud() {}

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, ApocArk.id("voyage"), VoyageHud::render);
    }

    /** What the line says now; null with nothing to say (no voyage, or not aboard). */
    public static @Nullable Component line(float partialTick) {
        VoyagePlan plan = VoyageClient.plan();
        if (plan == null || !VoyageClient.aboard()) return null;
        double now = VoyageClient.time(partialTick);
        return switch (plan.phase(now)) {
            case DEPARTING -> {
                long seconds = (long) Math.ceil((plan.departs() - now) / 20);
                yield Component.translatable("apoc_ark.voyage.hud.departing", String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60),
                        distance(plan.length()));
            }
            case FLYING -> Component.translatable("apoc_ark.voyage.hud.flying", distance(plan.remaining(now)));
            case HOLDING -> Component.translatable("apoc_ark.voyage.hud.holding", Math.max(0, VoyageClient.percent()));
            case ARRIVING, ARRIVED -> Component.translatable("apoc_ark.voyage.hud.arriving", distance(plan.remaining(now)));
        };
    }

    /** A distance in blocks, as metres or, from a kilometre on, kilometres to a tenth. */
    static Component distance(double blocks) {
        if (blocks < 1000) return Component.translatable("apoc_ark.voyage.hud.metres", Math.round(blocks));
        return Component.translatable("apoc_ark.voyage.hud.kilometres", String.format(Locale.ROOT, "%.1f", blocks / 1000));
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        Component line = line(delta.getGameTimeDeltaPartialTick(false));
        if (line == null) return;
        UiSkin skin = UiSkin.get();
        int width = UiDraw.font().width(line) + 2 * PADDING;
        Rect box = new Rect((g.guiWidth() - width) / 2, TOP, width, HEIGHT);
        UiDraw.inset(g, box);
        UiDraw.text(g, line.getVisualOrderText(), box.x() + PADDING, box.y() + (HEIGHT - 8) / 2 + 1, skin.colour(UiSkin.BODY));
    }
}
