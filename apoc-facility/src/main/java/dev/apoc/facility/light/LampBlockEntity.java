package dev.apoc.facility.light;

import dev.apoc.facility.military.PowerState;
import dev.apoc.facility.military.PowerStateBlock;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Which points of light are a lamp's. Two lamps may have the same one: it stays as long as either has it.
 */
public class LampBlockEntity extends BlockEntity {
    /** Ticks after it loads until it first looks: the chunks round it are loading, too. */
    private static final int AFTER_LOADING = 5;
    /** How a point comes and goes: the players see it, and no neighbour need hear of it. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** On the client: the lamps there are, for those that are seen to shine. */
    public static final Set<LampBlockEntity> SEEN = new ReferenceOpenHashSet<>();

    private final LongOpenHashSet points = new LongOpenHashSet();

    public LampBlockEntity(BlockPos pos, BlockState state) {
        super(FacilityLights.LAMP_ENTITY.get(), pos, state);
    }

    /** How many points of light it has. */
    public int points() {
        return points.size();
    }

    /**
     * Has its points where they belong: all gone unless it is on. It touches nothing in chunks that are not loaded; a
     * point it had there it goes on having.
     *
     * @return in how many ticks to do it again; 0 for not at all
     */
    int refresh(ServerLevel level, BlockState state) {
        if (!(state.getBlock() instanceof LampBlock block)) return 0;
        boolean on = state.getValue(PowerState.STATE) == PowerState.ON;
        LampKind.Plan plan = on ? block.kind().plan(level, worldPosition, state.getValue(PowerStateBlock.FACING)) : LampKind.Plan.DARK;
        boolean waiting = !plan.known(), changed = false;
        // Where it cannot see all of where they go, what it has stays.
        if (plan.known()) {
            for (LongIterator it = points.iterator(); it.hasNext(); ) {
                long point = it.nextLong();
                if (plan.points().contains(point)) continue;
                if (!take(level, BlockPos.of(point))) {
                    waiting = true;
                    continue;
                }
                it.remove();
                changed = true;
            }
        }
        for (LongIterator it = plan.points().iterator(); it.hasNext(); ) {
            long point = it.nextLong();
            BlockPos at = BlockPos.of(point);
            if (!level.getBlockState(at).is(FacilityLights.LIGHT_POINT.get())) level.setBlock(at, FacilityLights.LIGHT_POINT.get().defaultBlockState(), FLAGS);
            changed |= points.add(point);
        }
        if (changed) {
            setChanged();
            level.getChunkSource().blockChanged(worldPosition); // the clients are told of the points, see relight
        }
        return waiting ? LampBlock.WAITING : on ? LampBlock.LOOK_AGAIN : 0;
    }

    /** Takes all its points away: the lamp is gone. Those in chunks that are not loaded see to it themselves. */
    void clear(ServerLevel level) {
        for (LongIterator it = points.iterator(); it.hasNext(); ) take(level, BlockPos.of(it.nextLong()));
        points.clear();
    }

    /** Takes a point away, unless another lamp has it too; false if its chunk is not loaded. */
    private boolean take(ServerLevel level, BlockPos at) {
        if (level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) == null) return false;
        if (lit(level, at, this) != Lit.YES) remove(level, at);
        return true;
    }

    static void remove(ServerLevel level, BlockPos at) {
        if (level.getBlockState(at).is(FacilityLights.LIGHT_POINT.get())) level.setBlock(at, Blocks.AIR.defaultBlockState(), FLAGS);
    }

    enum Lit { YES, NO, UNKNOWN }

    /** Whether the point at {@code at} is some lamp's (but {@code not}); UNKNOWN if none is found and not all of where it may be is loaded. */
    static Lit lit(ServerLevel level, BlockPos at, @Nullable LampBlockEntity not) {
        boolean all = true;
        for (int x = at.getX() - LampKind.REACH >> 4; x <= at.getX() + LampKind.REACH >> 4; x++) {
            for (int z = at.getZ() - LampKind.REACH >> 4; z <= at.getZ() + LampKind.REACH >> 4; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) {
                    all = false;
                    continue;
                }
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (entity != not && entity instanceof LampBlockEntity lamp && !lamp.isRemoved() && lamp.points.contains(at.asLong())) return Lit.YES;
                }
            }
        }
        return all ? Lit.NO : Lit.UNKNOWN;
    }

    /**
     * On the client, now and then: has the light worked out again at points that are dark. A client works out the light
     * of a block that changes by itself, but not in a chunk that has only just come and whose light is not switched on
     * yet, and it does not come back to it. That is just when a lamp puts its points.
     */
    public void relight() {
        if (level == null || !level.isClientSide) return;
        for (LongIterator it = points.iterator(); it.hasNext(); ) {
            BlockPos at = BlockPos.of(it.nextLong());
            BlockState state = level.getBlockState(at);
            if (state.is(FacilityLights.LIGHT_POINT.get()) && level.getBrightness(LightLayer.BLOCK, at) < state.getLightEmission(level, at)) {
                level.getLightEngine().checkBlock(at);
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    /** Newly there, or come with its chunk (a structure's, for the first time). */
    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) server.scheduleTick(worldPosition, getBlockState().getBlock(), AFTER_LOADING);
        else SEEN.add(this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide) SEEN.remove(this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLongArray("points", points.toLongArray());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        points.clear();
        for (long point : tag.getLongArray("points")) points.add(point);
    }
}
