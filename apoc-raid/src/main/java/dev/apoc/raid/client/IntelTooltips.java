package dev.apoc.raid.client;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.sortie.Intel;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** A line on stamped intel: settled only by extracting, or void. */
@EventBusSubscriber(modid = ApocRaid.MODID, value = Dist.CLIENT)
public final class IntelTooltips {
    private IntelTooltips() {}

    @SubscribeEvent
    static void tooltip(ItemTooltipEvent event) {
        Intel.stamp(event.getItemStack()).ifPresent(stamp -> event.getToolTip().add(stamp.voided()
                ? Component.translatable("apoc_raid.intel.void").withStyle(ChatFormatting.DARK_GRAY)
                : Component.translatable("apoc_raid.intel.unsettled").withStyle(ChatFormatting.GOLD)));
    }
}
