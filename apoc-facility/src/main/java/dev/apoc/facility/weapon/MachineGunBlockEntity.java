package dev.apoc.facility.weapon;

import dev.apoc.facility.FacilityConfig;
import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.lib.service.RegionQuery;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What is left in a heavy machine gun: a chance number of rounds, rolled as someone first mans it and again after each
 * surge, by the region's epoch as apoc-raid's containers do. It cannot be loaded or unloaded.
 */
public class MachineGunBlockEntity extends BlockEntity {
    /** Ticks for the gun to come back after a round. */
    private static final float KICK_TICKS = 2;
    private static Supplier<RegionQuery> regions = RegionQuery::get;

    private boolean rolled;
    /** The epoch it was rolled in, its building's or its region's. */
    private long epoch;
    private int ammo;
    /** Whoever mans it sits here, so to speak; on clients too. */
    private @Nullable GunSeat seat;
    private float yaw, pitch;
    private boolean pointed;
    private long kicked = -100;

    public MachineGunBlockEntity(BlockPos pos, BlockState state) {
        super(FixedWeapons.MACHINE_GUN.get(), pos, state);
    }

    /** Someone mans it: rolls what is in it, unless it has been since the region's last epoch. */
    void roll(ServerLevel level) {
        long now = regions.get().epochAt(level, worldPosition);
        if (rolled && epoch == now) return;
        rolled = true;
        epoch = now;
        ammo = Mth.nextInt(level.getRandom(), FacilityConfig.machineGunAmmoMin(), FacilityConfig.machineGunAmmoMax());
        setChanged();
    }

    /** Rounds left. */
    public int ammo() {
        return ammo;
    }

    /** One round gone. */
    void spend() {
        ammo--;
        setChanged();
    }

    /** The seat of whoever mans it; null with nobody at it. */
    public @Nullable GunSeat seat() {
        return seat != null && !seat.isRemoved() && seat.isVehicle() ? seat : null;
    }

    void setSeat(GunSeat seat) {
        this.seat = seat;
    }

    // --- on clients, how it looks

    /** Which way its gun points: as whoever last manned it here left it, or straight ahead. */
    public float yaw() {
        return pointed ? yaw : getBlockState().getValue(FixedWeaponBlock.FACING).toYRot();
    }

    public float pitch() {
        return pitch;
    }

    public void point(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
        pointed = true;
    }

    /** It fires. */
    public void kick() {
        if (level != null) kicked = level.getGameTime();
    }

    /** How far back its last round has it, from 1 down to 0. */
    public float recoil(float partialTick) {
        return level == null ? 0 : Mth.clamp(1 - (level.getGameTime() - kicked + partialTick) / KICK_TICKS, 0, 1);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!rolled) return;
        tag.putLong("epoch", epoch);
        tag.putInt("ammo", ammo);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        rolled = tag.contains("ammo");
        epoch = tag.getLong("epoch");
        ammo = tag.getInt("ammo");
    }

    /** For tests: the regions, in place of their provider; null puts the provider back. */
    public static void setRegionsForTests(@Nullable RegionQuery query) {
        regions = query == null ? RegionQuery::get : () -> query;
    }
}
