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
        BEHAVIOURS.register("inverted_column", () -> InvertedColumn.TYPE);
        BEHAVIOURS.register("slow_bubble", () -> SlowBubble.TYPE);
        sounds("crusher", "hum", "goes_off", "returns");
        sounds("inverted_column", "hum");
        sounds("slow_bubble", "hum");
        sounds("calling_ring", "toll");
        sounds("thunder_core", "strike", "shock");
        sounds("seeking_cone", "chime");
        sounds("sealing_case", "open", "close");
        BEHAVIOURS.register("black_cloud", () -> BlackCloud.TYPE);
        sounds("black_cloud", "hum", "goes_off");
        BEHAVIOURS.register("torn_cloud", () -> TornCloud.TYPE);
        sounds("torn_cloud", "hum", "goes_off", "returns", "lets_go");
        BEHAVIOURS.register("endless_corridor", () -> EndlessCorridor.TYPE);
        BEHAVIOURS.register("ball_lightning", () -> BallLightning.TYPE);
        sounds("ball_lightning", "hum", "goes_off", "returns");
        BEHAVIOURS.register("echo", () -> Echo.TYPE);
        sounds("echo", "again");
    }

    private Anomalies() {}

    /** The sounds of {@code of}: {@code of.hum} and so on. Named in the kinds' files (signs), so nothing holds on to them here. */
    private static void sounds(String of, String... each) {
        for (String one : each) SOUNDS.register(of + "." + one, () -> SoundEvent.createVariableRangeEvent(ApocAnomaly.id(of + "." + one)));
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((NewRegistryEvent event) -> event.register(Behaviour.TYPES));
        modBus.addListener((DataPackRegistryEvent.NewRegistry event) -> event.dataPackRegistry(AnomalyKind.KEY, AnomalyKind.CODEC, AnomalyKind.CODEC));
        ENTITIES.register(modBus);
        BEHAVIOURS.register(modBus);
        SOUNDS.register(modBus);
    }
}
