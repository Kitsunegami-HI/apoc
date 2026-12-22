package dev.apoc.anomaly.relic;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

/**
 * A relic. What it does is data ({@link Relic}), not here; how it looks is the client's ({@code client.RelicLooks}). Its
 * tooltip has the lines {@code <its key>.tip.1}, {@code .2} and so on, as many as there are.
 */
public class RelicItem extends Item {
    public RelicItem(Properties properties) {
        super(properties.stacksTo(1).fireResistant());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        for (int i = 1; Language.getInstance().has(getDescriptionId() + ".tip." + i); i++) {
            lines.add(Component.translatable(getDescriptionId() + ".tip." + i).withStyle(ChatFormatting.GRAY));
        }
    }
}
