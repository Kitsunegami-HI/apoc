package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Searching a container by one of a player's followers, in his stead: which there are, and the search itself, slot by slot
 * as his own goes. Provided by apoc-raid, asked by apoc-companion; without a provider nothing can be searched. Finding a
 * container neither rolls its loot nor tells what is in it. On the server thread. Lib 1.57.0.
 */
public interface FieldSearch {
    /**
     * Something to search.
     *
     * @param main the block it is kept by: the same for both halves of a double chest
     * @param face the block of it that was asked about, to walk up to and look at
     */
    record Site(BlockPos main, BlockPos face) {}

    enum Step { SEARCHING, READY, INTERRUPTED }

    /** A single worker holds a session. A real player opening the container takes precedence. */
    interface Session extends AutoCloseable {
        /** One tick of it. Once interrupted it is over: a player opened it, she is out of reach, or it is no longer there. */
        Step step();
        /** How many slots it has; 0 until it is {@link Step#READY}. */
        int slots();
        /** What was found in the slot, a copy; empty for nothing, or for what a player put there. */
        ItemStack visible(int slot);
        /** Whether what was found there is worth telling of. */
        boolean notable(int slot);
        /**
         * Moves up to {@code count} of the slot's stack, which must be {@code expected} still, to {@code destination}: all
         * of them or, if they do not all fit, none.
         *
         * @return how many were moved
         */
        int take(int slot, ItemStack expected, int count, IItemHandler destination);
        default int take(int slot, ItemStack expected, IItemHandler destination) {
            return take(slot, expected, expected.getCount(), destination);
        }
        @Override void close();
    }

    /** The {@link Site#main} of the container {@code player} has open; null for none. */
    @Nullable BlockPos browsing(ServerPlayer player);

    /** The container at {@code pos}, if there is one {@code owner} may search. */
    @Nullable Site inspect(ServerPlayer owner, BlockPos pos);

    /** {@code worker}, a follower of {@code owner} in reach of it, begins to search {@code site}; null if she may not, or somebody is at it. */
    @Nullable Session open(ServerPlayer owner, Mob worker, Site site);

    FieldSearch ABSENT = new FieldSearch() {
        public BlockPos browsing(ServerPlayer owner) { return null; }
        public Site inspect(ServerPlayer owner, BlockPos pos) { return null; }
        public Session open(ServerPlayer owner, Mob worker, Site site) { return null; }
    };
    ServiceKey<FieldSearch> KEY = new ServiceKey<>(ApocLib.id("field_search"), FieldSearch.class, ABSENT);
    static FieldSearch get() { return ApocServices.get(KEY); }
}
