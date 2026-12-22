package dev.apoc.medical.radiation;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * The Geiger counter: the use key switches it on and off. On, it clicks wherever on somebody it is, the backpack too, the
 * faster the more radiation there is where they are, and not at all where there is none ({@link Geiger}); in hand it
 * shows how much. Not used up.
 */
public final class GeigerCounterItem extends Item {
    public GeigerCounterItem(Properties properties) {
        super(properties);
    }

    public static boolean on(ItemStack stack) {
        return stack.getItem() instanceof GeigerCounterItem && stack.getOrDefault(Geiger.ON.get(), false);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        boolean on = !on(stack);
        level.playSound(player, player.getX(), player.getY() + 1, player.getZ(), (on ? Geiger.SWITCH_ON : Geiger.SWITCH_OFF).get(), SoundSource.PLAYERS, 0.8f, 1);
        if (!level.isClientSide) {
            if (on) stack.set(Geiger.ON.get(), true);
            else stack.remove(Geiger.ON.get());
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Switched, it is the same one still: the hand does not take it up again. */
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack old, ItemStack stack, boolean slotChanged) {
        return slotChanged || !stack.is(old.getItem());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(getDescriptionId() + (on(stack) ? ".on" : ".off")).withStyle(on(stack) ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
    }
}
