package dev.apoc.facility.safehouse;

import dev.apoc.facility.ApocFacility;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What a safehouse's machines sound like. */
public final class SafehouseSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocFacility.MODID);

    public static final DeferredHolder<SoundEvent, SoundEvent> GATE_OPEN = sound("safehouse.gate_open");
    public static final DeferredHolder<SoundEvent, SoundEvent> GATE_CLOSE = sound("safehouse.gate_close");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHOCK = sound("safehouse.shock");
    public static final DeferredHolder<SoundEvent, SoundEvent> REPEL = sound("safehouse.repel");

    private SafehouseSounds() {}

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ApocFacility.id(name)));
    }

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }
}
