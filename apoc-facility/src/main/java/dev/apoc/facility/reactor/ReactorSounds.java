package dev.apoc.facility.reactor;

import dev.apoc.facility.ApocFacility;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What is heard of a reactor that blows up (tools/audio, {@code reactor.py}). Its pipes knock and its water boils as when it flares. */
public final class ReactorSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocFacility.MODID);

    /** The bundle, pushed; the ship's horn; the blast to who is near, and from afar; ringing ears; the lid, coming down. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CLUNK = sound("clunk"), HORN = sound("horn"), BLAST = sound("blast"), FAR = sound("far"), RINGING = sound("ringing"), LID = sound("lid");

    private ReactorSounds() {}

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register("reactor." + name, () -> SoundEvent.createVariableRangeEvent(ApocFacility.id("reactor." + name)));
    }

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }
}
