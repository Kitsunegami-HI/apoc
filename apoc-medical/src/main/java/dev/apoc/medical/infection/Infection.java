package dev.apoc.medical.infection;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.Dose;
import dev.apoc.medical.body.HitLocation;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.damage.Hits;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.injury.Bleeding;
import dev.apoc.medical.injury.Conditions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The infection (design doc, medical: the infection; decision 43). One clock on the body, from the infecting hit on:
 *
 * <ol>
 *   <li>the window, in which a disinfectant or an antibiotic ends it ({@link #clean});</li>
 *   <li>a quiet while, then four stages as long as each other: nothing, a fever (slow), wasting (health lost all the
 *       time), failing (slower, weaker, no sprinting);</li>
 *   <li>death, and one of the infected gets up where the player fell.</li>
 * </ol>
 *
 * <p>An inhibitor stops it at any time, and leaves the player a carrier: the next infection starts at the first stage,
 * past the window. A purifying core ends it and the carrying. A charm in effect takes the next infection on itself.
 *
 * <p>The player is told none of this: only what they feel shows (decision 47, {@link #symptoms}).
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Infection {
    /** What the infection deals while wasting, and the death it ends in: whoever dies of it turns. */
    public static final ResourceKey<DamageType> INFECTION = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("infection"));
    /** What the player feels: nothing, though they may well be infected; or one of the last three stages. */
    public static final int NONE = 0, FEVER = 1, WASTING = 2, FAILING = 3;
    private static final int STAGES = 4;
    private static final ResourceLocation DEBUFF = ApocMedical.id("infection");

    private Infection() {}

    // --- catching it

    /** A hit about to be booked: rolls whether it infects. Before the hit's own wounds, so a bite's own bleed is no open wound. */
    public static void exposed(ServerPlayer player, Body body, DamageSource source, Hits.Hit hit) {
        if (!Subsystem.INFECTION.on() || player.isCreative() || player.isSpectator()) return;
        if (player.getRandom().nextFloat() < chance(body, source, hit.part(), hit.through())) infect(player, body);
    }

    /**
     * How likely a hit on {@code part} is to infect: one of the infected's ({@code #apoc:infected}) bite
     * ({@code #apoc:bite}), likelier on a bleeding part; or, on a bleeding part alone, any other melee hit of theirs, by
     * how badly it bleeds. Times the share of the hit the part's armour let {@code through}.
     */
    public static float chance(Body body, DamageSource source, Part part, float through) {
        Entity attacker = source.getEntity();
        if (attacker == null || attacker != source.getDirectEntity() || !attacker.getType().is(ApocTags.Entities.INFECTED)) return 0;
        Bleeding bleeding = Bleeding.on(body, part);
        double chance;
        if (source.is(ApocTags.DamageTypes.BITE)) {
            chance = MedicalConfig.value(MedicalConfig.BITE_CHANCE);
            if (bleeding != Bleeding.NONE) chance *= MedicalConfig.value(MedicalConfig.OPEN_WOUND_FACTOR);
        } else {
            chance = switch (bleeding) {
                case NONE -> 0;
                case LIGHT -> MedicalConfig.value(MedicalConfig.LIGHT_BLEED_CHANCE);
                case HEAVY -> MedicalConfig.value(MedicalConfig.HEAVY_BLEED_CHANCE);
            };
        }
        return (float) (chance * through);
    }

    /** Infects the player, unless they are already or a charm takes it; whether it did. */
    public static boolean infect(ServerPlayer player, Body body) {
        if (body.infected()) return false;
        if (warded(body)) {
            player.level().playSound(null, player.blockPosition(), SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 1, 1);
            return false;
        }
        body.setInfection(body.carrier() ? onset() : 0);
        return true;
    }

    /** Whether a charm is in effect; it is used up. */
    private static boolean warded(Body body) {
        for (Dose dose : body.drugs()) {
            Drug drug = Drugs.get(dose.drug());
            if (drug == null || !drug.has(Drug.EffectTypes.WARD_INFECTION) || drug.curve().strength(dose.age()) <= 0) continue;
            body.drugs().remove(dose);
            return true;
        }
        return false;
    }

    // --- getting rid of it

    /** A disinfectant's or an antibiotic's work: ends the infection within the window, does nothing after. */
    public static void clean(Body body) {
        if (body.infected() && body.infection() < window()) body.setInfection(Body.NOT_INFECTED);
    }

    /** An inhibitor's work: stops the infection and makes a carrier of the player. */
    public static void suppress(Body body) {
        if (!body.infected()) return;
        body.setInfection(Body.NOT_INFECTED);
        body.setCarrier(true);
    }

    /** A purifying core's work: ends the infection at any stage, and the carrying. */
    public static void cure(Body body) {
        body.setInfection(Body.NOT_INFECTED);
        body.setCarrier(false);
    }

    // --- what it does

    /** How long a disinfectant or an antibiotic still helps, in ticks. */
    public static int window() {
        return 20 * MedicalConfig.value(MedicalConfig.WINDOW_SECONDS);
    }

    /** When the first stage begins. */
    public static int onset() {
        return window() + 20 * MedicalConfig.value(MedicalConfig.INCUBATION_SECONDS);
    }

    /** When it kills. */
    public static int end() {
        return onset() + STAGES * stage();
    }

    /** How long each stage lasts. */
    public static int stage() {
        return 20 * MedicalConfig.value(MedicalConfig.STAGE_SECONDS);
    }

    /** The stage it is in, 1–4; 0 for none yet. */
    public static int stageOf(Body body) {
        return body.infection() < onset() ? 0 : Math.min(STAGES, 1 + (body.infection() - onset()) / stage());
    }

    /** What the player feels of it: {@link #NONE} until the second stage, then {@link #FEVER}, {@link #WASTING}, {@link #FAILING}. */
    public static int symptoms(Body body) {
        return body.infected() ? Math.max(NONE, stageOf(body) - 1) : NONE;
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Body body = Bodies.peek(player);
            if (body != null && !player.isDeadOrDying()) tick(player, body);
        }
    }

    /** One tick of it. Public for GameTests, which run the clock by hand. */
    public static void tick(ServerPlayer player, Body body) {
        if (!Subsystem.INFECTION.on()) body.setInfection(Body.NOT_INFECTED);
        if (body.infected() && !player.getAbilities().invulnerable) {
            body.setInfection(body.infection() + 1);
            if (body.infection() >= end()) {
                DamagePipeline.kill(player, source(player));
                return;
            }
            // Not while downed: then the downed clock is the bleeding.
            if (symptoms(body) >= WASTING && body.infection() % 20 == 0 && !body.downed()) {
                DamagePipeline.hurtDirectly(player, Reconciler.settle(player), source(player), HitLocation.WHOLE_BODY,
                        (float) (double) MedicalConfig.value(MedicalConfig.WASTING_DAMAGE));
                if (player.isDeadOrDying()) return;
            }
        }
        int symptoms = symptoms(body);
        float weak = symptoms == FAILING ? (float) -MedicalConfig.value(MedicalConfig.FAILING_WEAKNESS) : 0;
        float slow = symptoms == NONE ? 0 : symptoms == FAILING ? weak : (float) -MedicalConfig.value(MedicalConfig.FEVER_SLOWNESS);
        Conditions.hold(player.getAttribute(Attributes.MOVEMENT_SPEED), DEBUFF, slow);
        Conditions.hold(player.getAttribute(Attributes.ATTACK_DAMAGE), DEBUFF, weak);
        Conditions.hold(player.getAttribute(Attributes.ATTACK_SPEED), DEBUFF, weak);
        Conditions.hold(player.getAttribute(Attributes.BLOCK_BREAK_SPEED), DEBUFF, weak);
    }

    /** Whoever dies of it turns: one of the infected gets up where they fell. Without any (no mod adds them), nothing does. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void turn(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !event.getSource().is(INFECTION)) return;
        BuiltInRegistries.ENTITY_TYPE.getRandomElementOf(ApocTags.Entities.INFECTED, player.getRandom())
                .ifPresent(type -> rise(type.value(), player));
    }

    /** Spawned as an event, as hordes are, so apoc-mobs' infected come up awake. */
    private static <T extends Entity> void rise(EntityType<T> type, ServerPlayer player) {
        type.spawn(player.serverLevel(), e -> e.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0),
                player.blockPosition(), MobSpawnType.EVENT, false, false);
    }

    private static DamageSource source(ServerPlayer player) {
        return new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(INFECTION));
    }
}
