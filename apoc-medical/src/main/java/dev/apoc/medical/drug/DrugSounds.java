package dev.apoc.medical.drug;

import dev.apoc.medical.ApocMedical;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The sounds of using a drug (#132), one sound event per motion: {@code apoc_medical:drug.<animation>}. For now
 * {@code assets/apoc_medical/sounds.json} points them at vanilla's cloth, lead, wood, swallowing, bundle and drinking
 * sounds; a resource pack, or the art pass, replaces them without code.
 */
public final class DrugSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocMedical.MODID);
    private static final Map<Drug.Animation, Supplier<SoundEvent>> BY_ANIMATION = new EnumMap<>(Drug.Animation.class);

    public static final Supplier<SoundEvent> WRAP = sound(Drug.Animation.WRAP);
    public static final Supplier<SoundEvent> TIGHTEN = sound(Drug.Animation.TIGHTEN);
    public static final Supplier<SoundEvent> SPLINT = sound(Drug.Animation.SPLINT);
    public static final Supplier<SoundEvent> PILL = sound(Drug.Animation.PILL);
    public static final Supplier<SoundEvent> KIT = sound(Drug.Animation.KIT);
    public static final Supplier<SoundEvent> INJECT = sound(Drug.Animation.INJECT);
    public static final Supplier<SoundEvent> SEAR = sound(Drug.Animation.SEAR);
    public static final Supplier<SoundEvent> DRINK = sound(Drug.Animation.DRINK);

    /** Powder set off in a wound: no motion's, but the noise it makes ({@link Drug.EffectTypes#NOISE}, by its id in the data). */
    public static final Supplier<SoundEvent> BURST = SOUNDS.register("drug.burst", () -> SoundEvent.createVariableRangeEvent(ApocMedical.id("drug.burst")));

    private DrugSounds() {}

    private static Supplier<SoundEvent> sound(Drug.Animation animation) {
        String name = "drug." + animation.getSerializedName();
        Supplier<SoundEvent> sound = SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ApocMedical.id(name)));
        BY_ANIMATION.put(animation, sound);
        return sound;
    }

    /** The sound of a motion's beats; null for one apoc-medical has none for (none, eat). */
    public static @Nullable SoundEvent of(Drug.Animation animation) {
        Supplier<SoundEvent> sound = BY_ANIMATION.get(animation);
        return sound == null ? null : sound.get();
    }

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }
}
