package dev.apoc.raid.loot.world;

import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.search.Searchable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;

/**
 * A world container as one player has it open (#86, way C): the loot kept in its chunk, searched where it stands. Every
 * player's search screen on it shares the one {@link SearchState}. Nothing goes in, as with every search.
 */
final class WorldContainer implements Searchable {
    private final ServerLevel level;
    private final BlockPos pos;
    private final Block block;
    private final SearchState search;

    WorldContainer(ServerLevel level, BlockPos pos, Block block, SearchState search) {
        this.level = level;
        this.pos = pos.immutable();
        this.block = block;
        this.search = search;
    }

    BlockPos position() { return pos; }

    @Override
    public SearchState search() {
        return search;
    }

    /** Still the same block, and in reach as a chest is. */
    @Override
    public boolean stillValid(Player player) {
        return level.isLoaded(pos) && level.getBlockState(pos).is(block) && player.canInteractWithBlock(pos, 4.0);
    }

    @Override
    public void searchChanged() {
        if (level.isLoaded(pos)) level.getChunkAt(pos).setUnsaved(true);
    }

    /** The last one closing it shuts the lid. */
    @Override
    public void closedBy(ServerPlayer by) {
        if (search.searchers().isEmpty() && level.isLoaded(pos) && level.getBlockState(pos).is(block)) SearchableBlocks.lid(level, pos, false);
    }
}
