package dev.apoc.lib.event;

import dev.apoc.lib.service.BuildingQuery;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.Event;

/**
 * What of a building is in one chunk has been put back as it was built ({@link BuildingQuery.Building#renewed}): for
 * whoever has to work out anew what goes by the blocks round it, such as what is powered. What a listener changes is no
 * damage to be put right later ({@link BuildingQuery#lasting()}). The rest of the building may follow in a later tick, or once
 * its chunks load. Posted by apoc-raid, on the server thread, on the game bus; not cancellable. Lib 1.47.0.
 */
public class BuildingRenewedEvent extends Event {
    private final ServerLevel level;
    private final BlockPos home;
    private final List<BlockPos> places;

    public BuildingRenewedEvent(ServerLevel level, BlockPos home, List<BlockPos> places) {
        this.level = level;
        this.home = home;
        this.places = List.copyOf(places);
    }

    public ServerLevel level() {
        return level;
    }

    /** Where the building's time is told ({@link BuildingQuery.Building#home}). */
    public BlockPos home() {
        return home;
    }

    /** The blocks that were put back, all in one chunk, which is loaded with those round it. */
    public List<BlockPos> places() {
        return places;
    }
}
