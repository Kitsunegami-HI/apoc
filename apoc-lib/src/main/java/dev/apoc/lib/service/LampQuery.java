package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import net.minecraft.world.entity.LivingEntity;

/**
 * Who has a lamp on: in the dark that gives them away. Provided by apoc-optics, whose flashlights and headlamps they
 * are; apoc-mobs has its mobs see them from further off. Without a provider nobody has one. On either side. Lib 1.13.0.
 */
public interface LampQuery {
    /** Whether {@code entity} carries a lamp that is on. Goggles give off no light. */
    boolean lit(LivingEntity entity);

    LampQuery ABSENT = entity -> false;
    ServiceKey<LampQuery> KEY = new ServiceKey<>(ApocLib.id("lamp_query"), LampQuery.class, ABSENT);

    static LampQuery get() {
        return ApocServices.get(KEY);
    }
}
