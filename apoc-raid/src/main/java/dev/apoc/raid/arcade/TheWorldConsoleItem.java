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
 * "The World" 2009 PSP handheld console item: normal right-click boots the playable 2-block MyCraft pocket game;
 * sneak + right-click places the console on a table while preserving its pocket world save.
 */
public final class TheWorldConsoleItem extends BlockItem {
    public TheWorldConsoleItem(TheWorldConsoleBlock block, Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player != null && player.isShiftKeyDown()) {
            if (!PlayerActionEvent.allowed(player, ArcadeLoot.CONSOLE_ACTION)) return InteractionResult.FAIL;
            return super.useOn(context);
        }
        if (player != null) {
            return openInHand(context.getLevel(), player, context.getItemInHand());
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        InteractionResult res = openInHand(level, player, stack);
        return res.consumesAction() ? InteractionResultHolder.sidedSuccess(stack, level.isClientSide) : InteractionResultHolder.pass(stack);
    }

    private InteractionResult openInHand(Level level, Player player, ItemStack stack) {
        if (!PlayerActionEvent.allowed(player, ArcadeLoot.CONSOLE_ACTION)) return InteractionResult.FAIL;
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            PocketWorldData data = stack.get(ArcadeLoot.POCKET_WORLD.get());
            byte[] world = data != null ? data.bytes() : new PocketMcGame().pack();
            ArcadePayloads.openConsole(serverPlayer, Optional.empty(), world);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.apoc_raid.the_world_console.desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("apoc_raid.arcade.console.hint").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public String getDescriptionId() {
        return "item.apoc_raid.the_world_console";
    }
}
