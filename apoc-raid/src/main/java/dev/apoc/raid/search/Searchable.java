package dev.apoc.raid.search;

import net.minecraft.world.entity.player.Player;

/** Something opened through a {@link SearchMenu}: a loot container, a corpse. */
public interface Searchable {
    SearchState search();

    /** Whether {@code player} may keep it open (close enough, still there). */
    boolean stillValid(Player player);

    /** Called after its contents or what is revealed changed: save it, update comparators. */
    void searchChanged();
}
