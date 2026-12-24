package dev.apoc.facility.crossing;

import dev.apoc.facility.FacilityConfig;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** What a level crossing's signal knows: whether it rings, until when it rests, and, the first of its crossing, who is about. */
public class CrossingSignalBlockEntity extends BlockEntity {
    /** How near somebody has to come, and how far they have to go to be gone; ticks between looks; and after a visit for which it did not ring. */
    public static final int NEAR = 40, GONE = 48, LOOK = 10, NOT_THIS_TIME = 3600;

    /** On the client: those there are, for what is heard and seen of them. */
    public static final Set<CrossingSignalBlockEntity> SEEN = new ReferenceOpenHashSet<>();

    private @Nullable Ringing ringing;
    /** Which of its crossing it is: the second is a hair behind the first, and a little lower. */
    private int voice;
    private long rests;
    private @Nullable Visit visit;

    public CrossingSignalBlockEntity(BlockPos pos, BlockState state) {
        super(Crossings.SIGNAL.get(), pos, state);
    }

    public @Nullable Ringing ringing() {
        return ringing;
    }

    public int voice() {
        return voice;
    }

    /** Until when it does not ring by itself. */
    public long rests() {
        return rests;
    }

    void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (ringing != null) {
            if (now >= ringing.start() + ringing.length() || now < ringing.start()) silence();
            else if ((now - ringing.start()) % 20 == 0) shine(level, CrossingSignalBlock.shine(level, worldPosition));    // it may grow dark meanwhile
            return;
        }
        if (getBlockState().getValue(CrossingSignalBlock.SHINE) > 0) silence();
        if (Math.floorMod(now + worldPosition.asLong(), LOOK) != 0) return;
        look(level, now);
    }

    /** Whether somebody is about, and whether it is to ring for them. */
    private void look(ServerLevel level, long now) {
        if (!FacilityConfig.crossingRings() || now < rests) {
            visit = null;
            return;
        }
        double x = worldPosition.getX() + 0.5, y = worldPosition.getY() + 0.5, z = worldPosition.getZ() + 0.5;
        Player who = level.getNearestPlayer(x, y, z, visit == null ? NEAR : GONE, EntitySelector.NO_SPECTATORS);
        if (who == null) {
            if (visit != null && !visit.rings()) rests = now + NOT_THIS_TIME;
            visit = null;
            return;
        }
        // One of them sees to it for all.
        List<CrossingSignalBlockEntity> all = Crossings.of(level, this);
        if (all.getFirst() != this || all.stream().anyMatch(s -> s.ringing != null)) return;
        if (visit == null) visit = Visit.draw(now, Visit.chance(FacilityConfig.crossingChance(), level.getDayTime()), level.random);
        if (!visit.now(now, Math.sqrt(who.distanceToSqr(x, y, z)))) return;
        Crossings.ring(level, all, Ringing.draw(now, level.random));
    }

    void ring(Ringing ringing, int voice, long rests) {
        this.ringing = ringing;
        this.voice = voice;
        this.rests = rests;
        visit = null;
        changed(true);
    }

    /** At once, whatever it was doing. */
    void silence() {
        ringing = null;
        changed(false);
    }

    private void changed(boolean rings) {
        if (!(level instanceof ServerLevel server)) return;
        shine(server, rings ? CrossingSignalBlock.shine(server, worldPosition) : 0);
        setChanged();
        server.getChunkSource().blockChanged(worldPosition);
    }

    private void shine(ServerLevel level, int much) {
        // Its light is all there is to see of the block: no neighbour need hear of it.
        if (getBlockState().getValue(CrossingSignalBlock.SHINE) != much) level.setBlock(worldPosition, getBlockState().setValue(CrossingSignalBlock.SHINE, much), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide) SEEN.add(this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (level != null && level.isClientSide) SEEN.remove(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        told(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    private void told(CompoundTag tag) {
        if (ringing != null) tag.put("ringing", Ringing.CODEC.encodeStart(NbtOps.INSTANCE, ringing).getOrThrow());
        tag.putInt("voice", voice);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        told(tag);
        tag.putLong("rests", rests);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ringing = tag.contains("ringing") ? Ringing.CODEC.parse(NbtOps.INSTANCE, tag.get("ringing")).result().orElse(null) : null;
        voice = tag.getInt("voice");
        rests = tag.getLong("rests");
    }
}
