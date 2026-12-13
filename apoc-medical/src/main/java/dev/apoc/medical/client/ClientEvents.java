package dev.apoc.medical.client;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.drug.DrugSync;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.net.ClientBody;
import dev.apoc.medical.temperature.Temperature;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** Client-only housekeeping. */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    private ClientEvents() {}

    /** The body state and the drugs belong to the world just left. */
    @SubscribeEvent
    static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientBody.clear();
        DrugSync.clearClient();
    }

    /** How much warmer a piece of clothing keeps its wearer where it is worn ({@link Temperature#warmth}). */
    @SubscribeEvent
    static void tooltip(ItemTooltipEvent event) {
        if (event.getEntity() == null) return;
        EquipmentSlot slot = event.getEntity().getEquipmentSlotForItem(event.getItemStack());
        if (!slot.isArmor()) return;
        float warmth = Temperature.warmth(event.getItemStack(), slot);
        if (warmth > 0) event.getToolTip().add(Component.translatable("apoc_medical.warmth", Math.round(warmth)).withStyle(ChatFormatting.GRAY));
    }

    @SubscribeEvent
    static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(MedicalItems.SURGERY_BED_SEAT.get(), NoopRenderer::new);
    }
}
