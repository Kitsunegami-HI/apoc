package dev.apoc.gear.ordnance;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Block entity for {@link BouncingBettyBlock} (OZM-72): after a 1.5s arming delay, triggers on 1.35m proximity,
 * launches its bounding charge upward over 9 ticks (0.45s), and airbursts at chest/head height (+1.30m).
 */
public class BouncingBettyBlockEntity extends BlockEntity {
    public static final int LEAP_DURATION_TICKS = 9;
    public static final double TRIGGER_RADIUS = 1.35;

    private @Nullable UUID owner;
    private boolean playerPlaced;
    private int armingTicks = 30;
    private int leapingTicks = 0;
    private int scanCooldown = 0;
    private boolean detonated;

    public BouncingBettyBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.BOUNCING_BETTY_BE.get(), pos, state);
    }

    public void setOwner(OrdnanceBlast.OrdnanceOwner ownerInfo) {
        this.owner = ownerInfo.uuid();
        this.playerPlaced = ownerInfo.playerPlaced();
        setChanged();
    }

    public OrdnanceBlast.OrdnanceOwner ownerInfo() {
        return new OrdnanceBlast.OrdnanceOwner(owner, playerPlaced);
    }

    public boolean isLeaping() {
        return leapingTicks > 0;
    }

    public int leapingTicks() {
        return leapingTicks;
    }

    public float leapProgress(float partialTick) {
        if (leapingTicks <= 0) return 0.0F;
        return Math.min(1.0F, (leapingTicks - 1.0F + partialTick) / (float) LEAP_DURATION_TICKS);
    }

    public void setLeapingForPreview(int ticks) {
        leapingTicks = Math.max(0, Math.min(LEAP_DURATION_TICKS, ticks));
        sync();
    }

    public boolean isDetonated() {
        return detonated;
    }

    public void markDetonated() {
        detonated = true;
    }

    public void triggerLeap() {
        if (detonated || leapingTicks > 0) return;
        leapingTicks = 1;
        setChanged();
        sync();
        if (level instanceof ServerLevel serverLevel) {
            serverLevel.playSound(null, worldPosition, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 1.2F, 1.5F);
            serverLevel.playSound(null, worldPosition, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.BLOCKS, 1.1F, 0.9F);
            serverLevel.sendParticles(ParticleTypes.CLOUD,
                    worldPosition.getX() + 0.5, worldPosition.getY() + 0.2, worldPosition.getZ() + 0.5,
                    10, 0.15, 0.15, 0.15, 0.08);
        }
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BouncingBettyBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel) || be.detonated) return;

        if (be.leapingTicks > 0) {
            serverLevel.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    pos.getX() + 0.5, pos.getY() + 0.25 + be.leapProgress(0.0F) * 1.1, pos.getZ() + 0.5,
                    2, 0.06, 0.05, 0.06, 0.02);
            if (be.leapingTicks >= LEAP_DURATION_TICKS) {
                be.detonated = true;
                if (state.getBlock() instanceof BouncingBettyBlock betty) {
                    betty.detonate(serverLevel, pos, be.ownerInfo());
                }
                return;
            }
            be.leapingTicks++;
            be.sync();
            return;
        }

        if (be.armingTicks > 0) {
            be.armingTicks--;
            be.setChanged();
            if (be.armingTicks == 0) {
                serverLevel.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5F, 1.8F);
            }
            return;
        }

        if (--be.scanCooldown > 0) return;
        be.scanCooldown = 3;

        double cx = pos.getX() + 0.5;
        double cz = pos.getZ() + 0.5;
        AABB scan = new AABB(cx - TRIGGER_RADIUS, pos.getY() - 0.5, cz - TRIGGER_RADIUS,
                cx + TRIGGER_RADIUS, pos.getY() + 2.0, cz + TRIGGER_RADIUS);
        double rSq = TRIGGER_RADIUS * TRIGGER_RADIUS;
        for (LivingEntity target : serverLevel.getEntitiesOfClass(LivingEntity.class, scan,
                e -> e.isAlive() && !e.isSpectator())) {
            double dx = target.getX() - cx;
            double dz = target.getZ() - cz;
            if (dx * dx + dz * dz <= rSq) {
                be.triggerLeap();
                return;
            }
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putBoolean("PlayerPlaced", playerPlaced);
        tag.putInt("ArmingTicks", armingTicks);
        tag.putInt("LeapingTicks", leapingTicks);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        playerPlaced = tag.contains("PlayerPlaced") ? tag.getBoolean("PlayerPlaced") : owner != null;
        armingTicks = tag.contains("ArmingTicks") ? tag.getInt("ArmingTicks") : 0;
        leapingTicks = Math.max(0, tag.getInt("LeapingTicks"));
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("LeapingTicks", leapingTicks);
        return tag;
    }

    @Override
    public @Nullable ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
