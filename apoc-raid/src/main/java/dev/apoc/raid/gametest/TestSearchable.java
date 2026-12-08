package dev.apoc.raid.gametest;

import dev.apoc.raid.search.SearchState;
import dev.apoc.raid.search.Searchable;
import net.minecraft.world.entity.player.Player;

/** A bare searchable for the GameTests: something players have put things into, as a corpse will be. */
final class TestSearchable implements Searchable {
    private final SearchState search = new SearchState();
    int changes;

    @Override
    public SearchState search() {
        return search;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    @Override
    public void searchChanged() {
        changes++;
    }
}
