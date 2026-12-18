package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.MedicalApi;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-medical, as far as her keeping shop asks it, for her GameTests (which run without it): who is down ({@link #DOWN}),
 * who is out cold ({@link #OUT}), who is held, a death called off ({@link #HELD}, released by {@link #release}),
 * got up after 100 ticks of help from within 4.5 blocks; who is hurt ({@link #HURT}), whom paper treats, wrapped, in a
 * second. Only without apoc-medical; not in the jar.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestMedical implements MedicalApi {
    static final Set<LivingEntity> DOWN = Collections.newSetFromMap(new WeakHashMap<>()), HURT = Collections.newSetFromMap(new WeakHashMap<>()),
            OUT = Collections.newSetFromMap(new WeakHashMap<>());
    static final Map<LivingEntity, Integer> HELPED = new WeakHashMap<>();
    /** Who is held, a death called off (lib 1.26.0): down too, as apoc-medical holds them; {@link #release} lets them up. */
    static final Set<LivingEntity> HELD = Collections.newSetFromMap(new WeakHashMap<>());
    static final int TO_GET_UP = 100;

    private TestMedical() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_medical")) ApocServices.provide(MedicalApi.KEY, new TestMedical(), ApocCompanion.MODID);
    }

    /** Lays {@code entity} out cold, or wakes it, as apoc-medical would (for the dev scenes, which run without it). */
    public static void out(LivingEntity entity, boolean out) {
        if (out) OUT.add(entity);
        else OUT.remove(entity);
    }

    @Override
    public boolean isDowned(LivingEntity entity) {
        return DOWN.contains(entity);
    }

    /** Out cold: those in {@link #OUT} (lib 1.25.0). */
    @Override
    public boolean isOut(LivingEntity entity) {
        return OUT.contains(entity);
    }

    /** Holds {@code entity}, as apoc-medical does one whose death was called off: held and down. */
    static void hold(LivingEntity entity) {
        HELD.add(entity);
        DOWN.add(entity);
    }

    @Override
    public boolean isHeld(LivingEntity entity) {
        return HELD.contains(entity);
    }

    /** Up, as apoc-medical's release has one held (heavily hurt, which this does not keep), and the revival posted. */
    @Override
    public void release(LivingEntity entity) {
        if (!HELD.remove(entity)) return;
        DOWN.remove(entity);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.apoc.lib.event.DownedEvent.Revive(entity, null));
    }

    @Override
    public void injure(LivingEntity entity, ResourceLocation injury, float severity, @Nullable MobEffectInstance fallback) {}

    @Override
    public void addDose(LivingEntity entity, ResourceLocation dose, float amount, @Nullable MobEffectInstance fallback) {}

    @Override
    public boolean help(LivingEntity rescuer, LivingEntity downed) {
        if (!DOWN.contains(downed) || rescuer.distanceTo(downed) > 4.5) return false;
        if (HELPED.merge(downed, 1, Integer::sum) >= TO_GET_UP) {
            DOWN.remove(downed);
            HELPED.remove(downed);
        }
        return true;
    }

    @Override
    public @Nullable Use plan(LivingEntity user, ItemStack drug) {
        return HURT.contains(user) && drug.is(Items.PAPER) ? new Use(20, "wrap") : null;
    }

    @Override
    public boolean use(LivingEntity user, ItemStack drug) {
        return plan(user, drug) != null && HURT.remove(user);
    }
}
