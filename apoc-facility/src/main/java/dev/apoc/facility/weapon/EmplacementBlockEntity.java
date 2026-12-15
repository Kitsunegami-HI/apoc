package dev.apoc.facility.weapon;

import dev.apoc.facility.military.FixedWeaponBlock;
import dev.apoc.lib.service.RegionQuery;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Per-surge ordnance ammo, shared reload cooldown across gunners, and rendered barrel orientation for an {@link EmplacementBlock}. */
public class EmplacementBlockEntity extends BlockEntity {
    private static final float KICK_TICKS = 4.0F;
    private static Supplier<RegionQuery> regions = RegionQuery::get;

    private boolean rolled;
    private long epoch;
    private int ammo;
    private float wait;

    private @Nullable EmplacementSeat seat;
    private float yaw;
    private float pitch;
    private boolean pointed;
    private long kicked = -100;

    public EmplacementBlockEntity(BlockPos pos, BlockState state) {
        super(FixedWeapons.EMPLACEMENT.get(), pos, state);
    }

    public EmplacementKind kind() {
        return getBlockState().getBlock() instanceof EmplacementBlock block ? block.kind() : EmplacementKind.GRENADE_LAUNCHER;
    }

    static void serverTick(EmplacementBlockEntity be) {
        if (be.seat() == null && be.wait > 0.0F) {
            be.wait = Math.max(0.0F, be.wait - 1.0F);
        }
    }

    void roll(ServerLevel level) {
        long now = regions.get().at(level, worldPosition).epoch();
        if (rolled && epoch == now) return;
        rolled = true;
        epoch = now;
        EmplacementKind kind = kind();
        ammo = Mth.nextInt(level.getRandom(), kind.ammoMin(), kind.ammoMax());
        setChanged();
    }

    public int ammo() {
        return ammo;
    }

    void spend() {
        ammo--;
        setChanged();
    }

    float stepWait(boolean trigger) {
        wait = trigger ? wait - 1.0F : Math.max(0.0F, wait - 1.0F);
        return wait;
    }

    void setWait(float wait) {
        this.wait = wait;
    }

    public @Nullable EmplacementSeat seat() {
        return seat != null && !seat.isRemoved() && seat.isVehicle() ? seat : null;
    }

    void setSeat(@Nullable EmplacementSeat seat) {
        this.seat = seat;
    }

    public float yaw() {
        return pointed ? yaw : getBlockState().getValue(FixedWeaponBlock.FACING).toYRot();
    }

    public float pitch() {
        return pointed ? pitch : kind().defaultPitch();
    }

    public void point(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
        this.pointed = true;
    }

    public void kick() {
        if (level != null) kicked = level.getGameTime();
    }

    public float recoil(float partialTick) {
        return level == null ? 0.0F : Mth.clamp(1.0F - (level.getGameTime() - kicked + partialTick) / KICK_TICKS, 0.0F, 1.0F);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (rolled) {
            tag.putLong("epoch", epoch);
            tag.putInt("ammo", ammo);
        }
        if (pointed) {
            tag.putFloat("yaw", yaw);
            tag.putFloat("pitch", pitch);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        rolled = tag.contains("ammo");
        epoch = tag.getLong("epoch");
        ammo = tag.getInt("ammo");
        if (tag.contains("yaw")) {
            yaw = tag.getFloat("yaw");
            pitch = tag.getFloat("pitch");
            pointed = true;
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** For tests: replaces the region query provider; null restores default. */
    public static void setRegionsForTests(@Nullable RegionQuery query) {
        regions = query == null ? RegionQuery::get : () -> query;
    }
}
