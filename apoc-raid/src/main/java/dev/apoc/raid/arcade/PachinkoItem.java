package dev.apoc.raid.arcade;

import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
 * Pachinko parlor cabinet item: sneak + right-click places it (registering the placer as owner who plays for free while
 * visitors pay into their Wallet); normal right-click in hand opens free practice play.
 */
public final class PachinkoItem extends BlockItem {
    public PachinkoItem(PachinkoBlock block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player != null && player.isShiftKeyDown()) {
            if (!PlayerActionEvent.allowed(player, ArcadeLoot.PACHINKO_ACTION)) return InteractionResult.FAIL;
            return super.useOn(context);
        }
        if (player != null) {
            return openPractice(context.getLevel(), player);
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        InteractionResult res = openPractice(level, player);
        return res.consumesAction() ? InteractionResultHolder.sidedSuccess(stack, level.isClientSide) : InteractionResultHolder.pass(stack);
    }

    private InteractionResult openPractice(Level level, Player player) {
        if (!PlayerActionEvent.allowed(player, ArcadeLoot.PACHINKO_ACTION)) return InteractionResult.FAIL;
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            ArcadePayloads.openPachinkoPractice(serverPlayer);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.apoc_raid.pachinko_machine.desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("apoc_raid.arcade.pachinko.hint").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public String getDescriptionId() {
        return "item.apoc_raid.pachinko_machine";
    }
}
