package dev.apoc.facility.weapon;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Standing gunner station for {@link EmplacementBlock} (grenade launcher, mortar, recoilless rifle).
 * Clamps horizontal traverse and elevation to each weapon's mechanical arc and forwards held trigger input. A player
 * points it by looking; anyone else where {@link Gunners} pointed it.
 */
@EventBusSubscriber(modid = ApocFacility.MODID)
public final class EmplacementSeat extends Entity {
    private static final EntityDataAccessor<BlockPos> GUN = SynchedEntityData.defineId(EmplacementSeat.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(EmplacementSeat.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> AMMO = SynchedEntityData.defineId(EmplacementSeat.class, EntityDataSerializers.INT);
    private static final int NOISE_EVERY = 20;

    private boolean trigger;
    private long nextNoise;
    /** Where a gunner that is not a player points the barrel, within its arc and elevation. */
    private float aimYaw, aimPitch;

    public EmplacementSeat(EntityType<? extends EmplacementSeat> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /**
     * {@code gunner} mans the ordnance emplacement at {@code pos}, if unobstructed, unbroken, nobody mans it, not from in
     * front, and (a player) permitted. Whether they now man it.
     */
    public static boolean man(LivingEntity gunner, BlockPos pos, BlockState state) {
        if (!(gunner.level() instanceof ServerLevel level)) return false;
        if (gunner instanceof FakePlayer || gunner.isPassenger()) return false;
        if (!(state.getBlock() instanceof EmplacementBlock block) || state.getValue(FixedWeaponBlock.BROKEN)) return false;
        if (!(level.getBlockEntity(pos) instanceof EmplacementBlockEntity be) || be.seat() != null) return false;

        Direction facing = state.getValue(FixedWeaponBlock.FACING);
        if (gunner.position().subtract(Vec3.atBottomCenterOf(pos)).dot(Vec3.atLowerCornerOf(facing.getNormal())) > 0.5) {
            return false;
        }

        EmplacementKind kind = block.kind();
        Vec3 stand = standPosition(level, gunner, gunner.getDimensions(Pose.STANDING), pos, facing, kind);
        if (stand == null) return false;
        if (gunner instanceof Player player && !PlayerActionEvent.allowed(player, FixedWeapons.ACTION)) return false;

        be.roll(level);
        EmplacementSeat seat = new EmplacementSeat(FixedWeapons.EMPLACEMENT_SEAT.get(), level);
        seat.entityData.set(GUN, pos);
        seat.entityData.set(KIND, kind.ordinal());
        seat.entityData.set(AMMO, be.ammo());
        seat.moveTo(stand.x, stand.y, stand.z, facing.toYRot(), be.pitch());
        if (!level.addFreshEntity(seat)) return false;
        if (!gunner.startRiding(seat)) {
            seat.discard();
            return false;
        }
        be.setSeat(seat);
        gunner.setYRot(seat.arcYaw(gunner.getYRot()));
        float initialPitch = kind == EmplacementKind.MORTAR && gunner.getXRot() > 0.0F
                ? 0.0F
                : clampPitch(kind, gunner.getXRot());
        gunner.setXRot(initialPitch);
        seat.aimYaw = seat.arcYaw(gunner.getYHeadRot());
        seat.aimPitch = aimPitch(kind, initialPitch);
        seat.turn(gunner);
        return true;
    }

    /**
     * Where one {@code size} big stands to man the emplacement at {@code pos}: at a recoilless rifle beside its breech
     * if there is room, out of its backblast; else behind it. Null if there is no room. {@code gunner} is not in its
     * own way; with none, any entity in the way is not either.
     */
    static @Nullable Vec3 standPosition(
            Level level, @Nullable Entity gunner, EntityDimensions size, BlockPos pos, Direction facing, EmplacementKind kind) {
        Vec3 centerBehind = Vec3.atBottomCenterOf(pos.relative(facing.getOpposite()));
        if (kind == EmplacementKind.RECOILLESS_RIFLE) {
            Vec3 back = Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
            Vec3 left = Vec3.atLowerCornerOf(facing.getCounterClockWise().getNormal());
            Vec3 offsetSight = Vec3.atBottomCenterOf(pos).add(back.scale(0.85)).add(left.scale(0.55));
            AABB box = size.makeBoundingBox(offsetSight);
            if (level.noCollision(gunner, box)) return offsetSight;
        }
        return level.noCollision(gunner, size.makeBoundingBox(centerBehind))
                ? centerBehind
                : null;
    }

    public BlockPos gun() {
        return entityData.get(GUN);
    }

    public EmplacementKind kind() {
        EmplacementKind[] all = EmplacementKind.values();
        int idx = entityData.get(KIND);
        return idx >= 0 && idx < all.length ? all[idx] : EmplacementKind.GRENADE_LAUNCHER;
    }

    public int ammo() {
        return entityData.get(AMMO);
    }

    public float arcYaw(float yaw) {
        float arc = kind().arc();
        float off = Mth.wrapDegrees(yaw - getYRot());
        return yaw + Mth.clamp(off, -arc, arc) - off;
    }

    public static float clampPitch(EmplacementKind kind, float pitch) {
        return Mth.clamp(pitch, kind.minPitch(), kind.maxPitch());
    }

    /** Maps the gunner's forward view pitch to the weapon barrel's elevation pitch (indirect 45..85° arc for mortar). */
    public static float aimPitch(EmplacementKind kind, float viewPitch) {
        float clamped = clampPitch(kind, viewPitch);
        if (kind != EmplacementKind.MORTAR) return clamped;
        float span = EmplacementKind.MORTAR_VIEW_DOWN - (-EmplacementKind.MORTAR_VIEW_UP);
        float t = Mth.clamp((EmplacementKind.MORTAR_VIEW_DOWN - clamped) / span, 0.0F, 1.0F);
        float elev = Mth.lerp(t, FacilityConfig.mortarMaxElevation(), FacilityConfig.mortarMinElevation());
        return -elev;
    }

    /** The inverse of {@link #aimPitch}: the forward view that has the barrel at {@code barrelPitch}. */
    public static float viewPitch(EmplacementKind kind, float barrelPitch) {
        if (kind != EmplacementKind.MORTAR) return barrelPitch;
        float min = FacilityConfig.mortarMinElevation(), max = FacilityConfig.mortarMaxElevation();
        float t = max == min ? 0.0F : Mth.clamp((max + barrelPitch) / (max - min), 0.0F, 1.0F);
        return EmplacementKind.MORTAR_VIEW_DOWN - t * (EmplacementKind.MORTAR_VIEW_DOWN + EmplacementKind.MORTAR_VIEW_UP);
    }

    /** The barrel's pitch the furthest up and down it goes: for a mortar, its elevation band. */
    public static float barrelUp(EmplacementKind kind) {
        return kind == EmplacementKind.MORTAR
                ? -Math.max(FacilityConfig.mortarMinElevation(), FacilityConfig.mortarMaxElevation())
                : kind.minPitch();
    }

    public static float barrelDown(EmplacementKind kind) {
        return kind == EmplacementKind.MORTAR
                ? -Math.min(FacilityConfig.mortarMinElevation(), FacilityConfig.mortarMaxElevation())
                : kind.maxPitch();
    }

    /** The gunner takes hold of the trigger, or lets it go; a player only if they may. */
    public void pull(LivingEntity gunner, boolean held) {
        trigger = held && (!(gunner instanceof Player player) || PlayerActionEvent.allowed(player, FixedWeapons.ACTION));
    }

    /** Whether its trigger is held. */
    public boolean held() {
        return trigger;
    }

    /** Which way the barrel points for {@code gunner}: a player's look, kept within its arc; anyone else's aim. */
    float barrelYaw(LivingEntity gunner) {
        return gunner instanceof Player ? arcYaw(gunner.getYRot()) : aimYaw;
    }

    float barrelPitch(LivingEntity gunner) {
        return gunner instanceof Player ? aimPitch(kind(), gunner.getXRot()) : aimPitch;
    }

    /** A gunner that is not a player points the barrel so, kept within its arc and elevation; it looks that way. */
    void aim(float yaw, float pitch) {
        EmplacementKind kind = kind();
        aimYaw = arcYaw(yaw);
        aimPitch = Mth.clamp(pitch, barrelUp(kind), barrelDown(kind));
        if (getFirstPassenger() instanceof LivingEntity gunner) {
            turn(gunner);
            if (level().getBlockEntity(gun()) instanceof EmplacementBlockEntity be) be.point(barrelYaw(gunner), barrelPitch(gunner));
        }
    }

    float aimYaw() {
        return aimYaw;
    }

    /**
     * A gunner that is not a player looks as a player would to point the barrel where it has it: so everyone sees it,
     * and the barrel, turn that way (they are drawn by where its gunner looks). A player looks where they will.
     */
    private void turn(LivingEntity gunner) {
        if (gunner instanceof Player) return;
        gunner.setYRot(aimYaw);
        gunner.setYHeadRot(aimYaw);
        gunner.setYBodyRot(aimYaw);
        gunner.setXRot(viewPitch(kind(), aimPitch));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(GUN, BlockPos.ZERO)
                .define(KIND, 0)
                .define(AMMO, 0);
    }

    @Override
    public void tick() {
        EmplacementBlockEntity be = level().getBlockEntity(gun()) instanceof EmplacementBlockEntity b ? b : null;
        if (be != null) be.setSeat(this);
        if (!(level() instanceof ServerLevel level)) return;
        if (be == null || be.getBlockState().getValue(FixedWeaponBlock.BROKEN)
                || !(getFirstPassenger() instanceof LivingEntity gunner) || !gunner.isAlive()) {
            discard();
            return;
        }
        EmplacementKind kind = be.kind();
        be.point(barrelYaw(gunner), barrelPitch(gunner));

        float wait = be.stepWait(trigger);
        while (trigger && wait <= 0.0F) {
            if (be.ammo() <= 0) {
                trigger = false;
                level.playSound(null, gun(), FixedWeapons.EMPTY.get(), SoundSource.BLOCKS, 1.0F, 1.0F);
                break;
            }
            be.spend();
            entityData.set(AMMO, be.ammo());
            OrdnanceWeapons.fire(level, gunner, this, be);
            wait += 20.0F / kind.rate();
            if (level.getGameTime() >= nextNoise) {
                nextNoise = level.getGameTime() + NOISE_EVERY;
                NoiseEvent.post(level, Vec3.atCenterOf(gun()), kind.noise(), kind.noiseId(), gunner);
            }
        }
        be.setWait(wait);
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (level().getBlockEntity(gun()) instanceof EmplacementBlockEntity be) {
            be.setSeat(null);
            if (!level().isClientSide()) {
                be.setChanged();
                BlockState state = be.getBlockState();
                level().sendBlockUpdated(gun(), state, state, Block.UPDATE_CLIENTS);
            }
        }
    }

    /** One that is not a player is turned after its own tick, so its own looking about does not take its eyes off where it aims. */
    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        move.accept(passenger, getX(), getY(), getZ());
        if (!level().isClientSide() && passenger instanceof LivingEntity gunner) turn(gunner);
        onPassengerTurned(passenger);
    }

    @Override
    public void onPassengerTurned(Entity passenger) {
        if (!level().isClientSide()) return;
        EmplacementKind kind = kind();
        float turn = arcYaw(passenger.getYRot()) - passenger.getYRot();
        passenger.yRotO += turn;
        passenger.setYRot(passenger.getYRot() + turn);
        passenger.setYHeadRot(passenger.getYRot());
        passenger.setXRot(clampPitch(kind, passenger.getXRot()));
        passenger.xRotO = clampPitch(kind, passenger.xRotO);
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return position();
    }

    @SubscribeEvent
    static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity().getVehicle() instanceof EmplacementSeat) {
            event.getEntity().stopRiding();
        }
    }

    /**
     * Never saved itself, but whoever mans it that is not a player is saved in its place, standing where it is: else they
     * would be lost with it as their chunk is saved.
     */
    @Override
    public boolean saveAsPassenger(CompoundTag tag) {
        return getFirstPassenger() instanceof LivingEntity gunner && !(gunner instanceof Player) && gunner.saveAsPassenger(tag);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
