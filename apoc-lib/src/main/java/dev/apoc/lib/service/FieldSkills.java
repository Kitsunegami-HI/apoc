package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import net.minecraft.world.entity.LivingEntity;

/** Optional skill hooks. Providers own progression, caps and eligibility, not a second companion XP store. */
public interface FieldSkills {
    enum Skill { SEARCH, MELEE }
    default int level(LivingEntity actor, Skill skill) { return 0; }
    default void practiced(LivingEntity actor, Skill skill) {}

    FieldSkills ABSENT = new FieldSkills() {};
    ServiceKey<FieldSkills> KEY = new ServiceKey<>(ApocLib.id("field_skills"), FieldSkills.class, ABSENT);
    static FieldSkills get() { return ApocServices.get(KEY); }
}
