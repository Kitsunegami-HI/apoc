package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Military electro-optical laser rangefinder: hold right-click to zoom (client FOV) and read live raycast distance,
 * elevation pitch, azimuth bearing, and entity target lock up to {@value #MAX_RANGE} blocks.
 */
public final class RangefinderItem extends Item {
    public static final ResourceLocation ACTION_RECON = ApocGear.id("use_recon");
    public static final double MAX_RANGE = 256.0;
    private static final int MAX_HOLD_TICKS = 72000;

    public record Reading(double distance, boolean hit, @Nullable String targetName) {}

    public RangefinderItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && !PlayerActionEvent.allowed(player, ACTION_RECON)) {
            return InteractionResultHolder.fail(stack);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SPYGLASS_USE, SoundSource.PLAYERS, 0.7F, 1.15F);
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
                SoundEvents.SPYGLASS_STOP_USING, SoundSource.PLAYERS, 0.6F, 1.15F);
    }

    /** Measures laser distance (block or living entity) from {@code viewer}'s eyes. */
    public static Reading measure(Level level, Entity viewer, float partialTick) {
        Vec3 from = viewer.getEyePosition(partialTick);
        Vec3 look = viewer.getViewVector(partialTick).normalize();
        Vec3 maxEnd = from.add(look.scale(MAX_RANGE));

        HitResult blockHit = level.clip(new ClipContext(
                from, maxEnd, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, viewer));
        double bestDistSq = blockHit.getType() == HitResult.Type.MISS
                ? MAX_RANGE * MAX_RANGE
                : blockHit.getLocation().distanceToSqr(from);
        boolean hit = blockHit.getType() != HitResult.Type.MISS;
        String targetName = null;

        AABB sweep = new AABB(from, maxEnd).inflate(0.5);
        for (Entity candidate : level.getEntities(viewer, sweep,
                e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e.isPickable())) {
            AABB box = candidate.getBoundingBox().inflate(candidate.getPickRadius() + 0.15);
            Optional<Vec3> hitPoint = box.clip(from, maxEnd);
            if (hitPoint.isEmpty()) continue;
            double dSq = hitPoint.get().distanceToSqr(from);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                hit = true;
                targetName = candidate.getDisplayName().getString();
            }
        }
        return new Reading(Math.sqrt(bestDistSq), hit, targetName);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = getDescriptionId() + ".desc";
        if (Language.getInstance().has(key)) {
            tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
    }
}
