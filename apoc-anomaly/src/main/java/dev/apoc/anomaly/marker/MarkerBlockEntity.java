package dev.apoc.anomaly.marker;

import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.lib.service.BuildingQuery;
import dev.apoc.lib.service.RegionQuery;
import java.util.OptionalLong;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * What an anomaly's and a relic's marker have in common: what it brings is drawn once for every refresh of the map (the
 * epoch its building or region is in), with nobody near to see it change, and stays with the marker: it is not saved itself, but brought
 * again as the marker loads, and gone when the marker is.
 */
public abstract class MarkerBlockEntity extends BlockEntity {
    private static final int LOOK = 20;
    private static @Nullable RegionQuery testRegions;

    private OptionalLong epoch = OptionalLong.empty();
    /** Where the time of the building it is in is told; null until first asked. */
    private @Nullable BlockPos home;
    private int ticks;

    protected MarkerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** For GameTests: regions of their own; null for the game's. */
    public static void setRegionsForTests(@Nullable RegionQuery regions) {
        testRegions = regions;
    }

    /** Draws anew, instead of what it had. */
    protected abstract void redraw(ServerLevel level);

    /** Sees to it that what was drawn is there. */
    protected abstract void keep(ServerLevel level);

    void tick() {
        // At once as it loads: whoever comes finds it there already.
        if (ticks++ % LOOK != 0 || !(level instanceof ServerLevel server)) return;
        if (home == null) home = BuildingQuery.get().home(server, worldPosition);
        long now = (testRegions != null ? testRegions : RegionQuery.get()).at(server, home).epoch();
        if (epoch.isEmpty() || epoch.getAsLong() != now && !server.hasNearbyAlivePlayer(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, AnomalyEntity.WATCHED)) {
            epoch = OptionalLong.of(now);
            redraw(server);
            setChanged();
        }
        keep(server);
    }

    /** What its data gives from it as built facing north, as it is in the world: from the middle of its block's floor. */
    protected Vec3 there(Vec3 from) {
        Direction facing = getBlockState().getValue(MarkerBlock.FACING);
        Vec3 turned = switch (facing) {
            case EAST -> new Vec3(-from.z, from.y, from.x);
            case SOUTH -> new Vec3(-from.x, from.y, -from.z);
            case WEST -> new Vec3(from.z, from.y, -from.x);
            default -> from;
        };
        return Vec3.atBottomCenterOf(worldPosition).add(turned);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        epoch.ifPresent(e -> tag.putLong("epoch", e));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        epoch = tag.contains("epoch", Tag.TAG_ANY_NUMERIC) ? OptionalLong.of(tag.getLong("epoch")) : OptionalLong.empty();
    }
}
