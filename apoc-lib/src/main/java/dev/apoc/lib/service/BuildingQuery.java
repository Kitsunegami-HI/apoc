package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * Which building a place is in, and where the time of that building is told: all of it goes by the epoch of one place
 * ({@link RegionQuery#epochAt}), even where it reaches over a region's border. The world's structures are provided by
 * apoc-raid; what the world does not know as one (a town whose houses come with the ground) is {@link #add added} by
 * whoever makes it. Without either no place is in a building, and each goes by itself. Asked on the server thread. Those
 * that change place are not among them: see {@link MovingStructures}. Lib 1.47.0.
 */
public interface BuildingQuery {
    /**
     * A building.
     *
     * @param type    what it is: a structure's id, or whatever the source calls it
     * @param home    where its time is told: the same for all of it. Its height does not count
     * @param key     the building itself, out of all in its level; two may have the same home, as the houses of a town do
     * @param renewed whether it is put back as it was built with each refresh of the map, and whatever was built or left in
     *                it goes (apoc-raid does that, telling of it by {@link dev.apoc.lib.event.BuildingRenewedEvent})
     */
    record Building(ResourceLocation type, BlockPos home, long key, boolean renewed) {
        public Building {
            home = home.immutable();
        }
    }

    /** The building {@code pos} is in: inside what was built for it, not merely near. One that is renewed before one that is not. */
    Optional<Building> at(ServerLevel level, BlockPos pos);

    /**
     * Whether {@code chunk} may hold any of a building that is renewed. Asked once, as the chunk loads: only what the
     * chunk itself keeps may be looked at, for another chunk asked for then may never come.
     */
    default boolean renewedIn(ServerLevel level, ChunkAccess chunk) {
        return false;
    }

    /** Where the time of the building {@code pos} is in is told; {@code pos} itself in none. */
    default BlockPos home(ServerLevel level, BlockPos pos) {
        return at(level, pos).map(Building::home).orElse(pos);
    }

    /**
     * The tier (1 to 5) what is to be found at {@code pos} goes by, if the building there has one of its own; else that of
     * the region it is in ({@link RegionQuery.Info#tier}). For loot (apoc-raid's containers, what is searched and the corpses
     * of monsters) and, from 1.62.0 on, for how bad the infected are there. The first source that says so counts. Lib 1.56.0.
     */
    default OptionalInt tierAt(ServerLevel level, BlockPos pos) {
        return OptionalInt.empty();
    }

    BuildingQuery ABSENT = (level, pos) -> Optional.empty();
    ServiceKey<BuildingQuery> KEY = new ServiceKey<>(ApocLib.id("buildings"), BuildingQuery.class, ABSENT);

    /** All of them: the world's structures, and those added. */
    static BuildingQuery get() {
        BuildingQuery structures = ApocServices.get(KEY);
        return Sources.ADDED.isEmpty() ? structures : new Sources(structures);
    }

    /** Adds a source of buildings beside the world's structures. In a mod's constructor. */
    static void add(BuildingQuery more) {
        Sources.ADDED.add(more);
    }

    /**
     * Makes {@code change} to the world for good: what it does to a building is how that is from then on, not damage to
     * be put right with the next refresh. For what the game itself puts there (a camp under the ark, ground made level).
     * On the server thread.
     */
    static void lasting(Runnable change) {
        Sources.lasting++;
        try {
            change.run();
        } finally {
            Sources.lasting--;
        }
    }

    /** Whether the blocks changing now are changed for good ({@link #lasting(Runnable)}). */
    static boolean lasting() {
        return Sources.lasting > 0;
    }

    /** What {@link #get} gives once there is more than one source. */
    final class Sources implements BuildingQuery {
        private static final List<BuildingQuery> ADDED = new CopyOnWriteArrayList<>();
        private static int lasting;

        private final BuildingQuery structures;

        private Sources(BuildingQuery structures) {
            this.structures = structures;
        }

        @Override
        public Optional<Building> at(ServerLevel level, BlockPos pos) {
            Optional<Building> found = structures.at(level, pos);
            for (BuildingQuery source : ADDED) {
                if (found.isPresent() && found.get().renewed()) break;
                Optional<Building> other = source.at(level, pos);
                if (found.isEmpty() || other.isPresent() && other.get().renewed()) found = other;
            }
            return found;
        }

        @Override
        public boolean renewedIn(ServerLevel level, ChunkAccess chunk) {
            return structures.renewedIn(level, chunk) || ADDED.stream().anyMatch(source -> source.renewedIn(level, chunk));
        }

        @Override
        public OptionalInt tierAt(ServerLevel level, BlockPos pos) {
            OptionalInt found = structures.tierAt(level, pos);
            for (BuildingQuery source : ADDED) {
                if (found.isPresent()) break;
                found = source.tierAt(level, pos);
            }
            return found;
        }
    }
}
