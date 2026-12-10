package dev.apoc.facility.security;

import dev.apoc.facility.FacilityItems;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/** Physical facility key with finite durability: loses 1 durability each time it unlocks a mechanical security door. */
public class FacilityKeyItem extends Item {
    private final AccessCredential defaultCredential;

    public FacilityKeyItem(Properties properties, AccessCredential defaultCredential) {
        super(properties);
        this.defaultCredential = defaultCredential;
    }

    public AccessCredential defaultCredential() {
        return defaultCredential;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        int remaining = Math.max(0, stack.getMaxDamage() - stack.getDamageValue());
        tooltip.add(Component.translatable("apoc_facility.tooltip.key_uses", remaining, stack.getMaxDamage()));
        FacilityItems.appendCredentialTooltip(stack, tooltip);
    }
}
