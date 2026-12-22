package dev.apoc.medical.client;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.net.ClientBody;
import dev.apoc.medical.radiation.Geiger;
import dev.apoc.medical.radiation.GeigerCounterItem;
import java.util.Locale;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** What a Geiger counter shows: its needle, on the item wherever it is seen, and under the crosshair, in one's hand, the reading. */
public final class GeigerDial {
    /** From how much a second on the needle is in the middle of its dial, and in the red. */
    static final float MID = 0.5f, HIGH = 3;

    private GeigerDial() {}

    /** On the mod bus, client only. */
    public static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, ApocMedical.id("geiger_reading"), GeigerDial::reading);
    }

    /** On the mod bus, client only. */
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(MedicalItems.GEIGER_COUNTER.get(), ApocMedical.id("geiger"),
                (stack, level, who, seed) -> needle(GeigerCounterItem.on(stack), who == null ? 0 : Geiger.reading(who))));
    }

    /** Which of its looks the item has (tools/art, drugs.py: GEIGER_LOOKS). */
    static float needle(boolean on, float reading) {
        if (!on) return 0;
        return reading <= 0 ? 0.2f : reading < MID ? 0.4f : reading < HIGH ? 0.6f : 0.8f;
    }

    static int color(float reading) {
        return reading <= 0 ? 0xFFA0A0A0 : reading < MID ? 0xFFE0C040 : reading < HIGH ? 0xFFE08030 : 0xFFE03030;
    }

    static String number(float reading) {
        return String.format(Locale.ROOT, reading < 10 ? "%.2f" : "%.1f", reading);
    }

    private static void reading(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui || !inHand(player)) return;
        // Down, it is what is said of that which is there.
        if (ClientBody.get() != null && ClientBody.get().down().downed()) return;
        float reading = Geiger.reading(player);
        g.drawCenteredString(mc.font, Component.translatable("apoc_medical.hud.geiger", number(reading)), g.guiWidth() / 2, g.guiHeight() / 2 + 16, color(reading));
    }

    private static boolean inHand(LivingEntity who) {
        return GeigerCounterItem.on(who.getMainHandItem()) || GeigerCounterItem.on(who.getOffhandItem());
    }
}
