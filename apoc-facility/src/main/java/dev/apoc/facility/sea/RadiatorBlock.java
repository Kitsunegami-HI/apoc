package dev.apoc.facility.sea;

import com.mojang.serialization.MapCodec;
import dev.apoc.facility.kit.LampPropBlock;
import dev.apoc.facility.military.PowerState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A ship's radiator, shut when it is put up; by hand it is turned on and off as lamps are. It gives no light. Turned on, it
 * knocks as the steam comes into its cold pipes, and its valve goes on hissing out a little.
 */
public class RadiatorBlock extends LampPropBlock {
    public RadiatorBlock(String id, Properties properties) {
        super(id, true, false, properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return MapCodec.unit(this);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        InteractionResult result = super.useWithoutItem(state, level, pos, player, hit);
        if (!level.isClientSide && state.getValue(STATE) == PowerState.OFF && level.getBlockState(pos).is(this) && level.getBlockState(pos).getValue(STATE) == PowerState.ON) {
            level.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.3f, 0.6f);
        }
        return result;
    }

    /** From the valve, at the left of it as one stands before it. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(STATE) != PowerState.ON || random.nextInt(6) != 0) return;
        Direction front = state.getValue(FACING), side = front.getClockWise();
        Vec3 valve = Vec3.atCenterOf(pos).add(new Vec3(side.step()).scale(0.43)).add(new Vec3(front.step()).scale(-0.33));
        level.addParticle(ParticleTypes.WHITE_SMOKE, valve.x, valve.y - 0.1, valve.z, 0, 0.02, 0);
    }
}
