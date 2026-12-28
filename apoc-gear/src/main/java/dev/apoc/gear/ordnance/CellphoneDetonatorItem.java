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

/** Keypad burner cellphone: dials all owned {@link IedChargeBlock}s within 128 blocks to ring and detonate. */
public final class CellphoneDetonatorItem extends Item {
    public static final ResourceLocation ACTION_DIAL = ApocGear.id("dial_ied");
    public static final double RANGE = 128.0;

    public CellphoneDetonatorItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
            if (!PlayerActionEvent.allowed(player, ACTION_DIAL)) {
                return InteractionResultHolder.fail(stack);
            }
            dialOwned(serverLevel, player);
            player.getCooldowns().addCooldown(this, 20);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    public static int dialOwned(ServerLevel level, Player player) {
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 0.7F, 1.55F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 0.7F, 2.0F);

        double maxDistSq = RANGE * RANGE;
        int dialed = 0;
        for (BlockPos pos : ActiveCharges.inLevel(player.getUUID(), level.dimension())) {
            if (!level.isLoaded(pos) || pos.distToCenterSqr(player.position()) > maxDistSq) continue;
            if (level.getBlockEntity(pos) instanceof IedChargeBlockEntity ied && !ied.isTriggered()
                    && player.getUUID().equals(ied.ownerInfo().uuid())) {
                ied.triggerIn(IedChargeBlockEntity.RINGTONE_TICKS);
                dialed++;
            }
        }
        return dialed;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = getDescriptionId() + ".desc";
        if (Language.getInstance().has(key)) {
            tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
    }
}
