package dev.apoc.lib.service;

import net.minecraft.resources.ResourceLocation;

/** Names one service: its interface, and what answers when no installed mod provides it. */
public record ServiceKey<T>(ResourceLocation id, Class<T> type, T absent) {
    public ServiceKey {
        if (!type.isInstance(absent)) throw new IllegalArgumentException(id + ": the absent implementation is not a " + type.getName());
    }
}
