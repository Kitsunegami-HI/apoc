package dev.apoc.lib.event;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.Event;

/**
 * A player's corpse: made on final death with everything they carried. apoc-raid posts these; insurance and quests
 * settle on them. Server side, on the game bus.
 */
public abstract class CorpseEvent extends Event {
    private final ServerLevel level;
    private final BlockPos pos;
    private final UUID corpseId;
    private final UUID owner;

    protected CorpseEvent(ServerLevel level, BlockPos pos, UUID corpseId, UUID owner) {
        this.level = level;
        this.pos = pos;
        this.corpseId = corpseId;
        this.owner = owner;
    }

    public ServerLevel level() {
        return level;
    }

    public BlockPos pos() {
        return pos;
    }

    public UUID corpseId() {
        return corpseId;
    }

    /** Whose corpse it is. */
    public UUID owner() {
        return owner;
    }

    public static class Created extends CorpseEvent {
        public Created(ServerLevel level, BlockPos pos, UUID corpseId, UUID owner) {
            super(level, pos, corpseId, owner);
        }
    }

    /** Someone took from the corpse: its owner (getting their gear back) or another player. */
    public static class Looted extends CorpseEvent {
        private final ServerPlayer looter;

        public Looted(ServerLevel level, BlockPos pos, UUID corpseId, UUID owner, ServerPlayer looter) {
            super(level, pos, corpseId, owner);
            this.looter = looter;
        }

        public ServerPlayer looter() {
            return looter;
        }

        public boolean byOwner() {
            return looter.getUUID().equals(owner());
        }
    }

    /**
     * The corpse is gone with whatever was left on it: its time ran out, or it was destroyed. Told of one whose time runs
     * out where nothing is loaded as well (lib 1.44.0), once.
     */
    public static class Expired extends CorpseEvent {
        private final List<ItemStack> left;

        public Expired(ServerLevel level, BlockPos pos, UUID corpseId, UUID owner, List<ItemStack> left) {
            super(level, pos, corpseId, owner);
            this.left = List.copyOf(left);
        }

        /** What was still on it, slot by slot, the empty ones left out: a rig or a backpack with what is in it. Not to be changed. Lib 1.44.0. */
        public List<ItemStack> left() {
            return left;
        }
    }
}
