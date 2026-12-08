package dev.apoc.raid.extraction;

import dev.apoc.raid.RaidConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The marker's data: the circle's radius ({@code radius}, 0 for the config's {@code pointRadius}) and what it wants
 * ({@code requires}: none, key or intel). Never ticks; it only
 * tells {@link ExtractionPoints} it is there as it is placed or its chunk loads.
 */
public class ExtractionMarkerBlockEntity extends BlockEntity {
    private int radius;
    private Requirement requires = Requirement.NONE;

    public ExtractionMarkerBlockEntity(BlockPos pos, BlockState state) {
        super(Extractions.MARKER_ENTITY.get(), pos, state);
    }

    public int radius() {
        return Math.min(radius > 0 ? radius : RaidConfig.pointRadius(), ExtractionPoints.MAX_RADIUS);
    }

    public void setRadius(int radius) {
        this.radius = Math.max(0, radius);
        setChanged();
        register();
    }

    public Requirement requires() {
        return requires;
    }

    /** What the point wants: nothing, a key, or intel from the sortie (block entity data {@code "requires"}). */
    public void setRequires(Requirement requires) {
        this.requires = requires;
        setChanged();
        register();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        register();
    }

    private void register() {
        if (level instanceof ServerLevel server) ExtractionPoints.of(server.getServer()).putMarker(GlobalPos.of(level.dimension(), worldPosition), radius(), requires);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (radius > 0) tag.putInt("radius", radius);
        if (requires != Requirement.NONE) tag.putString("requires", requires.getSerializedName());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        radius = tag.getInt("radius");
        requires = Requirement.CODEC.byName(tag.getString("requires"), Requirement.NONE);
        // Data merged into a placed marker (/data merge) reaches the index at once, not at the next chunk load.
        if (level != null) register();
    }
}
