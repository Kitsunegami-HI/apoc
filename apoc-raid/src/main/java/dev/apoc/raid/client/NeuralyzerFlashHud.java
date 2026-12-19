package dev.apoc.raid.client;

import dev.apoc.raid.ApocRaid;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Renders a brief fading white fullscreen flash when hit by a Neuralyzer Flash Pen. */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class NeuralyzerFlashHud {
    private static int ticksLeft;
    private static int maxTicks = 12;

    private NeuralyzerFlashHud() {}

    public static void trigger(int durationTicks) {
        maxTicks = Math.max(1, durationTicks);
        ticksLeft = maxTicks;
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        if (ticksLeft > 0) ticksLeft--;
    }

    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        if (ticksLeft <= 0 || Minecraft.getInstance().player == null) return;
        float ratio = Math.max(0f, Math.min(1f, (ticksLeft - deltaTracker.getGameTimeDeltaPartialTick(false)) / (float) maxTicks));
        int alpha = Math.min(255, Math.round(ratio * ratio * 235f));
        if (alpha <= 2) return;
        int color = (alpha << 24) | 0xFFFFFF;
        graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), color);
    }
}
