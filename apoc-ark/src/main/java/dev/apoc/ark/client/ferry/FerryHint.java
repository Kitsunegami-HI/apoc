package dev.apoc.ark.client.ferry;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.boat.BoatAim;
import dev.apoc.ark.boat.BoatSeat;
import dev.apoc.ark.boat.BoatShape;
import dev.apoc.ark.boat.CabinBoat;
import dev.apoc.ark.ferry.FerryHull;
import dev.apoc.ark.tram.TramSeat;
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

/** Under the crosshair, in a ferry's cabin and on a boat: what the use key does there, on a free place of a bench, the panel ({@link FerryHull#use}), a door or a switch ({@link BoatAim}). */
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
        if (!(mc.hitResult instanceof EntityHitResult on)) return;
        Component use = switch (on.getEntity()) {
            case FerryHull piece -> piece.use();
            case BoatSeat seat -> seat.use(mc.player);
            case TramSeat seat -> seat.use();
            case CabinBoat boat when BoatAim.of(on) instanceof BoatShape.Aim aim -> boat.use(aim.fixture());
            default -> null;
        };
        if (use == null) return;
        UiSkin skin = UiSkin.get();
        Component line = Component.translatable("apoc_ark.ferry.hint", mc.options.keyUse.getTranslatedKeyMessage(), use);
        UiDraw.text(g, line.getVisualOrderText(), (g.guiWidth() - UiDraw.font().width(line)) / 2, g.guiHeight() / 2 + BELOW, skin.colour(UiSkin.BODY));
    }
}
