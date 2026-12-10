package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/**
 * The safehouses that are on: a generator each, started by anyone and on for everyone until something breaks it
 * (decided item 51). Provided by apoc-facility, which owns the generators; without it there are none. Lib 1.4.0, #185.
 *
 * <p>Who acts on it: apoc-raid spawns nothing in one and lets players extract there, apoc-ark lands them there,
 * apoc-mobs' infected go for the generator. {@link dev.apoc.lib.event.SafehouseEvent} tells of one starting and
 * falling. Asked on the server thread; a safehouse counts whether or not its chunk is loaded.
 */
public interface SafehouseQuery {
    /** Every safehouse that is on in {@code level}. */
    List<Safehouse> active(ServerLevel level);

    /** The safehouse that is on and reaches {@code pos}, the nearest if several do. */
    default Optional<Safehouse> at(ServerLevel level, BlockPos pos) {
        Safehouse nearest = null;
        for (Safehouse s : active(level)) {
            if (s.reaches(pos) && (nearest == null || s.distanceSqr(pos) < nearest.distanceSqr(pos))) nearest = s;
        }
        return Optional.ofNullable(nearest);
    }

    /**
     * Hits the generator at {@code generator}: it loses {@code damage} of its durability, and breaks when there is none
     * left. Broken, a safehouse that was on falls.
     *
     * @param by what hit it, if anything did
     * @return whether it was hit: false if its chunk is not loaded, or there is no generator there, or a broken one
     */
    boolean hit(ServerLevel level, BlockPos generator, float damage, @Nullable Entity by);

    /**
     * A safehouse that is on. It reaches {@code radius} blocks round its generator, measured flat: at any height.
     *
     * @param generator where its generator stands
     */
    record Safehouse(BlockPos generator, int radius) {
        public Safehouse {
            generator = generator.immutable();
        }

        public boolean reaches(BlockPos pos) {
            return distanceSqr(pos) <= (double) radius * radius;
        }

        private double distanceSqr(BlockPos pos) {
            double dx = pos.getX() - generator.getX();
            double dz = pos.getZ() - generator.getZ();
            return dx * dx + dz * dz;
        }
    }

    SafehouseQuery ABSENT = new SafehouseQuery() {
        @Override
        public List<Safehouse> active(ServerLevel level) {
            return List.of();
        }

        @Override
        public boolean hit(ServerLevel level, BlockPos generator, float damage, @Nullable Entity by) {
            return false;
        }
    };
    ServiceKey<SafehouseQuery> KEY = new ServiceKey<>(ApocLib.id("safehouse"), SafehouseQuery.class, ABSENT);

    static SafehouseQuery get() {
        return ApocServices.get(KEY);
    }
}
