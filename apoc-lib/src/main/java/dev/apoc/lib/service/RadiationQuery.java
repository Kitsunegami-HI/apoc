package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Where there is radiation, and how much (decided item 57). That of places is provided by apoc-facility, whose radiation
 * sources it comes from; what else gives it off, wherever it is taken, is {@link #add added} (apoc-anomaly's relics, lib
 * 1.42.0). Without either there is none. apoc-medical has people take it in; apoc-raid has more to find where it is. Nobody
 * is told of it: what says so is a sign at the entrance, a Geiger counter (apoc-medical) if they have one switched on,
 * and falling ill. Asked on the server thread. Lib 1.11.0.
 */
public interface RadiationQuery {
    /**
     * The dose someone at {@code pos} takes in each second: 0 where there is none, and where several sources reach, all
     * of theirs together.
     */
    double at(ServerLevel level, Vec3 pos);

    /**
     * The most {@link #at} ever is at {@code pos}: a source may flare, and what goes by how dangerous a place is (what is
     * found there) must not change with the moment. The same as now where nothing does. Lib 1.58.0.
     */
    default double most(ServerLevel level, Vec3 pos) {
        return at(level, pos);
    }

    RadiationQuery ABSENT = (level, pos) -> 0;
    ServiceKey<RadiationQuery> KEY = new ServiceKey<>(ApocLib.id("radiation"), RadiationQuery.class, ABSENT);

    /** All of it: that of places, and all that is added to it. */
    static RadiationQuery get() {
        RadiationQuery places = places();
        return Added.ALL.isEmpty() ? places : new RadiationQuery() {
            @Override
            public double at(ServerLevel level, Vec3 pos) {
                double all = places.at(level, pos);
                for (RadiationQuery one : Added.ALL) all += one.at(level, pos);
                return all;
            }

            @Override
            public double most(ServerLevel level, Vec3 pos) {
                double all = places.most(level, pos);
                for (RadiationQuery one : Added.ALL) all += one.most(level, pos);
                return all;
            }
        };
    }

    /** That of places alone, which stays where it is: for what goes by the place (what is found there). Lib 1.42.0. */
    static RadiationQuery places() {
        return ApocServices.get(KEY);
    }

    /** Adds what gives off radiation beside the places that do. In a mod's constructor. Lib 1.42.0. */
    static void add(RadiationQuery more) {
        Added.ALL.add(more);
    }

    /** What {@link #add} was given. */
    final class Added {
        private static final List<RadiationQuery> ALL = new CopyOnWriteArrayList<>();

        private Added() {}
    }
}
