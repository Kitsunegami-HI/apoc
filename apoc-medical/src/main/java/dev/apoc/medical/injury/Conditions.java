package dev.apoc.medical.injury;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.downed.Downed;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.Lying;
import dev.apoc.medical.illness.Illnesses;
import dev.apoc.medical.illness.Suffering;
import dev.apoc.medical.illness.Symptom;
import dev.apoc.medical.net.BodySync;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * What a hurt body does to its player, tick by tick, on the server (design doc, medical: parts and injuries, three
 * stages of injury). In order, for each player (and each non-player with a body, without what needs a player: breath
 * and sprinting, food) every server tick:
 *
 * <ul>
 *   <li>Wounds age; those that last only so long go.</li>
 *   <li><b>Bleeding</b>: once a second, each part loses what its wounds bleed, booked like a hit (an empty limb passes
 *       it on to the trunk; an emptied chest downs; an emptied head kills, by {@link #BLEEDING}). Not while downed: then
 *       the downed clock is the bleeding.</li>
 *   <li><b>Natural recovery</b> (replacing vanilla's for players): on vanilla's clock and food cost, while fed. Lightly
 *       hurt parts fill up; heavily hurt ones recover at {@code heavyRegenRate} and only to half; disabled ones not. Faster
 *       on a surgery bed. A non-player has no food: it recovers as a player fed to 18 does (a point every four seconds),
 *       at no cost.</li>
 *   <li><b>Breath</b>: with the chest heavily hurt, sprinting too long leaves the player out of breath for a while.</li>
 *   <li><b>Debuffs</b>: hurt arms slow attacks, hurt legs slow walking; disabled ones also tremble and limp
 *       ({@link Limbs}). Both legs disabled or being out of breath stops sprinting (the client is told, and holds the
 *       sprint back itself). The abdomen's hunger is applied where food is spent ({@link #hungerFactor}) and eaten
 *       ({@link #eaten}).</li>
 * </ul>
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Conditions {
    /** Bleeding: what a wound's bleeding deals, and the death when it empties the head. */
    public static final ResourceKey<DamageType> BLEEDING = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("bleeding"));
    public static final ResourceLocation ARM_DEBUFF = ApocMedical.id("injured_arms");
    public static final ResourceLocation LEG_DEBUFF = ApocMedical.id("injured_legs");
    private static final ResourceLocation DRUGS = ApocMedical.id("drugs");
    /** How often bleeding is booked, in ticks. */
    static final int BLEED_INTERVAL = 20;

    /** Per player, not saved: clocks and what eating started from. */
    private static final class State {
        int regenTimer;
        int sprintTicks;
        int breathless;
        int foodBefore = -1;
        float saturationBefore;
    }

    private static final Map<LivingEntity, State> STATES = Collections.synchronizedMap(new WeakHashMap<>());

    private Conditions() {}

    /**
     * Every player and non-player with a body, once per server tick (from the server tick rather than the player's,
     * which GameTest players lack).
     */
    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        for (LivingEntity entity : Bodies.all(event.getServer())) tick(entity, event.getServer().getTickCount());
    }

    private static void tick(LivingEntity player, int now) {
        if (player.isDeadOrDying()) return;
        Body body = Bodies.peek(player);
        if (body == null) return;
        State state = state(player);
        body.tickShockCooldown();
        Injuries.age(body);
        if (now % BLEED_INTERVAL == 0) bleed(player);
        if (player.isDeadOrDying()) return;
        if (player instanceof ServerPlayer p) {
            regen(p, state);
            breath(p, body, state);
            Limbs.sprint(p, body);
        } else {
            recover(player, state);
        }
        if (player.isDeadOrDying()) return;
        applyDebuffs(player);
        if (!body.downed() && !body.fainted() && body.shockCooldown() <= 0 && dev.apoc.medical.Subsystem.DOWNED.on()
                && !invulnerable(player) && pain(body) >= MedicalConfig.value(MedicalConfig.PAIN_SHOCK_THRESHOLD)) {
            Downed.faint(player, body, 20 * MedicalConfig.value(MedicalConfig.PAIN_SHOCK_SECONDS));
        }
        if (now % BodySync.INTERVAL == 0 && player instanceof ServerPlayer p) BodySync.send(p, false);
    }

    /** Whether nothing hurts {@code entity}: a player in creative, an entity marked invulnerable. */
    private static boolean invulnerable(LivingEntity entity) {
        return entity instanceof Player player ? player.getAbilities().invulnerable : entity.isInvulnerable();
    }

    /** Books one interval of bleeding. Public for GameTests, which bleed on their own clock. */
    public static void bleed(LivingEntity player) {
        Body body = Bodies.peek(player);
        if (body == null || body.downed() || invulnerable(player)) return;
        float[] shares = new float[Part.COUNT];
        float total = 0;
        for (Part p : Part.ALL) {
            shares[p.ordinal()] = Injuries.bleed(body, p, Drugs.bleedFactor(body, p)) * BLEED_INTERVAL / 20f;
            total += shares[p.ordinal()];
        }
        if (!(total > 0)) return;
        for (int i = 0; i < Part.COUNT; i++) shares[i] /= total;
        DamagePipeline.hurtDirectly(player, Reconciler.settle(player), source(player, BLEEDING), shares, total);
    }

    /** Vanilla's natural regeneration clock and costs, filling the body by its own rules. */
    private static void regen(ServerPlayer player, State state) {
        Body body = Bodies.peek(player);
        FoodData food = player.getFoodData();
        boolean fast = food.getSaturationLevel() > 0 && food.getFoodLevel() >= 20;
        if (!MedicalConfig.naturalRegeneration() || body == null || body.downed() || !body.canRegen() || !fast && food.getFoodLevel() < 18) {
            state.regenTimer = 0;
            return;
        }
        if (++state.regenTimer < (fast ? 10 : 80)) return;
        state.regenTimer = 0;
        float exhaustion = fast ? Math.min(food.getSaturationLevel(), 6) : 6;
        body = Reconciler.settle(player);
        // Vanilla heals exhaustion / 6 health; a point of health is the body's total over max health in part points.
        float points = exhaustion / 6 * body.totalMax() / body.maxHealth();
        // What a bed does for treatment comes with the medical skills.
        if (Lying.is(player)) points *= (float) (double) MedicalConfig.value(MedicalConfig.BED_REGEN);
        float gained = body.regen(points, MedicalConfig.heavyRegenRate());
        if (gained <= 0) return;
        Bodies.apply(player, body);
        player.causeFoodExhaustion(exhaustion * Math.min(1, gained / points));
    }

    /**
     * Natural recovery for a non-player with a body, which has no food: as a player's when fed to 18 (vanilla's slow
     * clock, a point of health every 80 ticks), at no cost.
     */
    private static void recover(LivingEntity entity, State state) {
        Body body = Bodies.peek(entity);
        if (!MedicalConfig.naturalRegeneration() || body == null || body.downed() || !body.canRegen()) {
            state.regenTimer = 0;
            return;
        }
        if (++state.regenTimer < 80) return;
        state.regenTimer = 0;
        body = Reconciler.settle(entity);
        float points = body.totalMax() / body.maxHealth();
        if (Lying.is(entity)) points *= (float) (double) MedicalConfig.value(MedicalConfig.BED_REGEN);
        if (body.regen(points, MedicalConfig.heavyRegenRate()) > 0) Bodies.apply(entity, body);
    }

    private static void breath(ServerPlayer player, Body body, State state) {
        if (state.breathless > 0) {
            state.breathless--;
        } else if (player.isSprinting() && (body.heavy(Part.CHEST) || Injuries.debuff(body, Part.CHEST) > 0)) {
            if (++state.sprintTicks >= 20 * MedicalConfig.value(MedicalConfig.BREATHLESS_AFTER)) {
                state.sprintTicks = 0;
                state.breathless = 20 * MedicalConfig.value(MedicalConfig.BREATHLESS_FOR);
            }
        } else if (state.sprintTicks > 0) {
            state.sprintTicks--;
        }
        if (player.isSprinting() && !canSprint(player)) player.setSprinting(false);
    }

    /** The pain the player feels: their wounds', their illnesses' and what drugs give, less what drugs take away. */
    public static float pain(Body body) {
        float pain = Injuries.pain(body) + Suffering.pain(body) + Drugs.pain(body) - Drugs.painRelief(body);
        return Math.max(0, pain) * Math.max(0, 1 - Drugs.level(body, Drug.EffectTypes.NUMB, null));
    }

    /**
     * Whether the player may sprint as far as the body goes: not both legs disabled or one off, not out of breath, not badly
     * weakened by an illness. On one disabled leg they may, at a cost ({@link Limbs}).
     */
    public static boolean canSprint(LivingEntity player) {
        Body body = Bodies.peek(player);
        if (body == null) return true;
        if (Limbs.noLegs(body) || Drugs.exhausted(body) || Illnesses.level(body, Symptom.WEAKNESS) >= Symptom.BAD) return false;
        State state = STATES.get(player);
        return state == null || state.breathless <= 0;
    }

    /** Whether the player is out of breath now. */
    public static boolean breathless(LivingEntity player) {
        State state = STATES.get(player);
        return state != null && state.breathless > 0;
    }

    /** Puts the arm and leg debuffs on the player as the body now stands, the limp and the tremor too ({@link Limbs}). */
    public static void applyDebuffs(LivingEntity player) {
        Body body = Bodies.peek(player);
        if (body == null) return;
        float arms = penalty(body, Part.LEFT_ARM, MedicalConfig.ARM_HEAVY) + penalty(body, Part.RIGHT_ARM, MedicalConfig.ARM_HEAVY);
        float legs = penalty(body, Part.LEFT_LEG, MedicalConfig.LEG_HEAVY) + penalty(body, Part.RIGHT_LEG, MedicalConfig.LEG_HEAVY);
        hold(player.getAttribute(Attributes.ATTACK_SPEED), ARM_DEBUFF, -Math.min(0.9f, arms));
        hold(player.getAttribute(Attributes.MOVEMENT_SPEED), LEG_DEBUFF, -Math.min(0.9f, legs));
        boolean tired = player instanceof Player && Drugs.exhausted(body);
        hold(player.getAttribute(Attributes.MOVEMENT_SPEED), DRUGS, Drugs.level(body, Drug.EffectTypes.SPEED, null) - (tired ? 0.25f : 0));
        hold(player.getAttribute(Attributes.ATTACK_SPEED), DRUGS, Drugs.level(body, Drug.EffectTypes.ATTACK_SPEED, null) - (tired ? 0.3f : 0));
        Limbs.apply(player, body);
    }

    /**
     * What one part takes off: the heavy share if it is heavily hurt (a disabled part is) or has a wound with a debuff of
     * its own, times the worst such wound's multiplier (a fracture doubles it).
     */
    static float penalty(Body body, Part part, MedicalConfig.Setting<Double> heavy) {
        if ((part == Part.LEFT_LEG || part == Part.RIGHT_LEG) && Drugs.active(body, Drug.EffectTypes.IGNORE_LEGS)) return 0;
        float m = Injuries.debuff(body, part);
        double base = body.heavy(part) || body.disabled(part) || m > 0 ? MedicalConfig.value(heavy) : 0;
        return (float) (base * Math.max(1, m));
    }

    /** Keeps the attribute down (or up) by {@code amount}, a share of it; 0 takes the modifier off. */
    public static void hold(@Nullable AttributeInstance attribute, ResourceLocation id, float amount) {
        if (attribute == null) return;
        AttributeModifier current = attribute.getModifier(id);
        if (amount == 0) {
            if (current != null) attribute.removeModifier(id);
        } else if (current == null || current.amount() != amount) {
            attribute.addOrUpdateTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    /** What the player's food exhaustion is multiplied by: the abdomen's hunger. 1 for a body with a sound abdomen. */
    public static float hungerFactor(Player player) {
        Body body = Bodies.peek(player);
        if (body == null || player.level().isClientSide) return 1;
        float m = Injuries.debuff(body, Part.ABDOMEN);
        double factor = body.disabled(Part.ABDOMEN) ? MedicalConfig.value(MedicalConfig.ABDOMEN_DISABLED_HUNGER)
                : body.heavy(Part.ABDOMEN) || m > 0 ? MedicalConfig.value(MedicalConfig.ABDOMEN_HEAVY_HUNGER) : 1;
        return (float) (1 + (factor - 1) * Math.max(1, m));
    }

    /** The last tick of eating, just before the food lands: what the player had. */
    @SubscribeEvent
    static void eating(LivingEntityUseItemEvent.Tick event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getItem().getFoodProperties(player) == null) return;
        State state = state(player);
        state.foodBefore = player.getFoodData().getFoodLevel();
        state.saturationBefore = player.getFoodData().getSaturationLevel();
    }

    /** With the abdomen disabled, or nauseous, eating gives only part of what it would (half). */
    @SubscribeEvent
    static void eaten(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        State state = STATES.get(player);
        if (state == null || state.foodBefore < 0) return;
        int before = state.foodBefore;
        state.foodBefore = -1;
        Body body = Bodies.peek(player);
        if (body == null) return;
        float share = (body.disabled(Part.ABDOMEN) ? (float) (double) MedicalConfig.value(MedicalConfig.ABDOMEN_DISABLED_FOOD) : 1)
                * Suffering.foodShare(body);
        if (share >= 1) return;
        FoodData food = player.getFoodData();
        int gained = food.getFoodLevel() - before;
        float saturationGained = food.getSaturationLevel() - state.saturationBefore;
        if (gained > 0) food.setFoodLevel(before + Math.round(gained * share));
        if (saturationGained > 0) food.setSaturation(state.saturationBefore + saturationGained * share);
    }

    private static State state(LivingEntity player) {
        return STATES.computeIfAbsent(player, p -> new State());
    }

    static DamageSource source(LivingEntity player, ResourceKey<DamageType> type) {
        return new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type));
    }
}
