package dev.apoc.ark.gametest;

import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.ark.ApocArk;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;

/**
 * apoc-medical's {@link MedicalApi} as ark's GameTests need it, provided when apoc-medical is not there: who is down
 * ({@link #down}), and each call of {@code extracted} (lib 1.31.0): on whom, and where they were then; it gets one down
 * up, as apoc-medical brings one round. Everything else as without apoc-medical. Not in the jar.
 */
@SuppressWarnings("removal") // Bus.MOD, as apoc-fx does: a mod-bus event
@EventBusSubscriber(modid = ApocArk.MODID, bus = EventBusSubscriber.Bus.MOD)
final class StandInMedical implements MedicalApi {
    /** Who is down, by UUID: one brought across worlds is a copy of who was down. */
    private static final Set<java.util.UUID> DOWN = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Each extraction told of: who, and where they stood as it was. */
    static final List<Extracted> EXTRACTED = new CopyOnWriteArrayList<>();

    record Extracted(LivingEntity who, Vec3 at, boolean wasDown) {}

    private StandInMedical() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        // apoc-companion has a stand-in of its own, for its tests with the ferry.
        if (!ModList.get().isLoaded("apoc_medical") && !ModList.get().isLoaded("apoc_companion")) ApocServices.provide(MedicalApi.KEY, new StandInMedical(), ApocArk.MODID);
    }

    static void down(LivingEntity entity, boolean down) {
        if (down) DOWN.add(entity.getUUID());
        else DOWN.remove(entity.getUUID());
    }

    @Override
    public boolean isDowned(LivingEntity entity) {
        return DOWN.contains(entity.getUUID());
    }

    @Override
    public void extracted(LivingEntity entity) {
        EXTRACTED.add(new Extracted(entity, entity.position(), DOWN.remove(entity.getUUID())));
    }

    @Override
    public void injure(LivingEntity entity, ResourceLocation injury, float severity, @Nullable MobEffectInstance fallback) {
        if (fallback != null) entity.addEffect(new MobEffectInstance(fallback));
    }

    @Override
    public void addDose(LivingEntity entity, ResourceLocation dose, float amount, @Nullable MobEffectInstance fallback) {
        if (fallback != null) entity.addEffect(new MobEffectInstance(fallback));
    }
}
