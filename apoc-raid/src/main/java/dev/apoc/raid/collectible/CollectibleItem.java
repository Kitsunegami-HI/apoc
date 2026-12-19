package dev.apoc.raid.collectible;

import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * Collectible item: right-click anywhere to fidget/play in hand; sneak + right-click on a block to place as a 3D
 * display piece (prevents accidental placement while fidgeting during a raid).
 */
public class CollectibleItem extends BlockItem {
    private final CollectibleSpec spec;

    public CollectibleItem(CollectibleBlock block, Properties properties) {
        super(block, properties);
        this.spec = block.spec();
    }

    public CollectibleSpec spec() {
        return spec;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player != null && player.isShiftKeyDown()) {
            if (!PlayerActionEvent.allowed(player, Collectibles.PLACE_ACTION)) return InteractionResult.FAIL;
            return super.useOn(context);
        }
        if (player != null) {
            return fidget(context.getLevel(), player);
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        InteractionResult result = fidget(level, player);
        return result.consumesAction() ? InteractionResultHolder.sidedSuccess(stack, level.isClientSide) : InteractionResultHolder.pass(stack);
    }

    private InteractionResult fidget(Level level, Player player) {
        if (player.getCooldowns().isOnCooldown(this)) return InteractionResult.PASS;
        if (!PlayerActionEvent.allowed(player, Collectibles.PLAY_ACTION)) return InteractionResult.FAIL;
        player.getCooldowns().addCooldown(this, spec.cooldownTicks());
        if (level instanceof ServerLevel serverLevel) {
            spec.trigger(serverLevel, player.getEyePosition(), player, false);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.apoc_raid." + spec.id() + ".desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("apoc_raid.collectible.hint").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public String getDescriptionId() {
        return "item.apoc_raid." + spec.id();
    }
}
