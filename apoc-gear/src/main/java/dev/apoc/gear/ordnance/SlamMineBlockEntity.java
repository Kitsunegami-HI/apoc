package dev.apoc.gear.ordnance;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Block entity for {@link SlamMineBlock} (M4A1 SLAM): IR side-attack beam sensor and M57 remote tracking. */
public class SlamMineBlockEntity extends BlockEntity {
    public static final double BEAM_MAX_RANGE = 5.5;

    private @Nullable UUID owner;
    private boolean playerPlaced;
    private int armingTicks = 30;
    private int triggerCountdown = -1;
    private int scanCooldown = 0;
    private float beamLength = (float) BEAM_MAX_RANGE;
    private boolean detonated;

    public SlamMineBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.SLAM_MINE_BE.get(), pos, state);
    }

    public void setOwner(OrdnanceBlast.OrdnanceOwner ownerInfo) {
        if (this.owner != null && level != null && !level.isClientSide) {
            ActiveCharges.untrack(this.owner, level, worldPosition);
        }
        this.owner = ownerInfo.uuid();
        this.playerPlaced = ownerInfo.playerPlaced();
        if (this.owner != null && level != null && !level.isClientSide) {
            ActiveCharges.track(this.owner, level, worldPosition);
        }
        setChanged();
    }

    public OrdnanceBlast.OrdnanceOwner ownerInfo() {
        return new OrdnanceBlast.OrdnanceOwner(owner, playerPlaced);
    }

    public boolean isArmed() {
        return armingTicks <= 0;
    }

    public float beamLength() {
        return beamLength;
    }

    public boolean isTriggered() {
        return triggerCountdown >= 0;
    }

    public boolean isDetonated() {
        return detonated;
    }

    public void markDetonated() {
        detonated = true;
    }

    public void triggerIn(int ticks) {
        if (detonated) return;
        if (triggerCountdown < 0 || ticks < triggerCountdown) {
            triggerCountdown = Math.max(1, ticks);
            setChanged();
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (owner != null && level != null && !level.isClientSide) {
            ActiveCharges.track(owner, level, worldPosition);
        }
    }

    @Override
    public void setRemoved() {
        if (owner != null && level != null && !level.isClientSide) {
            ActiveCharges.untrack(owner, level, worldPosition);
        }
        super.setRemoved();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState state = getBlockState();
            level.sendBlockUpdated(worldPosition, state, state, Block.UPDATE_CLIENTS);
        }
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SlamMineBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel) || be.detonated) return;

        if (be.triggerCountdown >= 0) {
            be.triggerCountdown--;
            be.setChanged();
            if (be.triggerCountdown <= 0) {
                be.detonated = true;
                if (state.getBlock() instanceof SlamMineBlock slam) {
                    slam.detonate(serverLevel, pos, state, be.ownerInfo());
                }
            }
            return;
        }

        if (be.armingTicks > 0) {
            be.armingTicks--;
            if (be.armingTicks == 0) {
                serverLevel.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.5F, 1.85F);
                be.sync();
            } else {
                be.setChanged();
            }
            return;
        }

        if (--be.scanCooldown > 0) return;
        be.scanCooldown = 3;

        Direction facing = state.getValue(SlamMineBlock.FACING);
        Vec3 forward = Vec3.atLowerCornerOf(facing.getNormal());
        Vec3 start = Vec3.atCenterOf(pos).subtract(forward.scale(0.28));
        Vec3 maxEnd = start.add(forward.scale(BEAM_MAX_RANGE));
        HitResult hit = serverLevel.clip(new ClipContext(start, maxEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        Vec3 end = hit.getType() == HitResult.Type.MISS ? maxEnd : hit.getLocation();
        float dist = (float) start.distanceTo(end);
        if (Math.abs(dist - be.beamLength) > 0.1F) {
            be.beamLength = dist;
            be.sync();
        }

        AABB sweep = new AABB(start, end).inflate(0.25);
        for (LivingEntity target : serverLevel.getEntitiesOfClass(LivingEntity.class, sweep,
                e -> e.isAlive() && !e.isSpectator())) {
            if (target.getBoundingBox().inflate(0.125).clip(start, end).isPresent()) {
                serverLevel.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.BLOCKS, 0.9F, 1.75F);
                be.triggerIn(1);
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
        tag.putInt("TriggerCountdown", triggerCountdown);
        tag.putFloat("BeamLength", beamLength);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        playerPlaced = tag.contains("PlayerPlaced") ? tag.getBoolean("PlayerPlaced") : owner != null;
        armingTicks = tag.contains("ArmingTicks") ? tag.getInt("ArmingTicks") : 0;
        triggerCountdown = tag.contains("TriggerCountdown") ? tag.getInt("TriggerCountdown") : -1;
        beamLength = tag.contains("BeamLength") ? tag.getFloat("BeamLength") : (float) BEAM_MAX_RANGE;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("ArmingTicks", armingTicks);
        tag.putFloat("BeamLength", beamLength);
        return tag;
    }

    @Override
    public @Nullable ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
