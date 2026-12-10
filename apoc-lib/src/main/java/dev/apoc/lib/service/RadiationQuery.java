package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Where there is radiation, and how much (decided item 57). Provided by apoc-facility, whose radiation sources it comes
 * from; without it there is none. apoc-medical has people take it in; apoc-raid has more to find where it is. Nobody
 * is told of it: what says so is a sign at the entrance, and falling ill. Asked on the server thread. Lib 1.11.0.
 */
public interface RadiationQuery {
    /**
     * The dose someone at {@code pos} takes in each second: 0 where there is none, and where several sources reach, all
     * of theirs together.
     */
    double at(ServerLevel level, Vec3 pos);

    RadiationQuery ABSENT = (level, pos) -> 0;
    ServiceKey<RadiationQuery> KEY = new ServiceKey<>(ApocLib.id("radiation"), RadiationQuery.class, ABSENT);

    /** Whoever provides it. */
    static RadiationQuery get() {
        return ApocServices.get(KEY);
    }
}
