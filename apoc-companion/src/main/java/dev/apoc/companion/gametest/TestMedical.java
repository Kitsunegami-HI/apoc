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
 * got up after 100 ticks of help from within 4.5 blocks (not one held); who is hurt ({@link #HURT}), whom paper treats,
 * wrapped, in a second, oneself or another within 3 blocks in sight (lib 1.26.0); who treated whom ({@link #TREATED}); one
 * held brought round by one not a player holding shears (the surgery kit) on her from within 4.5 blocks in sight for
 * {@link #KIT_TICKS}, up hurt, a charge of the shears spent (lib 1.29.0; who brought whom round: {@link #KITTED}), only
 * while she lies on a surgery bed ({@link #BED}, lib 1.31.0); who extracted ({@link #EXTRACTED}: one held or down brought
 * round, the revival posted); one held or down brought round by the nun's treatment ({@link #bringRound}, lib 1.34.0).
 * Only without apoc-medical; not in the jar.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestMedical implements MedicalApi {
    static final Set<LivingEntity> DOWN = Collections.newSetFromMap(new WeakHashMap<>()), HURT = Collections.newSetFromMap(new WeakHashMap<>()),
            OUT = Collections.newSetFromMap(new WeakHashMap<>());
    static final Map<LivingEntity, Integer> HELPED = new WeakHashMap<>();
    /** Each use of paper that treated someone: who used it on whom. */
    static final java.util.List<LivingEntity[]> TREATED = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Who is held, a death called off (lib 1.27.0): down too, as apoc-medical holds them; {@link #release} lets them up. */
    static final Set<LivingEntity> HELD = Collections.newSetFromMap(new WeakHashMap<>());
    static final int TO_GET_UP = 100;
    /** How long the shears (the stand-in's surgery kit) take to bring one held round, in ticks of it held on her. */
    static final int KIT_TICKS = 60;
    static final Map<LivingEntity, Integer> KIT_HELD = new WeakHashMap<>();
    /** Each one held brought round with a kit: who did it, whom. */
    static final java.util.List<LivingEntity[]> KITTED = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Who lies on a surgery bed (lib 1.31.0): only there do the shears bring one held round. */
    static final Set<LivingEntity> BED = Collections.newSetFromMap(new WeakHashMap<>());
    /** Each one told it extracted (lib 1.31.0). */
    static final java.util.List<LivingEntity> EXTRACTED = new java.util.concurrent.CopyOnWriteArrayList<>();

    private TestMedical() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_medical")) ApocServices.provide(MedicalApi.KEY, new TestMedical(), ApocCompanion.MODID);
    }

    /** Hurts {@code entity}, so that paper treats it, or heals it (for the dev scenes). */
    public static void hurt(LivingEntity entity, boolean hurt) {
        if (hurt) HURT.add(entity);
        else HURT.remove(entity);
    }

    /** Whether {@code entity} is hurt, as paper treats it. */
    public static boolean hurt(LivingEntity entity) {
        return HURT.contains(entity);
    }

    /** Puts {@code entity} down, or up (for the dev scenes). */
    public static void down(LivingEntity entity, boolean down) {
        if (down) DOWN.add(entity);
        else DOWN.remove(entity);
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

    /** One held or down has something to bring round (lib 1.34.0): the lethal wound, as apoc-medical would count it. */
    @Override
    public java.util.Optional<Treatment> bringingRound(LivingEntity patient) {
        return DOWN.contains(patient) || HELD.contains(patient) ? java.util.Optional.of(new Treatment(0, 0, 0, true, java.util.List.of()))
                : java.util.Optional.empty();
    }

    /** The nun's treatment brings one held or down round (lib 1.34.0): up and well, the revival posted with no rescuer. */
    @Override
    public boolean bringRound(LivingEntity patient) {
        if (bringingRound(patient).isEmpty()) return false;
        HELD.remove(patient);
        DOWN.remove(patient);
        HURT.remove(patient);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.apoc.lib.event.DownedEvent.Revive(patient, null));
        return true;
    }

    @Override
    public void injure(LivingEntity entity, ResourceLocation injury, float severity, @Nullable MobEffectInstance fallback) {}

    @Override
    public void addDose(LivingEntity entity, ResourceLocation dose, float amount, @Nullable MobEffectInstance fallback) {}

    @Override
    public boolean help(LivingEntity rescuer, LivingEntity downed) {
        if (!DOWN.contains(downed) || HELD.contains(downed) || rescuer.distanceTo(downed) > 4.5) return false;
        if (HELPED.merge(downed, 1, Integer::sum) >= TO_GET_UP) {
            DOWN.remove(downed);
            HELPED.remove(downed);
        }
        return true;
    }

    /** Shears on one held lying on a surgery bed, by one not a player: the stand-in's surgery kit (lib 1.29.0, 1.31.0). */
    @Override
    public @Nullable Use planRescue(LivingEntity rescuer, LivingEntity held, ItemStack kit) {
        return !(rescuer instanceof net.minecraft.world.entity.player.Player) && rescuer != held && HELD.contains(held) && BED.contains(held)
                && kit.is(Items.SHEARS) ? new Use(KIT_TICKS, "kit") : null;
    }

    @Override
    public boolean onSurgeryBed(LivingEntity entity) {
        return BED.contains(entity);
    }

    /** Extracted (lib 1.31.0): one held or down is up again, the revival posted, no rescuer. */
    @Override
    public void extracted(LivingEntity entity) {
        EXTRACTED.add(entity);
        // By her UUID: brought aboard from another world, she is a copy of who was held (apoc-medical's mark goes with her).
        boolean was;
        synchronized (HELD) {
            was = HELD.removeIf(e -> e.getUUID().equals(entity.getUUID()));
        }
        synchronized (DOWN) {
            was |= DOWN.removeIf(e -> e.getUUID().equals(entity.getUUID()));
        }
        if (was) net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.apoc.lib.event.DownedEvent.Revive(entity, null));
    }

    /**
     * A tick of shears held on one held, from within 4.5 blocks in sight; after {@link #KIT_TICKS} of them she is up and
     * hurt (as apoc-medical's lethal wound: paper treats it), a charge of the shears is spent and the revival posted, naming
     * the rescuer.
     */
    @Override
    public boolean rescue(LivingEntity rescuer, LivingEntity held, ItemStack kit) {
        if (planRescue(rescuer, held, kit) == null || rescuer.distanceTo(held) > 4.5 || !rescuer.hasLineOfSight(held)) return false;
        if (KIT_HELD.merge(held, 1, Integer::sum) >= KIT_TICKS) {
            KIT_HELD.remove(held);
            HELD.remove(held);
            DOWN.remove(held);
            HURT.add(held);
            kit.setDamageValue(kit.getDamageValue() + 1);
            KITTED.add(new LivingEntity[] {rescuer, held});
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new dev.apoc.lib.event.DownedEvent.Revive(held, rescuer));
        }
        return true;
    }

    @Override
    public @Nullable Use plan(LivingEntity user, ItemStack drug) {
        return HURT.contains(user) && drug.is(Items.PAPER) ? new Use(20, "wrap") : null;
    }

    @Override
    public boolean use(LivingEntity user, ItemStack drug) {
        boolean used = plan(user, drug) != null && HURT.remove(user);
        if (used) TREATED.add(new LivingEntity[] {user, user});
        return used;
    }

    @Override
    public @Nullable Use plan(LivingEntity user, LivingEntity patient, ItemStack drug) {
        if (user == patient) return plan(user, drug);
        return HURT.contains(patient) && drug.is(Items.PAPER) ? new Use(20, "wrap") : null;
    }

    @Override
    public boolean use(LivingEntity user, LivingEntity patient, ItemStack drug) {
        if (user == patient) return use(user, drug);
        if (plan(user, patient, drug) == null || user.distanceTo(patient) > 3 || !user.hasLineOfSight(patient) || !HURT.remove(patient)) return false;
        TREATED.add(new LivingEntity[] {user, patient});
        return true;
    }
}
