package dev.apoc.facility.radiation;

import dev.apoc.facility.ApocFacility;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What is heard of a radiation source that shows its flares ({@link Glow}): the pipes knock, the water boils, and it dies down. */
public final class FlareSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocFacility.MODID);

    public static final DeferredHolder<SoundEvent, SoundEvent> KNOCK = sound("knock"), BOIL = sound("boil"), FADE = sound("fade");

    private FlareSounds() {}

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register("flare." + name, () -> SoundEvent.createVariableRangeEvent(ApocFacility.id("flare." + name)));
    }

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }
}
