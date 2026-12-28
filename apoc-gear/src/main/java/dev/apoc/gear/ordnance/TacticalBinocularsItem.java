package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

/**
 * Dual-magnification military binoculars (4x / 8x): sneak + right-click toggles magnification, hold right-click to
 * glass through dual mil-stadia optics, and releasing while sneaking drops a temporary spot marker on the client HUD.
 */
public final class TacticalBinocularsItem extends Item {
    private static final int MAX_HOLD_TICKS = 72000;
    private static final String KEY_HIGH_ZOOM = "HighZoom";

    public TacticalBinocularsItem(Properties properties) {
        super(properties);
    }

    public static boolean isHighZoom(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBoolean(KEY_HIGH_ZOOM);
    }

    public static void setHighZoom(ItemStack stack, boolean high) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putBoolean(KEY_HIGH_ZOOM, high));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && !PlayerActionEvent.allowed(player, RangefinderItem.ACTION_RECON)) {
            return InteractionResultHolder.fail(stack);
        }
        if (player.isShiftKeyDown()) {
            boolean next = !isHighZoom(stack);
            setHighZoom(stack, next);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.7F, next ? 1.55F : 1.15F);
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable(
                        next ? "apoc_gear.hud.binoculars_8x" : "apoc_gear.hud.binoculars_4x"), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SPYGLASS_USE, SoundSource.PLAYERS, 0.7F, 1.05F);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return MAX_HOLD_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.SPYGLASS;
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int timeLeft) {
        level.playSound(null, user.getX(), user.getY(), user.getZ(),
                SoundEvents.SPYGLASS_STOP_USING, SoundSource.PLAYERS, 0.6F, 1.05F);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = getDescriptionId() + ".desc";
        if (Language.getInstance().has(key)) {
            tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable(isHighZoom(stack) ? "apoc_gear.hud.binoculars_8x" : "apoc_gear.hud.binoculars_4x")
                .withStyle(ChatFormatting.DARK_GREEN));
    }
}
