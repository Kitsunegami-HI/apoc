package dev.apoc.raid;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/** Sound events named in data. */
public final class RaidSounds {
    private RaidSounds() {}

    /**
     * The registered sound event of {@code id}, or one made for it: a sound only a resource pack's {@code sounds.json}
     * names (a data pack's disaster warning, a spawn pool's entrance) is not in the registry, and goes to the client as a
     * direct sound, which plays it by its id all the same.
     */
    public static SoundEvent event(ResourceLocation id) {
        return BuiltInRegistries.SOUND_EVENT.getOptional(id).orElseGet(() -> SoundEvent.createVariableRangeEvent(id));
    }
}
