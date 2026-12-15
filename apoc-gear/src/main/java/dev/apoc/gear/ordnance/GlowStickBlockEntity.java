package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.NoiseEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Backing block entity for burning {@link GlowStickBlock.GlowKind#FLARE road flares} (60s burn timer + sparks) and
 * {@link GlowStickBlock.GlowKind#IR IR chemlights} (for night-vision-gated client rendering).
 */
public class GlowStickBlockEntity extends BlockEntity {
    public static final int FLARE_BURN_TICKS = 1200;

    private int remainingTicks = FLARE_BURN_TICKS;

    public GlowStickBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.GLOW_STICK_BE.get(), pos, state);
    }

    public int remainingTicks() {
        return remainingTicks;
    }

    public void setRemainingTicks(int ticks) {
        this.remainingTicks = Math.max(0, ticks);
        setChanged();
    }

    public static void tickClient(Level level, BlockPos pos, BlockState state, GlowStickBlockEntity be) {
        if (!state.getValue(GlowStickBlock.LIT)) return;
        if (level.random.nextInt(3) == 0) {
            double x = pos.getX() + 0.5 + (level.random.nextDouble() - 0.5) * 0.16;
            double y = pos.getY() + 0.14;
            double z = pos.getZ() + 0.5 + (level.random.nextDouble() - 0.5) * 0.16;
            level.addParticle(ParticleTypes.FLAME, x, y, z, 0.0, 0.025, 0.0);
        }
        if (level.random.nextInt(4) == 0) {
            level.addParticle(ParticleTypes.SMOKE,
                    pos.getX() + 0.5, pos.getY() + 0.16, pos.getZ() + 0.5,
                    0.0, 0.035, 0.0);
        }
    }

    public static void tickServer(Level level, BlockPos pos, BlockState state, GlowStickBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel) || !state.getValue(GlowStickBlock.LIT)) return;
        if (be.remainingTicks <= 0) {
            serverLevel.setBlock(pos, state.setValue(GlowStickBlock.LIT, false), 3);
            serverLevel.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.45F, 1.4F);
            return;
        }
        if (be.remainingTicks % 40 == 0) {
            NoiseEvent.post(serverLevel, Vec3.atCenterOf(pos), 20.0F, ApocGear.id("road_flare"), null);
            serverLevel.playSound(null, pos, SoundEvents.FIRE_AMBIENT, SoundSource.BLOCKS, 0.4F, 1.6F);
        }
        be.remainingTicks--;
        be.setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("RemainingTicks", remainingTicks);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("RemainingTicks")) {
            remainingTicks = tag.getInt("RemainingTicks");
        }
    }
}
