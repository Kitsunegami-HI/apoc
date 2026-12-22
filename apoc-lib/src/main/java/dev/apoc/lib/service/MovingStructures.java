package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The structures that change place: put into the ark's landing area while the world runs, and taken away again when the
 * map is made anew (the shop, the sniper nest, wild nests, anomalies). The world's own structure lookups do not know
 * them, so whatever goes by which building a place is in asks here as well. Provided by apoc-ark, which puts them there
 * from {@code data/<namespace>/apoc_ark/moving_structure/}; without it there are none. Asked on the server thread.
 * Coming and going are told by {@link dev.apoc.lib.event.MovingStructureEvent}. Lib 1.40.0.
 */
public interface MovingStructures {
    /**
     * One as it stands.
     *
     * @param kind  what it is: the id of its data file
     * @param box   the blocks of its template
     * @param cycle the map it came with; the same kind in the same box in another cycle is another structure
     */
    record Standing(ResourceLocation kind, BoundingBox box, String cycle) {}

    /** Those standing in {@code level}, wholly built. */
    List<Standing> standing(ServerLevel level);

    /** The one whose box {@code pos} is in. */
    default Optional<Standing> at(ServerLevel level, BlockPos pos) {
        for (Standing s : standing(level)) if (s.box().isInside(pos)) return Optional.of(s);
        return Optional.empty();
    }

    MovingStructures ABSENT = level -> List.of();
    ServiceKey<MovingStructures> KEY = new ServiceKey<>(ApocLib.id("moving_structures"), MovingStructures.class, ABSENT);

    /** Whoever provides it. */
    static MovingStructures get() {
        return ApocServices.get(KEY);
    }
}
