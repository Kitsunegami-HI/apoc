package dev.apoc.ark.client.ferry;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ferry.FerryHull;
import dev.apoc.ui.client.UiDraw;
import dev.apoc.ui.client.UiSkin;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** Under the crosshair, in a ferry's cabin: what the use key does there, on a free place of a bench or on the panel ({@link FerryHull#use}). */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: these are mod-bus events
@EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FerryHint {
    /** How far below the crosshair's middle the line starts, as apoc-raid's hint of what may be searched. */
    private static final int BELOW = 12;

    private FerryHint() {}

    @SubscribeEvent
    static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, ApocArk.id("ferry_hint"), FerryHint::render);
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || mc.player.isSpectator() || mc.screen != null) return;
        if (!(mc.hitResult instanceof EntityHitResult on) || !(on.getEntity() instanceof FerryHull piece)) return;
        Component use = piece.use();
        if (use == null) return;
        UiSkin skin = UiSkin.get();
        Component line = Component.translatable("apoc_ark.ferry.hint", mc.options.keyUse.getTranslatedKeyMessage(), use);
        UiDraw.text(g, line.getVisualOrderText(), (g.guiWidth() - UiDraw.font().width(line)) / 2, g.guiHeight() / 2 + BELOW, skin.colour(UiSkin.BODY));
    }
}
