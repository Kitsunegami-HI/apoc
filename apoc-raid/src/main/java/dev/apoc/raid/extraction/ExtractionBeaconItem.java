package dev.apoc.raid.extraction;

import dev.apoc.raid.RaidConfig;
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

/** An extraction beacon: used on a sortie, it is set down at one's feet ({@link ExtractionBeacons#light}). */
public class ExtractionBeaconItem extends Item {
    public ExtractionBeaconItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.consume(stack);
        if (player instanceof ServerPlayer serverPlayer && ExtractionBeacons.light(serverPlayer)) {
            stack.consume(1, player);
            return InteractionResultHolder.consume(stack);
        }
        return InteractionResultHolder.fail(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.apoc_raid.extraction_beacon.tooltip", RaidConfig.beaconSeconds(), Math.round(RaidConfig.beaconRadius())).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.apoc_raid.extraction_beacon.tooltip.stay").withStyle(ChatFormatting.GRAY));
    }
}
