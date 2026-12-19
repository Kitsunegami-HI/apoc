package dev.apoc.trade.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.trade.ApocTrade;
import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-medical's paid treatment (lib 1.30.0 {@code MedicalApi.treatment}, {@code treat}) as trade's GameTests need it,
 * provided when apoc-medical is not there: an entity {@link #hurt} has those wounds until treated, and whatever it is
 * {@link #ill} with stays, as illnesses and doses stay through medical's. Not in the jar.
 */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocTrade.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestMedical implements MedicalApi {
    private static final Map<LivingEntity, Treatment> WOUNDS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<LivingEntity, Set<String>> INSIDE = Collections.synchronizedMap(new WeakHashMap<>());

    private TestMedical() {}

    /** Not beside apoc-companion either, whose GameTests stand in for apoc-medical themselves (a dev run with both). */
    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_medical") && !ModList.get().isLoaded("apoc_companion")) {
            ApocServices.provide(MedicalApi.KEY, new TestMedical(), ApocTrade.MODID);
        }
    }

    /** {@code entity} has the wounds {@code wounds} lists, until treated. */
    public static void hurt(LivingEntity entity, Treatment wounds) {
        WOUNDS.put(entity, wounds);
    }

    /** {@code entity} has these inside (an illness, a dose), which no treatment takes. */
    static void ill(LivingEntity entity, Set<String> inside) {
        INSIDE.put(entity, Set.copyOf(inside));
    }

    static Set<String> inside(LivingEntity entity) {
        return INSIDE.getOrDefault(entity, Set.of());
    }

    static boolean wounded(LivingEntity entity) {
        return WOUNDS.containsKey(entity);
    }

    @Override
    public Optional<Treatment> treatment(LivingEntity patient) {
        return patient.isAlive() ? Optional.ofNullable(WOUNDS.get(patient)) : Optional.empty();
    }

    @Override
    public boolean treat(LivingEntity patient) {
        return treatment(patient).isPresent() && WOUNDS.remove(patient) != null;
    }

    @Override
    public boolean isDowned(LivingEntity entity) {
        return false;
    }

    @Override
    public void injure(LivingEntity entity, ResourceLocation injury, float severity, @Nullable MobEffectInstance fallback) {}

    @Override
    public void addDose(LivingEntity entity, ResourceLocation dose, float amount, @Nullable MobEffectInstance fallback) {}
}
