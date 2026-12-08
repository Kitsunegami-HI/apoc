package dev.apoc.mobs;

import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * apoc-mobs' sound events. Each is its own event, so a resource pack can give it its own sounds (design doc, art: ash
 * cracking, hollow whispers, the core's hum); until then {@code sounds.json} points them at vanilla ones.
 */
public final class MobsSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocMobs.MODID);

    public static final DeferredHolder<SoundEvent, SoundEvent> INFECTED_AMBIENT = sound("entity.infected.ambient");
    public static final DeferredHolder<SoundEvent, SoundEvent> INFECTED_HURT = sound("entity.infected.hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> INFECTED_DEATH = sound("entity.infected.death");
    public static final DeferredHolder<SoundEvent, SoundEvent> INFECTED_STEP = sound("entity.infected.step");
    public static final DeferredHolder<SoundEvent, SoundEvent> INFECTED_ATTACK = sound("entity.infected.attack");

    private MobsSounds() {}

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String path) {
        return SOUNDS.register(path, () -> SoundEvent.createVariableRangeEvent(ApocMobs.id(path)));
    }

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }
}
