package dev.apoc.raid.search;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Something opened through a {@link SearchMenu}: a loot container, a corpse. */
public interface Searchable {
    SearchState search();

    /** Whether {@code player} may keep it open (close enough, still there). */
    boolean stillValid(Player player);

    /** Called after its contents or what is revealed changed: save it, update comparators. */
    void searchChanged();

    /** {@code by} took {@code stack} out through the search screen. */
    default void taken(ServerPlayer by, ItemStack stack) {}

    /** {@code by} closed the search screen. */
    default void closedBy(ServerPlayer by) {}
}
