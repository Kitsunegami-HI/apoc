package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/** Server-thread contract for followers. Discovery must not roll or disclose loot. */
public interface FieldSearch {
    record Site(BlockPos main, BlockPos face) {}
    enum Step { SEARCHING, READY, INTERRUPTED }

    /** A single worker holds a session. A real player opening the container takes precedence. */
    interface Session extends AutoCloseable {
        Step step();
        int slots();
        ItemStack visible(int slot);
        boolean notable(int slot);
        /** Revalidate the original stack even when only part of it will fit. */
        int take(int slot, ItemStack expected, int count, IItemHandler destination);
        default int take(int slot, ItemStack expected, IItemHandler destination) {
            return take(slot, expected, expected.getCount(), destination);
        }
        @Override void close();
    }

    @Nullable BlockPos browsing(ServerPlayer player);
    @Nullable Site inspect(ServerPlayer owner, BlockPos pos);
    @Nullable Session open(ServerPlayer owner, Mob worker, Site site);

    FieldSearch ABSENT = new FieldSearch() {
        public BlockPos browsing(ServerPlayer owner) { return null; }
        public Site inspect(ServerPlayer owner, BlockPos pos) { return null; }
        public Session open(ServerPlayer owner, Mob worker, Site site) { return null; }
    };
    ServiceKey<FieldSearch> KEY = new ServiceKey<>(ApocLib.id("field_search"), FieldSearch.class, ABSENT);
    static FieldSearch get() { return ApocServices.get(KEY); }
}
