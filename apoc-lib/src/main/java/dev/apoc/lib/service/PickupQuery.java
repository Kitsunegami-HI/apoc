package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * The landing pads players can call a pickup to: each round a beacon block, which someone on a sortie uses to call.
 * Provided by apoc-raid, which extracts whoever is in the craft on the pad ({@link PickupCraft}) as the pickup leaves,
 * or with no craft whoever stands on the pad; without it there are none. Lib 1.5.0.
 *
 * <p>apoc-ark lands people by them, and flies its craft down to them and off again as
 * {@link dev.apoc.lib.event.PickupEvent} tells. Asked on the server thread; a pad counts whether or not its chunk is
 * loaded.
 */
public interface PickupQuery {
    /**
     * The pads of {@code level} that work now, with or without a pickup on its way. A safehouse's pad works only while
     * the safehouse is on ({@link SafehouseQuery}).
     */
    List<Pad> pads(ServerLevel level);

    /**
     * A landing pad: a square, {@code radius} blocks to each side of its beacon (3 is 7 by 7). People stand on it, and a
     * craft comes down on it, in the layer above the beacon.
     *
     * @param beacon its beacon: the block in the middle of its floor, flush with it
     */
    record Pad(BlockPos beacon, int radius) {
        public Pad {
            beacon = beacon.immutable();
        }
    }

    PickupQuery ABSENT = level -> List.of();
    ServiceKey<PickupQuery> KEY = new ServiceKey<>(ApocLib.id("pickup"), PickupQuery.class, ABSENT);

    static PickupQuery get() {
        return ApocServices.get(KEY);
    }
}
