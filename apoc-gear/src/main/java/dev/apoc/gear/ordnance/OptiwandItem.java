package dev.apoc.gear.ordnance;

import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Tactical under-door fiber-optic snake camera: hold right-click while aimed at a closed door within 3.2m to snake
 * the camera probe beneath the door gap and inspect the room on the far side without opening the door.
 */
public final class OptiwandItem extends Item {
    public static final double PROBE_REACH = 3.2;
    public static final int DEPLOY_TICKS = 8;
    private static final int MAX_HOLD_TICKS = 72000;

    public record ProbeView(Vec3 cameraPos, Vec3 lookAt, float steerYawDeg) {}

    public OptiwandItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        InteractionResultHolder<ItemStack> res = beginProbe(context.getLevel(), player, context.getHand());
        return res.getResult().consumesAction() ? InteractionResult.sidedSuccess(context.getLevel().isClientSide) : InteractionResult.FAIL;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return beginProbe(level, player, hand);
    }

    private InteractionResultHolder<ItemStack> beginProbe(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && !PlayerActionEvent.allowed(player, RangefinderItem.ACTION_RECON)) {
            return InteractionResultHolder.fail(stack);
        }
        if (findTargetDoor(level, player, PROBE_REACH) == null) {
            return InteractionResultHolder.pass(stack);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.5F, 1.75F);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return MAX_HOLD_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    /** Returns the lower-half {@link BlockPos} of a closed {@link DoorBlock} the player is looking at within {@code reach}. */
    public static @Nullable BlockPos findTargetDoor(Level level, Player player, double reach) {
        Vec3 eyes = player.getEyePosition();
        Vec3 end = eyes.add(player.getLookAngle().normalize().scale(reach));
        BlockHitResult hit = level.clip(new ClipContext(
                eyes, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof DoorBlock) || state.getValue(DoorBlock.OPEN)) {
            return null;
        }
        if (state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
            pos = pos.below();
            state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof DoorBlock) || state.getValue(DoorBlock.OPEN)) {
                return null;
            }
        }
        return pos;
    }

    /**
     * Computes the under-door camera position and steered look-target on the far side of {@code lowerDoorPos},
     * or {@code null} if a solid obstruction blocks the far floor gap.
     */
    public static @Nullable ProbeView computeProbeView(Level level, Player player, BlockPos lowerDoorPos) {
        BlockState state = level.getBlockState(lowerDoorPos);
        if (!(state.getBlock() instanceof DoorBlock) || state.getValue(DoorBlock.OPEN)) return null;
        VoxelShape shape = state.getCollisionShape(level, lowerDoorPos);
        if (shape.isEmpty()) return null;

        AABB slab = shape.bounds().move(lowerDoorPos);
        Vec3 doorCenter = slab.getCenter();
        Vec3 normal;
        if (slab.getXsize() < slab.getZsize()) {
            normal = new Vec3(player.getX() < doorCenter.x ? 1.0 : -1.0, 0.0, 0.0);
        } else {
            normal = new Vec3(0.0, 0.0, player.getZ() < doorCenter.z ? 1.0 : -1.0);
        }

        Vec3 camPos = new Vec3(doorCenter.x, lowerDoorPos.getY() + 0.24, doorCenter.z).add(normal.scale(0.58));
        BlockPos probeBlock = BlockPos.containing(camPos);
        if (!probeBlock.equals(lowerDoorPos)
                && !level.getBlockState(probeBlock).getCollisionShape(level, probeBlock).isEmpty()) {
            // Try closer to floor if something overhangs at y+0.24
            camPos = new Vec3(doorCenter.x, lowerDoorPos.getY() + 0.14, doorCenter.z).add(normal.scale(0.52));
            probeBlock = BlockPos.containing(camPos);
            if (!probeBlock.equals(lowerDoorPos)
                    && !level.getBlockState(probeBlock).getCollisionShape(level, probeBlock).isEmpty()) {
                return null;
            }
        }

        float baseYaw = (float) (Mth.atan2(-normal.x, normal.z) * Mth.RAD_TO_DEG);
        float playerDelta = Mth.wrapDegrees(player.getYRot() - baseYaw);
        float steerYaw = Mth.clamp(playerDelta * 0.55F, -45.0F, 45.0F);
        float finalYawRad = (baseYaw + steerYaw) * Mth.DEG_TO_RAD;
        float pitchDeg = Mth.clamp(-8.0F + player.getXRot() * 0.35F, -24.0F, 14.0F);
        float pitchRad = pitchDeg * Mth.DEG_TO_RAD;

        double cosPitch = Math.cos(pitchRad);
        Vec3 lookDir = new Vec3(
                -Math.sin(finalYawRad) * cosPitch,
                -Math.sin(pitchRad),
                Math.cos(finalYawRad) * cosPitch
        ).normalize();
        return new ProbeView(camPos, camPos.add(lookDir.scale(5.0)), steerYaw);
    }

    /** Direction normal pointing from {@code player} through the door panel (used by client test scenes too). */
    public static Direction probeDirection(BlockState state, BlockPos lowerDoorPos, Level level, Vec3 fromPos) {
        VoxelShape shape = state.getCollisionShape(level, lowerDoorPos);
        AABB slab = shape.isEmpty() ? new AABB(lowerDoorPos) : shape.bounds().move(lowerDoorPos);
        Vec3 c = slab.getCenter();
        if (slab.getXsize() < slab.getZsize()) {
            return fromPos.x < c.x ? Direction.EAST : Direction.WEST;
        }
        return fromPos.z < c.z ? Direction.SOUTH : Direction.NORTH;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = getDescriptionId() + ".desc";
        if (Language.getInstance().has(key)) {
            tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
    }
}
