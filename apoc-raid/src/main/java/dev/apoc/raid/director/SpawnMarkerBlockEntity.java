package dev.apoc.raid.director;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a spawn marker's block entity data says, all of it optional:
 * <ul>
 * <li>{@code pool}: the spawn pool it draws from, such as {@code apoc_raid:default}; without one, those of its region;
 * <li>{@code count}: how many at a time, a number or a list of the fewest and the most ({@code [1, 3]} without it);
 * <li>{@code radius}: within how many blocks of it, each way, they stand (4 without it).
 * </ul>
 * {@code epoch} is its own: its region's epoch it last brought some in.
 */
public class SpawnMarkerBlockEntity extends BlockEntity {
    private static final int LEAST = 1, MOST = 3, RADIUS = 4;
    /** The most of each it takes. */
    private static final int MAX_COUNT = 16, MAX_RADIUS = 16;

    private Optional<ResourceLocation> pool = Optional.empty();
    private int least = LEAST;
    private int most = MOST;
    private int radius = RADIUS;
    private Optional<Long> epoch = Optional.empty();

    public SpawnMarkerBlockEntity(BlockPos pos, BlockState state) {
        super(SpawnMarkers.ENTITY.get(), pos, state);
    }

    public Optional<ResourceLocation> pool() {
        return pool;
    }

    /** The fewest it brings at a time. */
    public int least() {
        return least;
    }

    /** The most it brings at a time. */
    public int most() {
        return most;
    }

    public int radius() {
        return radius;
    }

    /** Whether it has brought its monsters in this epoch of its region. */
    boolean cameIn(long now) {
        return epoch.isPresent() && epoch.get() == now;
    }

    void came(long now) {
        epoch = Optional.of(now);
        setChanged();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel) SpawnMarkers.loaded(this);
    }

    /** Broken, or unloaded with its chunk. */
    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level instanceof ServerLevel) SpawnMarkers.unloaded(this); // not the client's, on another thread
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        pool.ifPresent(id -> tag.putString("pool", id.toString()));
        if (least == most) tag.putInt("count", least);
        else if (least != LEAST || most != MOST) tag.putIntArray("count", new int[] {least, most});
        if (radius != RADIUS) tag.putInt("radius", radius);
        epoch.ifPresent(e -> tag.putLong("epoch", e));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        pool = tag.contains("pool") ? Optional.ofNullable(ResourceLocation.tryParse(tag.getString("pool"))) : Optional.empty();
        least = LEAST;
        most = MOST;
        Tag count = tag.get("count");
        if (count instanceof NumericTag n) {
            least = most = Mth.clamp(n.getAsInt(), 0, MAX_COUNT);
        } else if (count instanceof IntArrayTag pair && pair.size() == 2) {
            range(pair.get(0).getAsInt(), pair.get(1).getAsInt());
        } else if (count instanceof ListTag pair && pair.size() == 2) {
            range(pair.getInt(0), pair.getInt(1));
        }
        radius = tag.contains("radius", Tag.TAG_ANY_NUMERIC) ? Mth.clamp(tag.getInt("radius"), 0, MAX_RADIUS) : RADIUS;
        epoch = tag.contains("epoch", Tag.TAG_ANY_NUMERIC) ? Optional.of(tag.getLong("epoch")) : Optional.empty();
    }

    private void range(int a, int b) {
        least = Mth.clamp(Math.min(a, b), 0, MAX_COUNT);
        most = Mth.clamp(Math.max(a, b), 0, MAX_COUNT);
    }
}
