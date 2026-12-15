package dev.apoc.gear.ordnance;

import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Thrown or floor-placed chemical glowsticks and burning road flares. Right-click cracks and tosses ahead so it settles
 * as a {@link GlowStickBlock} on landing (or, where it cannot, lies there as a {@link ThrownGlowStickEntity}); sneak +
 * right-click places directly at the targeted block face.
 */
public final class GlowStickItem extends BlockItem implements ProjectileItem {
    public GlowStickItem(GlowStickBlock block, Properties properties) {
        super(block, properties);
    }

    public GlowStickBlock glowBlock() {
        return (GlowStickBlock) getBlock();
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        if (!context.getLevel().isClientSide && !PlayerActionEvent.allowed(player, ThrowableOrdnanceItem.ACTION_USE_ORDNANCE)) {
            return InteractionResult.FAIL;
        }
        InteractionResult placed = super.useOn(context);
        if (placed.consumesAction() && !context.getLevel().isClientSide) {
            context.getLevel().playSound(null, context.getClickedPos(),
                    SoundEvents.BONE_MEAL_USE, SoundSource.PLAYERS, 0.7F, 1.5F);
        }
        return placed;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && !PlayerActionEvent.allowed(player, ThrowableOrdnanceItem.ACTION_USE_ORDNANCE)) {
            return InteractionResultHolder.fail(stack);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.55F, 1.65F);
        player.getCooldowns().addCooldown(this, 10);
        if (level instanceof ServerLevel serverLevel) {
            ThrownGlowStickEntity thrown = new ThrownGlowStickEntity(serverLevel, player, stack.copyWithCount(1));
            Vec3 dir = player.getLookAngle().normalize();
            Vec3 spawn = player.getEyePosition().add(dir.scale(0.35));
            thrown.setPos(spawn.x, spawn.y, spawn.z);
            thrown.setDeltaMovement(dir.scale(0.92).add(0.0, 0.06, 0.0));
            // Spent only if the stick is really out there (nothing refused it joining the level).
            if (!serverLevel.addFreshEntity(thrown)) return InteractionResultHolder.fail(stack);
            stack.consume(1, player);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public Projectile asProjectile(Level level, Position pos, ItemStack stack, Direction direction) {
        ThrownGlowStickEntity thrown = new ThrownGlowStickEntity(Ordnance.THROWN_GLOW_STICK.get(), level);
        thrown.setPos(pos.x(), pos.y(), pos.z());
        thrown.setItem(stack.copyWithCount(1));
        return thrown;
    }

    public String descriptionKey() {
        return Util.makeDescriptionId("item", BuiltInRegistries.ITEM.getKey(this)) + ".desc";
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = descriptionKey();
        if (Language.getInstance().has(key)) {
            tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
    }
}
