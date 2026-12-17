package dev.apoc.raid.director;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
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
 * <li>{@code radius}: within how many blocks of it, each way, they stand (4 without it);
 * <li>{@code chance}: how likely it is to bring any in an epoch, 0–1 (1 without it): a boss that is there half the time;
 * <li>{@code reach}: how near someone on a sortie has to come, in blocks ({@link SpawnMarkers#REACH} without it);
 * <li>{@code occupation} and {@code side}: the building it is in may be held by one side or another, each epoch afresh
 *     ({@link Occupations}); it brings its monsters only while {@code side} holds it, and takes those it brought away (as
 *     nobody sees them) while another does. Without them it brings its monsters in any epoch.
 * </ul>
 * {@code epoch} and {@code drawn} are its own: its region's epoch it last brought some in, and the one it last drew its
 * chance in and was to bring them.
 */
public class SpawnMarkerBlockEntity extends BlockEntity {
    private static final int LEAST = 1, MOST = 3, RADIUS = 4;
    /** The most of each it takes. */
    private static final int MAX_COUNT = 16, MAX_RADIUS = 16, MAX_REACH = 128;

    private Optional<ResourceLocation> pool = Optional.empty();
    private int least = LEAST;
    private int most = MOST;
    private int radius = RADIUS;
    private float chance = 1;
    private int reach = SpawnMarkers.REACH;
    private Optional<ResourceLocation> occupation = Optional.empty();
    private String side = "";
    private Optional<Long> epoch = Optional.empty();
    private Optional<Long> drawn = Optional.empty();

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

    /** How likely it is to bring any in an epoch. */
    public float chance() {
        return chance;
    }

    /** How near, in blocks, someone on a sortie has to come for it to bring them. */
    public int reach() {
        return reach;
    }

    /** The occupation of the building it is in, if it goes by who holds that. */
    public Optional<ResourceLocation> occupation() {
        return occupation;
    }

    /** The side it brings monsters for, under its occupation. */
    public String side() {
        return side;
    }

    /** Whether it has drawn its chance in this epoch of its region, and is to bring them. */
    boolean drewIn(long now) {
        return drawn.isPresent() && drawn.get() == now;
    }

    void drew(long now) {
        drawn = Optional.of(now);
        setChanged();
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
        if (chance != 1) tag.putFloat("chance", chance);
        if (reach != SpawnMarkers.REACH) tag.putInt("reach", reach);
        occupation.ifPresent(id -> tag.putString("occupation", id.toString()));
        if (!side.isEmpty()) tag.putString("side", side);
        epoch.ifPresent(e -> tag.putLong("epoch", e));
        drawn.ifPresent(e -> tag.putLong("drawn", e));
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
        } else if (count instanceof CollectionTag<?> pair && pair.size() == 2 && pair.get(0) instanceof NumericTag a && pair.get(1) instanceof NumericTag b) {
            range(a.getAsInt(), b.getAsInt());
        }
        radius = tag.contains("radius", Tag.TAG_ANY_NUMERIC) ? Mth.clamp(tag.getInt("radius"), 0, MAX_RADIUS) : RADIUS;
        chance = tag.contains("chance", Tag.TAG_ANY_NUMERIC) ? Mth.clamp(tag.getFloat("chance"), 0, 1) : 1;
        reach = tag.contains("reach", Tag.TAG_ANY_NUMERIC) ? Mth.clamp(tag.getInt("reach"), 1, MAX_REACH) : SpawnMarkers.REACH;
        occupation = tag.contains("occupation") ? Optional.ofNullable(ResourceLocation.tryParse(tag.getString("occupation"))) : Optional.empty();
        side = tag.getString("side");
        epoch = tag.contains("epoch", Tag.TAG_ANY_NUMERIC) ? Optional.of(tag.getLong("epoch")) : Optional.empty();
        drawn = tag.contains("drawn", Tag.TAG_ANY_NUMERIC) ? Optional.of(tag.getLong("drawn")) : Optional.empty();
    }

    private void range(int a, int b) {
        least = Mth.clamp(Math.min(a, b), 0, MAX_COUNT);
        most = Mth.clamp(Math.max(a, b), 0, MAX_COUNT);
    }
}
