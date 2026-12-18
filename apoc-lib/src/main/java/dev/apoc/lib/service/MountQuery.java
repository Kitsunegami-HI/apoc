package dev.apoc.lib.service;

import dev.apoc.lib.ApocLib;
import net.minecraft.world.item.ItemStack;

/**
 * What is mounted on a piece of gear: a night-vision device or a headlamp on a helmet, a light on a gun. One who draws a
 * helmet its own way (apoc-companion, on its companions' heads) draws what is mounted on it as its provider draws it on a
 * player's head: the device itself, as worn on the head ({@code ItemDisplayContext.HEAD}), over the helmet. Provided by
 * apoc-optics, whose devices they are; without it nothing is mounted on anything. On either side: it reads the stack.
 * Lib 1.26.0.
 */
public interface MountQuery {
    /** What is mounted on {@code stack}; empty for nothing. Not to be changed: what it is on would not know of it. */
    ItemStack mounted(ItemStack stack);

    MountQuery ABSENT = stack -> ItemStack.EMPTY;
    ServiceKey<MountQuery> KEY = new ServiceKey<>(ApocLib.id("mount_query"), MountQuery.class, ABSENT);

    static MountQuery get() {
        return ApocServices.get(KEY);
    }
}
