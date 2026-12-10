package dev.apoc.facility.radiation;

import dev.apoc.facility.FacilityBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * What a radiation source's block entity data says, all of it optional: {@code radius}, how far it reaches (12 blocks
 * without it), and {@code strength}, the dose a second at its middle (10 without it).
 */
public class RadiationSourceBlockEntity extends BlockEntity {
    private static final double RADIUS = 12, STRENGTH = 10;
    private static final double MAX_RADIUS = 128, MAX_STRENGTH = 1_000_000;
    /** What is left of its strength at the edge of its reach. */
    private static final double AT_THE_EDGE = 0.1;

    private double radius = RADIUS;
    private double strength = STRENGTH;

    public RadiationSourceBlockEntity(BlockPos pos, BlockState state) {
        super(FacilityBlocks.RADIATION_SOURCE_ENTITY.get(), pos, state);
    }

    /** The dose someone at {@code pos} takes from it in a second, whatever stands between. */
    double at(Vec3 pos) {
        double distance = pos.distanceTo(Vec3.atCenterOf(worldPosition));
        return distance > radius ? 0 : strength * (1 - (1 - AT_THE_EDGE) * distance / radius);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) RadiationSources.loaded(server, this);
    }

    /** Broken, or unloaded with its chunk. */
    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level instanceof ServerLevel server) RadiationSources.unloaded(server, this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (radius != RADIUS) tag.putDouble("radius", radius);
        if (strength != STRENGTH) tag.putDouble("strength", strength);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        radius = number(tag, "radius", RADIUS, 1, MAX_RADIUS);
        strength = number(tag, "strength", STRENGTH, 0, MAX_STRENGTH);
    }

    private static double number(CompoundTag tag, String name, double otherwise, double least, double most) {
        double value = tag.contains(name, Tag.TAG_ANY_NUMERIC) ? tag.getDouble(name) : otherwise;
        return Double.isFinite(value) ? Math.clamp(value, least, most) : otherwise;
    }
}
