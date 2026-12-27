package dev.apoc.gear.ordnance;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

/** BlockItem for {@link DeployableShieldBlock} carrying durability across placement and pickup. */
public final class DeployableShieldItem extends BlockItem {
    public DeployableShieldItem(Block block, Properties properties) {
        super(block, properties.stacksTo(1).durability(DeployableShieldBlock.MAX_DURABILITY));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = getDescriptionId() + ".desc";
        if (Language.getInstance().has(key)) {
            tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("apoc_gear.ordnance.sneak_retrieve").withStyle(ChatFormatting.DARK_GRAY));
    }
}
