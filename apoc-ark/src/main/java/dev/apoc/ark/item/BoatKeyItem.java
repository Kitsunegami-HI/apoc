package dev.apoc.ark.item;

import dev.apoc.ark.boat.Boats;
import dev.apoc.ark.ship.ArkDimension;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * What the mechanic sells a cabin boat as: used by the water she is put on it, whole and with a full tank, as
 * {@code /apoc_ark boat place} does, and the key is gone with that. From then on she is whoever's sits at her helm.
 */
public final class BoatKeyItem extends Item {
    public BoatKeyItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer sp)) return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        // The ark's pools are no sea.
        if (ArkDimension.isArk(level) || Boats.ahead(sp.serverLevel(), sp.position(), sp.getYRot(), false).isEmpty()) {
            sp.displayClientMessage(Component.translatable("apoc_ark.boat.no_water"), true);
            return InteractionResultHolder.fail(stack);
        }
        stack.consume(1, sp);
        return InteractionResultHolder.success(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.apoc_ark.boat_key.desc").withStyle(ChatFormatting.GRAY));
    }
}
