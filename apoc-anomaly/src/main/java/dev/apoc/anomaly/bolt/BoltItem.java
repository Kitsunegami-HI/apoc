package dev.apoc.anomaly.bolt;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** 螺栓: thrown to see what is there. An anomaly feels it as it does anybody; from bare ground it can be picked up again. */
public class BoltItem extends Item {
    private static final int BETWEEN = 8;

    public BoltItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".tip.1").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.4f, 0.7f);
        player.getCooldowns().addCooldown(this, BETWEEN);
        if (!level.isClientSide) {
            ThrownBolt bolt = new ThrownBolt(level, player);
            bolt.setItem(stack);
            bolt.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, 1.1f, 0.5f);
            level.addFreshEntity(bolt);
        }
        player.awardStat(Stats.ITEM_USED.get(this));
        stack.consume(1, player);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
