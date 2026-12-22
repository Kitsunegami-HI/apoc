package dev.apoc.anomaly.marker;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.DataResult;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.AnomalyKind;
import dev.apoc.anomaly.field.Placement;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/** Brings one anomaly of a building ({@link AnomalyMarker} is what its data says). */
public class AnomalyMarkerBlockEntity extends MarkerBlockEntity {
    private static final Logger LOG = LogUtils.getLogger();
    /** What is not of the marker's own data. */
    private static final Set<String> OTHER = Set.of("id", "x", "y", "z", "epoch", "drawn", "components", "keepPacked");

    private AnomalyMarker data = AnomalyMarker.NONE;
    private Optional<ResourceLocation> drawn = Optional.empty();
    private @Nullable AnomalyEntity one;

    public AnomalyMarkerBlockEntity(BlockPos pos, BlockState state) {
        super(Markers.ANOMALY_ENTITY.get(), pos, state);
    }

    public AnomalyMarker data() {
        return data;
    }

    /** The one it has brought, if it is there. */
    public @Nullable AnomalyEntity one() {
        return one == null || one.isRemoved() ? null : one;
    }

    @Override
    protected void redraw(ServerLevel level) {
        if (one != null) one.discard();
        one = null;
        drawn = data.draw(level.getRandom());
    }

    @Override
    protected void keep(ServerLevel level) {
        if (drawn.isEmpty() || one != null && !one.isRemoved()) return;
        AnomalyKind kind = level.registryAccess().registryOrThrow(AnomalyKind.KEY).get(drawn.get());
        if (kind == null) {
            LOG.warn("The anomaly marker at {} asks for {}, which there is none of", worldPosition, drawn.get());
            drawn = Optional.empty();
            return;
        }
        Vec3 at = there(data.at()), foot = data.grounded() ? ground(level, at) : at;
        float height = data.height() > 0 || foot == at ? data.height() : kind.shape().height();
        one = AnomalyEntity.of(level, drawn.get(), foot, placement(height + (float) (at.y - foot.y)), this);
        level.addFreshEntity(one);
    }

    /** As its chunk is unloaded, too: what it brought is not saved, and would be left there to see, with nobody's. */
    @Override
    public void setRemoved() {
        super.setRemoved();
        if (one != null) one.discard();
        one = null;
    }

    /**
     * Straight below {@code at}, the top of what stops a fall there: through leaves, but not into water, where nobody walks
     * up to it; {@code at} itself over nothing at all. Its building has none of its own blocks between them (PlaceGameTests).
     */
    private static Vec3 ground(ServerLevel level, Vec3 at) {
        BlockPos.MutableBlockPos p = BlockPos.containing(at).mutable();
        while (p.getY() > level.getMinBuildHeight()) if (stops(level.getBlockState(p.move(Direction.DOWN)))) return new Vec3(at.x, p.getY() + 1, at.z);
        return at;
    }

    /** Whether a grounded one ({@link AnomalyMarker#grounded}) stands on such a block. */
    public static boolean stops(BlockState state) {
        return Heightmap.Types.MOTION_BLOCKING_NO_LEAVES.isOpaque().test(state);
    }

    private Placement placement(float height) {
        return new Placement(data.radius(), height, data.area().map(this::blocks), data.route().stream().map(this::there).toList(),
                data.exit().map(e -> new Placement.Exit(there(e.at()), e.turn())));
    }

    /** The blocks between two corners, both in it, as they are in the world. */
    private AABB blocks(List<BlockPos> corners) {
        Vec3 a = there(Vec3.atLowerCornerOf(corners.get(0))), b = there(Vec3.atLowerCornerOf(corners.get(1)));
        // Each corner is now the middle of its block's floor.
        return new AABB(a, b).inflate(0.5, 0, 0.5).expandTowards(0, 1, 0);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (AnomalyMarker.CODEC.encodeStart(NbtOps.INSTANCE, data).result().orElse(null) instanceof CompoundTag own) tag.merge(own);
        drawn.ifPresent(d -> tag.putString("drawn", d.toString()));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        CompoundTag own = tag.copy();
        OTHER.forEach(own::remove);
        DataResult<AnomalyMarker> read = AnomalyMarker.CODEC.parse(NbtOps.INSTANCE, own);
        read.error().ifPresent(e -> LOG.warn("The anomaly marker at {} has data that will not do: {}", worldPosition, e.message()));
        data = read.result().orElse(AnomalyMarker.NONE);
        drawn = tag.contains("drawn", Tag.TAG_STRING) ? Optional.ofNullable(ResourceLocation.tryParse(tag.getString("drawn"))) : Optional.empty();
    }
}
