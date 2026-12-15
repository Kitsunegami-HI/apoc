package dev.apoc.gear.ordnance;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

/** BlockItem for placeable tactical ordnance with localized tactical description and disarm hint. */
public final class OrdnanceBlockItem extends BlockItem {
    private final boolean retrievable;

    public OrdnanceBlockItem(Block block, Properties properties, boolean retrievable) {
        super(block, properties);
        this.retrievable = retrievable;
    }

    public String descriptionKey() {
        return Util.makeDescriptionId("item", BuiltInRegistries.ITEM.getKey(this)) + ".desc";
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = descriptionKey();
        if (Language.getInstance().has(key)) {
            tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
        if (retrievable) {
            tooltip.add(Component.translatable("apoc_gear.ordnance.sneak_retrieve").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
