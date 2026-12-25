package dev.apoc.facility.spring;

import dev.apoc.facility.ApocFacility;
import dev.apoc.facility.FacilityConfig;
import dev.apoc.lib.event.ClimateEvent;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Hot springs: whoever is in the water over a {@link SpringStoneBlock} is warm, however cold it is about him; that is all they do. */
public final class Springs {
    private static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(Registries.PARTICLE_TYPE, ApocFacility.MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocFacility.MODID);

    public static final Supplier<SimpleParticleType> STEAM = PARTICLES.register("steam", () -> new SimpleParticleType(false));
    public static final DeferredHolder<SoundEvent, SoundEvent> BUBBLE = SOUNDS.register("spring.bubble", () -> SoundEvent.createVariableRangeEvent(ApocFacility.id("spring.bubble")));
    /** What it adds to what an entity feels ({@link ClimateEvent}). */
    public static final ResourceLocation HOT_WATER = ApocFacility.id("hot_spring");

    private Springs() {}

    public static void register(IEventBus modBus) {
        PARTICLES.register(modBus);
        SOUNDS.register(modBus);
        NeoForge.EVENT_BUS.addListener(Springs::felt);
    }

    /** Whether someone is in hot water. */
    public static boolean soaks(LivingEntity entity) {
        return entity.isInWater() && SpringStoneBlock.hot(entity.level(), BlockPos.containing(entity.getX(), entity.getY() + 0.1, entity.getZ()));
    }

    private static void felt(ClimateEvent event) {
        if (soaks(event.entity())) event.add(HOT_WATER, FacilityConfig.springWarmth());
    }
}
