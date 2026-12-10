package dev.apoc.facility.weapon;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Someone manning a heavy machine gun: where they stand behind it, as something they ride. There is nothing to see, and
 * it is gone as soon as they leave it (vanilla's sneaking) or the gun is. While they hold the trigger it fires; which
 * way is where they look, kept within the gun's arc.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class GunSeat extends Entity {
    private static final EntityDataAccessor<BlockPos> GUN = SynchedEntityData.defineId(GunSeat.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> AMMO = SynchedEntityData.defineId(GunSeat.class, EntityDataSerializers.INT);
    /** Ticks between two noises while it fires. */
    private static final int NOISE_EVERY = 20;

    private boolean trigger;
    /** Ticks until it can fire again; below zero by what it is late. */
    private float wait;
    private long nextNoise;

    public GunSeat(EntityType<? extends GunSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /**
     * {@code gunner} mans the gun at {@code pos}, unless someone does, there is no room to stand behind it, or they may
     * not; nor from in front of it, or one in a window would be a way in.
     */
    public static void man(ServerPlayer gunner, BlockPos pos, BlockState state) {
        ServerLevel level = gunner.serverLevel();
        if (gunner instanceof FakePlayer || gunner.isPassenger()) return;
        if (!(level.getBlockEntity(pos) instanceof MachineGunBlockEntity gun) || gun.seat() != null) return;
        Direction facing = state.getValue(FixedWeaponBlock.FACING);
        Vec3 behind = Vec3.atBottomCenterOf(pos.relative(facing.getOpposite()));
        if (gunner.position().subtract(Vec3.atBottomCenterOf(pos)).dot(Vec3.atLowerCornerOf(facing.getNormal())) > 0.5) return;
        if (!level.noCollision(gunner, gunner.getDimensions(Pose.STANDING).makeBoundingBox(behind))) return;
        if (!PlayerActionEvent.allowed(gunner, FixedWeapons.ACTION)) return;
        gun.roll(level);
        GunSeat seat = new GunSeat(FixedWeapons.SEAT.get(), level);
        seat.entityData.set(GUN, pos);
        seat.entityData.set(AMMO, gun.ammo());
        seat.moveTo(behind.x, behind.y, behind.z, facing.toYRot(), 0);
        // Riding something that is not in the world (a mod refused it), they could not move.
        if (!level.addFreshEntity(seat)) return;
        if (gunner.startRiding(seat)) gun.setSeat(seat);
        else seat.discard();
    }

    /** The gun's block. */
    public BlockPos gun() {
        return entityData.get(GUN);
    }

    /** Rounds left in it. */
    public int ammo() {
        return entityData.get(AMMO);
    }

    /** {@code yaw} kept within the gun's arc, which is round the way it faces. */
    public float arcYaw(float yaw) {
        float arc = FacilityConfig.machineGunArc();
        float off = Mth.wrapDegrees(yaw - getYRot());
        return yaw + Mth.clamp(off, -arc, arc) - off;
    }

    /** {@code pitch} kept within how far the gun tilts. */
    public static float arcPitch(float pitch) {
        return Mth.clamp(pitch, -FacilityConfig.machineGunUp(), FacilityConfig.machineGunDown());
    }

    /** The gunner takes hold of the trigger, or lets it go. */
    public void pull(ServerPlayer gunner, boolean held) {
        trigger = held && PlayerActionEvent.allowed(gunner, FixedWeapons.ACTION);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(GUN, BlockPos.ZERO).define(AMMO, 0);
    }

    @Override
    public void tick() {
        MachineGunBlockEntity gun = level().getBlockEntity(gun()) instanceof MachineGunBlockEntity g ? g : null;
        if (gun != null) gun.setSeat(this);
        if (!(level() instanceof ServerLevel level)) return;
        if (gun == null || gun.getBlockState().getValue(FixedWeaponBlock.BROKEN) || !(getFirstPassenger() instanceof ServerPlayer gunner) || !gunner.isAlive()) {
            discard();
            return;
        }
        wait = trigger ? wait - 1 : Math.max(0, wait - 1);
        while (trigger && wait <= 0) {
            if (gun.ammo() <= 0) {
                trigger = false;
                level.playSound(null, gun(), FixedWeapons.EMPTY.get(), SoundSource.BLOCKS, 1, 1);
                break;
            }
            gun.spend();
            entityData.set(AMMO, gun.ammo());
            MachineGun.fire(level, gunner, this);
            wait += 20 / FacilityConfig.machineGunRate();
            if (level.getGameTime() >= nextNoise) {
                nextNoise = level.getGameTime() + NOISE_EVERY;
                NoiseEvent.post(level, Vec3.atCenterOf(gun()), FacilityConfig.machineGunNoise(), FixedWeapons.NOISE, gunner);
            }
        }
    }

    /** They stand, and look no further round than the gun turns. */
    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        move.accept(passenger, getX(), getY(), getZ());
        onPassengerTurned(passenger);
    }

    @Override
    public void onPassengerTurned(Entity passenger) {
        if (!level().isClientSide()) return;
        float turn = arcYaw(passenger.getYRot()) - passenger.getYRot();
        passenger.yRotO += turn;
        passenger.setYRot(passenger.getYRot() + turn);
        passenger.setYHeadRot(passenger.getYRot());
        passenger.setXRot(arcPitch(passenger.getXRot()));
        passenger.xRotO = arcPitch(passenger.xRotO);
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return position();
    }

    /** Off it before the player is saved, who would be saved with it. */
    @SubscribeEvent
    static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity().getVehicle() instanceof GunSeat) event.getEntity().stopRiding();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
