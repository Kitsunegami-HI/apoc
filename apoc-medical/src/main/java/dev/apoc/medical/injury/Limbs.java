package dev.apoc.medical.injury;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.body.Wound;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.Drugs;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Disabled arms and legs (#112), on the server. They still count as heavily hurt ({@link Conditions}); on top of that:
 *
 * <ul>
 *   <li><b>Limp</b>: one disabled leg slows the player as vanilla's slowness at {@code limpOneLeg} (I). They can still
 *       sprint and jump, but each jump and each second of sprinting strains the leg: {@code strainDamage} to it, which
 *       goes on to the trunk as any hit on an empty leg does, and {@code strainPain} on it.</li>
 *   <li><b>Crawling</b>: both legs disabled, the player crawls as a downed one does ({@link Body#cannotStand}; the pose is
 *       held with the downed crawl, {@code dev.apoc.medical.downed.Downed#crawl}) without being downed: they may do
 *       everything else. A painkiller at work lets them stand and walk at {@code limpBothLegs} (III). Either way no
 *       sprinting and no jumping.</li>
 *   <li><b>Tremor</b>: a disabled arm weakens the player as vanilla's weakness with mining fatigue at
 *       {@code tremorOneArm} (I), both at {@code tremorBothArms} (IV). The hand on a disabled arm may let go of what it
 *       holds: the main hand on an attack (the blow does not land), the off hand when used (raising a shield, placing or
 *       using what it holds), at {@code dropOneArm}, or {@code dropBothArms} with both arms disabled.</li>
 *   <li><b>Off</b> ({@link Severed}): a leg that has come off leaves the player crawling, painkiller or not. An arm that has
 *       does not tremble, being gone; the other does as if both were disabled, if it is.</li>
 *   <li>A wound with a grade on a disabled limb (an unsplinted fracture) puts that limb's limp or tremor a level up.</li>
 * </ul>
 *
 * The effects are attribute modifiers as strong as vanilla's, not potion effects (design doc, medical, principle 3):
 * milk does not take them off.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Limbs {
    /** The limp: on walking speed. */
    public static final ResourceLocation LIMP = ApocMedical.id("limp");
    /** The tremor: on attack damage, attack speed and block breaking speed. */
    public static final ResourceLocation TREMOR = ApocMedical.id("tremor");
    /** No jumping on two disabled legs or without one, crawling or not. */
    public static final ResourceLocation NO_JUMP = ApocMedical.id("legs_disabled_no_jump");
    /** A jump or a sprint on a disabled leg: in {@code #apoc_medical:lingering}, so it is no new hit on a lethal wound. */
    public static final ResourceKey<DamageType> STRAIN = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("strain"));
    /** The noise a fractured leg shifting makes on jumping or falling ({@link NoiseEvent}). */
    public static final ResourceLocation FRACTURE_NOISE = ApocMedical.id("fracture");
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocMedical.MODID);
    private static final Supplier<SoundEvent> FRACTURE_STRAIN = SOUNDS.register("fracture_strain",
            () -> SoundEvent.createVariableRangeEvent(ApocMedical.id("fracture_strain")));
    /** Vanilla's per level: slowness on walking speed, weakness on attack damage, mining fatigue on attack speed. */
    static final double SLOWNESS = 0.15, WEAKNESS = 4, FATIGUE_ATTACK = 0.1;

    /** Ticks of sprinting on a disabled leg since its last strain, per player. Not saved. */
    private static final Map<ServerPlayer, int[]> SPRINTING = Collections.synchronizedMap(new WeakHashMap<>());

    private Limbs() {}

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }

    /** Both legs disabled and nothing dulling the pain enough to stand on them, or a leg off: the player crawls. */
    public static boolean cannotStand(Body body) {
        return legOff(body) || noLegs(body) && !(Drugs.painRelief(body) > 0) && !Drugs.active(body, Drug.EffectTypes.NUMB);
    }

    /** No legs to run or jump on: both disabled, or one off. */
    static boolean noLegs(Body body) {
        return legOff(body) || body.disabled(Part.LEFT_LEG) && body.disabled(Part.RIGHT_LEG) && !Drugs.active(body, Drug.EffectTypes.IGNORE_LEGS);
    }

    private static boolean legOff(Body body) {
        return body.severed(Part.LEFT_LEG) || body.severed(Part.RIGHT_LEG);
    }

    /**
     * The limp's slowness level: 0 with no disabled leg, and while crawling (the crawl is slow enough); otherwise
     * {@code limpOneLeg} or {@code limpBothLegs}, a level up for a graded wound (a fracture) on a disabled leg.
     */
    public static int limp(Body body) {
        boolean left = body.disabled(Part.LEFT_LEG), right = body.disabled(Part.RIGHT_LEG);
        if (!left && !right || cannotStand(body) || Drugs.active(body, Drug.EffectTypes.IGNORE_LEGS)) return 0;
        int level = MedicalConfig.value(left && right ? MedicalConfig.LIMP_BOTH_LEGS : MedicalConfig.LIMP_ONE_LEG);
        return level > 0 ? level + grade(body, Part.LEFT_LEG, Part.RIGHT_LEG) : 0;
    }

    /**
     * The tremor's level, weakness and mining fatigue alike: 0 with no disabled arm, else {@code tremorOneArm} or
     * {@code tremorBothArms}, a level up for a graded wound (a fracture) on a disabled arm.
     */
    public static int tremor(Body body) {
        if (Drugs.active(body, Drug.EffectTypes.CALM)) return 0;
        boolean left = body.disabled(Part.LEFT_ARM), right = body.disabled(Part.RIGHT_ARM);
        // Only an arm that is there trembles.
        if (!(left && !body.severed(Part.LEFT_ARM)) && !(right && !body.severed(Part.RIGHT_ARM))) return 0;
        int level = left && right ? MedicalConfig.value(MedicalConfig.TREMOR_BOTH_ARMS) : MedicalConfig.value(MedicalConfig.TREMOR_ONE_ARM);
        return level > 0 ? level + grade(body, Part.LEFT_ARM, Part.RIGHT_ARM) : 0;
    }

    /** The most a graded wound on a disabled one of the two puts up: once, however many there are. */
    private static int grade(Body body, Part a, Part b) {
        int grade = 0;
        if (body.disabled(a)) grade = Injuries.grade(body, a);
        if (body.disabled(b)) grade = Math.max(grade, Injuries.grade(body, b));
        return grade;
    }

    /** Vanilla's mining fatigue on breaking speed at {@code level} (1: 0.3, 2: 0.09, 3: 0.0027, then 0.00081). */
    static float miningFactor(int level) {
        return switch (level) {
            case 0 -> 1;
            case 1 -> 0.3f;
            case 2 -> 0.09f;
            case 3 -> 0.0027f;
            default -> 8.1e-4f;
        };
    }

    /**
     * Puts the limp, the tremor and the ban on jumping on the player as the body now stands, and works out whether they
     * can stand (sent to clients when it changes). Called with the other debuffs ({@link Conditions#applyDebuffs}).
     */
    static void apply(LivingEntity player, Body body) {
        boolean cannotStand = cannotStand(body);
        if (cannotStand != body.cannotStand()) {
            body.setCannotStand(cannotStand);
            Bodies.sync(player);
        }
        int limp = limp(body), tremor = tremor(body);
        hold(player, Attributes.MOVEMENT_SPEED, LIMP, -Math.min(1, SLOWNESS * limp), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        hold(player, Attributes.ATTACK_DAMAGE, TREMOR, -WEAKNESS * tremor, AttributeModifier.Operation.ADD_VALUE);
        hold(player, Attributes.ATTACK_SPEED, TREMOR, -Math.min(1, FATIGUE_ATTACK * tremor), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        hold(player, Attributes.BLOCK_BREAK_SPEED, TREMOR, miningFactor(tremor) - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        hold(player, Attributes.JUMP_STRENGTH, NO_JUMP, noLegs(body) ? -1 : 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        Severed.tick(player, body);
    }

    private static void hold(LivingEntity player, Holder<Attribute> attribute, ResourceLocation id, double amount, AttributeModifier.Operation op) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) return;
        AttributeModifier current = instance.getModifier(id);
        if (amount == 0) {
            if (current != null) instance.removeModifier(id);
        } else if (current == null || current.amount() != amount) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
        }
    }

    /** Every tick, from {@link Conditions}: each second of sprinting on a disabled leg strains it. */
    static void sprint(ServerPlayer player, Body body) {
        if (!player.isSprinting() || !body.disabled(Part.LEFT_LEG) && !body.disabled(Part.RIGHT_LEG)) return;
        int[] ticks = SPRINTING.computeIfAbsent(player, p -> new int[1]);
        if (++ticks[0] < 20) return;
        ticks[0] = 0;
        strain(player);
    }

    /** A jump on a disabled leg strains it. Vanilla jumps a player on the server when their move shows one. */
    @SubscribeEvent
    static void jumped(LivingEvent.LivingJumpEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) strain(player);
    }

    /**
     * One strain on disabled legs or legs with an unsplinted fracture: {@code strainDamage} booked on them and
     * {@code strainPain} added. Fractured legs also make a bone-shift sound and post a {@link NoiseEvent}. A splinted
     * fracture is no strain (the lead, 2026-12-19: once treated it only hurts and makes falls worse). Public for GameTests.
     */
    public static void strain(ServerPlayer player) {
        Body body = Bodies.peek(player);
        if (body == null || body.downed() || body.fainted() || player.getAbilities().invulnerable || player.isDeadOrDying()) return;
        if (Drugs.active(body, Drug.EffectTypes.IGNORE_LEGS)) return;
        float leftFrac = fractureFactor(body, Part.LEFT_LEG, 1f, 0f);
        float rightFrac = fractureFactor(body, Part.RIGHT_LEG, 1f, 0f);
        float leftFactor = body.severed(Part.LEFT_LEG) ? 0f : body.disabled(Part.LEFT_LEG) ? 1f : leftFrac;
        float rightFactor = body.severed(Part.RIGHT_LEG) ? 0f : body.disabled(Part.RIGHT_LEG) ? 1f : rightFrac;
        float sum = leftFactor + rightFactor;
        if (sum <= 0) return;
        float[] shares = new float[Part.COUNT];
        if (leftFactor > 0) shares[Part.LEFT_LEG.ordinal()] = leftFactor / sum;
        if (rightFactor > 0) shares[Part.RIGHT_LEG.ordinal()] = rightFactor / sum;
        float damage = (float) (double) MedicalConfig.value(MedicalConfig.STRAIN_DAMAGE) * Math.max(leftFactor, rightFactor);
        DamagePipeline.hurtDirectly(player, Reconciler.settle(player), Conditions.source(player, STRAIN), shares, damage);
        if (player.isDeadOrDying()) return;
        addStrainPain(body, leftFactor, rightFactor);
        fractureNoise(player, Math.max(leftFrac, rightFrac));
    }

    /** Falling on fractured legs, splinted or not (splinted, less), multiplies fall damage, adds pain, and makes noise. */
    @SubscribeEvent
    static void fall(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !event.getSource().is(DamageTypeTags.IS_FALL)
                || !(event.getAmount() > 0) || !Subsystem.FRACTURES.on() || player.getAbilities().invulnerable) return;
        Body body = Bodies.peek(player);
        if (body == null || body.downed() || body.fainted()) return;
        float leftFrac = fractureFactor(body, Part.LEFT_LEG, 1f, 0.4f);
        float rightFrac = fractureFactor(body, Part.RIGHT_LEG, 1f, 0.4f);
        float fracMax = Math.max(leftFrac, rightFrac);
        if (fracMax <= 0) return;
        float mult = 1f + (float) (MedicalConfig.value(MedicalConfig.FRACTURE_FALL_FACTOR) - 1.0) * fracMax;
        event.setAmount(event.getAmount() * mult);
        addStrainPain(body, leftFrac, rightFrac);
        fractureNoise(player, fracMax);
    }

    private static float fractureFactor(Body body, Part leg, float untreated, float treated) {
        if (!Subsystem.FRACTURES.on() || Injuries.ignoresFracture(body, leg)) return 0f;
        Wound fracture = body.wound(leg, Injuries.FRACTURE);
        return fracture == null ? 0f : fracture.treated() ? treated : untreated;
    }

    private static void addStrainPain(Body body, float leftFactor, float rightFactor) {
        Injury pain = Injuries.get(Injuries.PAIN);
        float points = (float) (double) MedicalConfig.value(MedicalConfig.STRAIN_PAIN);
        if (pain == null || !(pain.effects().pain() > 0) || !(points > 0)) return;
        if (leftFactor > 0) body.deepenWound(Part.LEFT_LEG, Injuries.PAIN, points * leftFactor / pain.effects().pain());
        if (rightFactor > 0) body.deepenWound(Part.RIGHT_LEG, Injuries.PAIN, points * rightFactor / pain.effects().pain());
    }

    private static void fractureNoise(ServerPlayer player, float factor) {
        if (factor <= 0) return;
        player.level().playSound(null, player.blockPosition(), FRACTURE_STRAIN.get(), SoundSource.PLAYERS,
                0.7f, 0.9f + 0.2f * player.getRandom().nextFloat());
        NoiseEvent.post(player.serverLevel(), player.position(),
                (float) (factor * MedicalConfig.value(MedicalConfig.FRACTURE_LOUDNESS)), FRACTURE_NOISE, player);
    }

    /** The arm behind a hand, by the player's main hand setting. */
    public static Part arm(Player player, InteractionHand hand) {
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        return arm == HumanoidArm.RIGHT ? Part.RIGHT_ARM : Part.LEFT_ARM;
    }

    /** The chance that the hand on {@code arm} lets go when used: none unless that arm is disabled, and there. */
    public static float dropChance(Body body, Part arm) {
        if (!body.disabled(arm) || body.severed(arm) || Drugs.active(body, Drug.EffectTypes.CALM)) return 0;
        boolean both = body.disabled(Part.LEFT_ARM) && body.disabled(Part.RIGHT_ARM);
        return (float) (double) MedicalConfig.value(both ? MedicalConfig.DROP_BOTH_ARMS : MedicalConfig.DROP_ONE_ARM);
    }

    /** A trembling main hand may let go of its weapon as it strikes: the blow does not land. */
    @SubscribeEvent
    static void attack(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && slips(player, InteractionHand.MAIN_HAND)) event.setCanceled(true);
    }

    /** A trembling off hand may let go of what it holds as it is used (a shield raised, a potion drunk, a rocket fired). */
    @SubscribeEvent
    static void useItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getHand() == InteractionHand.OFF_HAND && event.getEntity() instanceof ServerPlayer player && slips(player, InteractionHand.OFF_HAND)) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    /** The same for what the off hand holds when used on a block (a torch placed). */
    @SubscribeEvent
    static void useOnBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() == InteractionHand.OFF_HAND && event.getEntity() instanceof ServerPlayer player && slips(player, InteractionHand.OFF_HAND)) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    /** Rolls whether the hand lets go; if it does, what it holds falls to the ground and the player is told. */
    static boolean slips(ServerPlayer player, InteractionHand hand) {
        Body body = Bodies.peek(player);
        ItemStack held = player.getItemInHand(hand);
        if (body == null || held.isEmpty()) return false;
        float chance = dropChance(body, arm(player, hand));
        if (!(chance > 0) || player.getRandom().nextFloat() >= chance) return false;
        player.setItemInHand(hand, ItemStack.EMPTY);
        player.drop(held, true, true);
        player.displayClientMessage(Component.translatable("apoc_medical.tremor.dropped"), true);
        return true;
    }
}
