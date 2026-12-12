package dev.apoc.facility.weapon;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Rideable gunner seat inside a {@link BallTurretBlock}. Allows full 360-degree yaw rotation while clamping
 * barrel elevation pitch separately for upright deck mounts and underslung belly mounts.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class BallTurretSeat extends Entity {
    public static final float UPRIGHT_MIN_PITCH = -85.0F;
    public static final float UPRIGHT_MAX_PITCH = 15.0F;
    public static final float UNDERSLUNG_MIN_PITCH = -15.0F;
    public static final float UNDERSLUNG_MAX_PITCH = 85.0F;

    private static final int NOISE_EVERY = 20;
    private static final EntityDataAccessor<BlockPos> TURRET = SynchedEntityData.defineId(BallTurretSeat.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Boolean> HANGING = SynchedEntityData.defineId(BallTurretSeat.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> HEAT = SynchedEntityData.defineId(BallTurretSeat.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> OVERHEATED = SynchedEntityData.defineId(BallTurretSeat.class, EntityDataSerializers.BOOLEAN);

    private boolean trigger;
    private long nextNoise;

    public BallTurretSeat(EntityType<? extends BallTurretSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** Seats {@code gunner} inside the ball turret at {@code corePos} if unobstructed and permitted. */
    public static void man(ServerPlayer gunner, BlockPos corePos, BlockState coreState) {
        ServerLevel level = gunner.serverLevel();
        if (gunner instanceof FakePlayer || gunner.isPassenger()) return;
        if (!(coreState.getBlock() instanceof BallTurretBlock block)) return;
        if (!(level.getBlockEntity(corePos) instanceof BallTurretBlockEntity be) || be.seat() != null) return;
        if (gunner.position().distanceToSqr(Vec3.atCenterOf(corePos)) > 9.0) return;
        if (!PlayerActionEvent.allowed(gunner, FixedWeapons.ACTION)) return;

        BallTurretSeat seat = new BallTurretSeat(FixedWeapons.BALL_TURRET_SEAT.get(), level);
        seat.entityData.set(TURRET, corePos);
        seat.entityData.set(HANGING, block.hanging());
        seat.entityData.set(HEAT, be.heat());
        seat.entityData.set(OVERHEATED, be.overheated());
        seat.moveTo(corePos.getX() + 0.5, corePos.getY() - 1.12, corePos.getZ() + 0.5,
                be.yaw(), clampPitch(be.pitch(), block.hanging()));
        if (!level.addFreshEntity(seat)) return;
        if (gunner.startRiding(seat)) {
            be.setSeat(seat);
        } else {
            seat.discard();
        }
    }

    public static float clampPitch(float pitch, boolean hanging) {
        return hanging
                ? Mth.clamp(pitch, UNDERSLUNG_MIN_PITCH, UNDERSLUNG_MAX_PITCH)
                : Mth.clamp(pitch, UPRIGHT_MIN_PITCH, UPRIGHT_MAX_PITCH);
    }

    public BlockPos turret() {
        return entityData.get(TURRET);
    }

    public boolean hanging() {
        return entityData.get(HANGING);
    }

    public float heat() {
        return entityData.get(HEAT);
    }

    public boolean overheated() {
        return entityData.get(OVERHEATED);
    }

    void syncHeat(float heat, boolean overheated) {
        entityData.set(HEAT, heat);
        entityData.set(OVERHEATED, overheated);
    }

    public void pull(ServerPlayer gunner, boolean held) {
        trigger = held && PlayerActionEvent.allowed(gunner, FixedWeapons.ACTION);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(TURRET, BlockPos.ZERO)
                .define(HANGING, false)
                .define(HEAT, 0.0F)
                .define(OVERHEATED, false);
    }

    @Override
    public void tick() {
        BallTurretBlockEntity be = level().getBlockEntity(turret()) instanceof BallTurretBlockEntity b ? b : null;
        if (be != null) be.setSeat(this);
        if (!(level() instanceof ServerLevel level)) return;
        if (be == null || !(getFirstPassenger() instanceof ServerPlayer gunner) || !gunner.isAlive()) {
            discard();
            return;
        }
        // The time to the next round is the turret's, not the gunner's: a new gunner does not start it afresh.
        float wait = be.stepWait(trigger);
        while (trigger && wait <= 0.0F) {
            if (be.overheated()) {
                trigger = false;
                break;
            }
            boolean left = be.nextBarrelLeft();
            BallTurretWeapon.fire(level, gunner, this, left);
            boolean justOverheated = be.addHeat(FacilityConfig.arkAaTurretHeatPerShot());
            wait += 20.0F / FacilityConfig.arkAaTurretRate();
            if (level.getGameTime() >= nextNoise) {
                nextNoise = level.getGameTime() + NOISE_EVERY;
                NoiseEvent.post(level, Vec3.atCenterOf(turret()), FacilityConfig.arkAaTurretNoise(), FixedWeapons.AA_NOISE, gunner);
            }
            if (justOverheated) {
                trigger = false;
                level.playSound(null, turret(), FixedWeapons.AA_OVERHEAT.get(), SoundSource.BLOCKS, 1.2F, 1.0F);
                break;
            }
        }
        be.setWait(wait);
        syncHeat(be.heat(), be.overheated());
    }

    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        move.accept(passenger, getX(), getY(), getZ());
        onPassengerTurned(passenger);
    }

    @Override
    public void onPassengerTurned(Entity passenger) {
        if (!level().isClientSide()) return;
        boolean hanging = hanging();
        passenger.setXRot(clampPitch(passenger.getXRot(), hanging));
        passenger.xRotO = clampPitch(passenger.xRotO, hanging);
    }

    @Override
    public boolean shouldRiderSit() {
        return true;
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (level().getBlockEntity(turret()) instanceof BallTurretBlockEntity be) {
            be.setSeat(null);
            be.resetAim();
            if (!level().isClientSide()) {
                be.setChanged();
                BlockState state = be.getBlockState();
                level().sendBlockUpdated(turret(), state, state, Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        BlockPos core = turret();
        return new Vec3(core.getX() + 0.5, core.getY() - 0.875, core.getZ() + 0.5);
    }

    @SubscribeEvent
    static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity().getVehicle() instanceof BallTurretSeat) {
            event.getEntity().stopRiding();
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
