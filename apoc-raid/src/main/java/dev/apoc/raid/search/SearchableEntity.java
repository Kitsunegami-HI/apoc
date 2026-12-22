package dev.apoc.raid.search;

import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** An entity that is searched where it lies: a corpse, a supply crate. The crosshair says so ({@link SearchHints}). */
public interface SearchableEntity extends Searchable {
    /** What its search is called for {@code player}; null if they may not open it now. */
    @Nullable Component searchTitle(ServerPlayer player);

    /** What it is to {@code player}, who may open it now. */
    default SearchHints.State hint(ServerPlayer player) {
        return search().searchedFor(player) ? SearchHints.State.SEARCHED : SearchHints.State.SEARCH;
    }
}
