package dev.apoc.raid.nest;

import dev.apoc.raid.ApocRaid;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a nest marker's block entity data says, all of it optional:
 * <ul>
 * <li>{@code nest}: the kind that comes ({@link NestKind}), {@code apoc_raid:building} without it;
 * <li>{@code when}: who must hold the building for one to come, by occupation ({@code {"apoc_facility:hospital_nest":
 *     "surgery"}}, {@link dev.apoc.raid.director.Occupations}); of several each must be so. A building's markers under one
 *     occupation of as many sides as they are, and a side none of them names, are one nest in one place or another, or none.
 * </ul>
 * {@code epoch} is its own: its region's epoch it last brought one in, or found it was not to.
 */
public class NestMarkerBlockEntity extends BlockEntity {
    public static final ResourceLocation BUILDING = ApocRaid.id("building");

    private ResourceLocation kind = BUILDING;
    private final Map<ResourceLocation, String> when = new TreeMap<>();
    private Optional<Long> epoch = Optional.empty();

    public NestMarkerBlockEntity(BlockPos pos, BlockState state) {
        super(Nesting.MARKER_ENTITY.get(), pos, state);
    }

    public ResourceLocation kind() {
        return kind;
    }

    /** Which side must hold the building, by occupation. */
    public Map<ResourceLocation, String> when() {
        return when;
    }

    boolean doneIn(long now) {
        return epoch.isPresent() && epoch.get() == now;
    }

    void done(long now) {
        epoch = Optional.of(now);
        setChanged();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel) Nests.loaded(this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level instanceof ServerLevel) Nests.unloaded(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!kind.equals(BUILDING)) tag.putString("nest", kind.toString());
        if (!when.isEmpty()) {
            CompoundTag sides = new CompoundTag();
            when.forEach((occupation, side) -> sides.putString(occupation.toString(), side));
            tag.put("when", sides);
        }
        epoch.ifPresent(e -> tag.putLong("epoch", e));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        kind = Optional.ofNullable(ResourceLocation.tryParse(tag.getString("nest"))).filter(id -> tag.contains("nest")).orElse(BUILDING);
        when.clear();
        CompoundTag sides = tag.getCompound("when");
        for (String occupation : sides.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(occupation);
            if (id != null) when.put(id, sides.getString(occupation));
        }
        epoch = tag.contains("epoch", Tag.TAG_ANY_NUMERIC) ? Optional.of(tag.getLong("epoch")) : Optional.empty();
    }
}
