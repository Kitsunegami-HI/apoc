package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * M57 remote clacker: triggers all loaded C2, C4, and Claymore charges placed by the user within 64 blocks.
 */
public final class M57DetonatorItem extends Item {
    public static final ResourceLocation ACTION_DETONATE = ApocGear.id("detonate_ordnance");
    public static final double RANGE = 64.0;

    public M57DetonatorItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
            if (!PlayerActionEvent.allowed(player, ACTION_DETONATE)) {
                return InteractionResultHolder.fail(stack);
            }
            detonateOwned(serverLevel, player);
            player.getCooldowns().addCooldown(this, 8);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    /** Fires all owned loaded charges within {@link #RANGE}; returns how many were triggered. */
    public static int detonateOwned(ServerLevel level, Player player) {
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.DISPENSER_DISPENSE, SoundSource.PLAYERS, 0.8F, 1.8F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.8F, 1.5F);

        double maxDistSq = RANGE * RANGE;
        int triggered = 0;
        var owner = player.getUUID();
        for (BlockPos pos : ActiveCharges.inLevel(owner, level)) {
            if (!level.isLoaded(pos) || pos.distToCenterSqr(player.position()) > maxDistSq) continue;
            var target = level.getBlockEntity(pos);
            if (target instanceof PlacedChargeBlockEntity charge && owner.equals(charge.owner())) {
                charge.arm(1);
                triggered++;
            } else if (target instanceof ClaymoreBlockEntity claymore && owner.equals(claymore.owner())) {
                claymore.triggerIn(1);
                triggered++;
            } else if (target instanceof SlamMineBlockEntity slam && owner.equals(slam.ownerInfo().uuid())) {
                slam.triggerIn(1);
                triggered++;
            }
        }
        return triggered;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = getDescriptionId() + ".desc";
        if (Language.getInstance().has(key)) {
            tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
    }
}
