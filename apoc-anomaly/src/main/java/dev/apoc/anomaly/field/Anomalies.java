package dev.apoc.anomaly.field;

import com.mojang.serialization.MapCodec;
import dev.apoc.anomaly.ApocAnomaly;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NewRegistryEvent;

/** The anomalies there are: the entity all of them are, what they can do, and their sounds. */
public final class Anomalies {
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocAnomaly.MODID);
    private static final DeferredRegister<MapCodec<? extends Behaviour>> BEHAVIOURS = DeferredRegister.create(Behaviour.TYPE, ApocAnomaly.MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocAnomaly.MODID);

    public static final Supplier<EntityType<AnomalyEntity>> ENTITY = ENTITIES.register("anomaly",
            () -> EntityType.Builder.<AnomalyEntity>of(AnomalyEntity::new, MobCategory.MISC).sized(0.5f, 0.5f).fireImmune().clientTrackingRange(8).updateInterval(2)
                    .build("anomaly"));

    static {
        BEHAVIOURS.register("crusher", () -> Crusher.TYPE);
        // Named in the kinds' files (signs), so nothing else holds on to them.
        for (String sound : new String[] {"crusher.hum", "crusher.goes_off", "crusher.returns"}) sound(sound);
    }

    private Anomalies() {}

    private static Supplier<SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(ApocAnomaly.id(name)));
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((NewRegistryEvent event) -> event.register(Behaviour.TYPES));
        modBus.addListener((DataPackRegistryEvent.NewRegistry event) -> event.dataPackRegistry(AnomalyKind.KEY, AnomalyKind.CODEC, AnomalyKind.CODEC));
        ENTITIES.register(modBus);
        BEHAVIOURS.register(modBus);
        SOUNDS.register(modBus);
    }
}
