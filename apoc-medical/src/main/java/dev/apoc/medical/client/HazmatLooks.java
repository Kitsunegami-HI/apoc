package dev.apoc.medical.client;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.drug.MedicalItems;
import dev.apoc.medical.radiation.HazmatItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;

/** The hazmat suit's yellow, worn and as an item. */
@EventBusSubscriber(modid = ApocMedical.MODID, value = Dist.CLIENT)
public final class HazmatLooks {
    private HazmatLooks() {}

    private static Item[] pieces() {
        return MedicalItems.HAZMAT.stream().map(i -> (Item) i.get()).toArray(Item[]::new);
    }

    @SubscribeEvent
    static void worn(RegisterClientExtensionsEvent event) {
        event.registerItem(new IClientItemExtensions() {
            @Override
            public int getDefaultDyeColor(ItemStack stack) {
                return HazmatItem.YELLOW;
            }
        }, pieces());
    }

    @SubscribeEvent
    static void held(RegisterColorHandlersEvent.Item event) {
        event.register((stack, layer) -> layer == 0 ? HazmatItem.YELLOW : -1, pieces());
    }
}
