package dev.apoc.raid.supply;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** One of the ark's supply flares: fired outside under open sky, it has a pod with its kit sent down ({@link Supplies#fireArkFlare}). */
public class SupplyFlareItem extends Item {
    private final ResourceLocation kit;

    public SupplyFlareItem(ResourceLocation kit, Properties properties) {
        super(properties);
        this.kit = kit;
    }

    /** The {@link SupplyKit} it calls for. */
    public ResourceLocation kit() {
        return kit;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.consume(stack);
        if (player instanceof ServerPlayer serverPlayer && Supplies.fireArkFlare(serverPlayer, kit)) {
            stack.consume(1, player);
            return InteractionResultHolder.consume(stack);
        }
        return InteractionResultHolder.fail(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.apoc_raid.supply_flare.tooltip").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(getDescriptionId() + ".tooltip").withStyle(ChatFormatting.GRAY));
    }
}
