package dev.apoc.facility.security;

import dev.apoc.facility.FacilityItems;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Reusable electronic magnetic keycard swiped at a {@link KeycardReaderBlock}; never consumed on use. */
public class FacilityKeycardItem extends Item {
    private final AccessCredential defaultCredential;

    public FacilityKeycardItem(Properties properties, AccessCredential defaultCredential) {
        super(properties);
        this.defaultCredential = defaultCredential;
    }

    public AccessCredential defaultCredential() {
        return defaultCredential;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("apoc_facility.tooltip.keycard_reusable"));
        FacilityItems.appendCredentialTooltip(stack, tooltip);
    }
}
