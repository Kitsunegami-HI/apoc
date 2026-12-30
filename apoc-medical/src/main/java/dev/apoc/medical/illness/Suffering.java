package dev.apoc.medical.illness;

import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.body.HitLocation;
import dev.apoc.medical.body.Part;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.damage.Reconciler;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.injury.Conditions;
import dev.apoc.medical.injury.Injuries;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.food.FoodData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** What symptoms do to a player, whichever illness they come from. What is only seen is the client's. */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Suffering {
    /** What symptoms deal: vomiting, a faltering heart. */
    public static final ResourceKey<DamageType> ILLNESS = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("illness"));
    private static final ResourceLocation DEBUFF = ApocMedical.id("illness");
    /** On average how often they strike, in ticks. */
    private static final int VOMIT_EVERY = 600, FALTER_EVERY = 400, COUGH_EVERY = 400, BLEED_EVERY = 400;

    /** The noise a cough makes ({@link NoiseEvent}), for apoc-raid's heat and apoc-mobs' hearing. */
    public static final ResourceLocation COUGH_NOISE = ApocMedical.id("cough");
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, ApocMedical.MODID);
    private static final Supplier<SoundEvent> COUGH = SOUNDS.register("cough", () -> SoundEvent.createVariableRangeEvent(COUGH_NOISE));

    private Suffering() {}

    public static void register(IEventBus modBus) {
        SOUNDS.register(modBus);
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Body body = Bodies.peek(player);
            if (body != null && !player.isDeadOrDying()) tick(player, body);
        }
    }

    /** One tick of being ill. Public for GameTests, which run the clock by hand. */
    public static void tick(ServerPlayer player, Body body) {
        boolean suffers = !player.getAbilities().invulnerable;
        if (!Subsystem.ILLNESS.on()) List.copyOf(body.illnesses().keySet()).forEach(id -> body.setIllness(id, -1));
        else if (suffers) Illnesses.tick(body);
        Map<Symptom, Integer> felt = Illnesses.symptoms(body);
        weaken(player, felt.getOrDefault(Symptom.WEAKNESS, 0));
        float frailty = felt.containsKey(Symptom.FRAILTY) ? (float) -MedicalConfig.value(MedicalConfig.FRAILTY) : 0;
        Conditions.hold(player.getAttribute(Attributes.MAX_HEALTH), DEBUFF, frailty);
        if (!suffers) return;
        if (player.tickCount % 20 == 0) {
            float hunger = 0.02f * Illnesses.stage(body, Illnesses.WITHDRAWAL);
            if (Drugs.exhausted(body)) hunger += 0.05f;
            if (hunger > 0) player.causeFoodExhaustion(hunger);
        }
        if (felt.getOrDefault(Symptom.NAUSEA, 0) >= Symptom.BAD && player.getRandom().nextInt(VOMIT_EVERY) == 0) vomit(player);
        if (felt.containsKey(Symptom.BLEEDING) && Subsystem.BLEEDING.on() && player.getRandom().nextInt(BLEED_EVERY) == 0) {
            body.addWound(HitLocation.weighted(player.getRandom()), Injuries.LIGHT_BLEED, 1);
        }
        int cough = felt.getOrDefault(Symptom.COUGH, 0);
        if (cough > 0 && player.getRandom().nextInt(COUGH_EVERY) == 0) cough(player, cough);
        if (felt.containsKey(Symptom.PALPITATIONS) && !player.isDeadOrDying() && player.getRandom().nextInt(FALTER_EVERY) == 0) falter(player);
    }

    private static void weaken(ServerPlayer player, int weakness) {
        float bad = weakness >= Symptom.BAD ? (float) -MedicalConfig.value(MedicalConfig.BAD_WEAKNESS) : 0;
        float slow = weakness == 0 ? 0 : weakness >= Symptom.BAD ? bad : (float) -MedicalConfig.value(MedicalConfig.WEAKNESS);
        Conditions.hold(player.getAttribute(Attributes.MOVEMENT_SPEED), DEBUFF, slow);
        Conditions.hold(player.getAttribute(Attributes.ATTACK_DAMAGE), DEBUFF, bad);
        Conditions.hold(player.getAttribute(Attributes.ATTACK_SPEED), DEBUFF, bad);
        Conditions.hold(player.getAttribute(Attributes.BLOCK_BREAK_SPEED), DEBUFF, bad);
    }

    /** Some food lost, the saturation gone, a point off the abdomen. */
    public static void vomit(ServerPlayer player) {
        FoodData food = player.getFoodData();
        food.setFoodLevel(Math.max(0, food.getFoodLevel() - 4));
        food.setSaturation(0);
        DamagePipeline.hurtDirectly(player, Reconciler.settle(player), source(player), HitLocation.only(Part.ABDOMEN), 1);
    }

    /** Heard by whoever is near, and by what hunts by ear: a bad cough twice as far. */
    public static void cough(ServerPlayer player, int level) {
        player.level().playSound(null, player.blockPosition(), COUGH.get(), SoundSource.PLAYERS, 1, 0.95f + 0.1f * player.getRandom().nextFloat());
        NoiseEvent.post(player.serverLevel(), player.position(), (float) (level * MedicalConfig.value(MedicalConfig.COUGH_LOUDNESS)), COUGH_NOISE, player);
    }

    /** A point and a half off the chest. */
    public static void falter(ServerPlayer player) {
        DamagePipeline.hurtDirectly(player, Reconciler.settle(player), source(player), HitLocation.only(Part.CHEST), 1.5f);
    }

    /** What eating gives: half while nauseous. */
    public static float foodShare(Body body) {
        return Illnesses.level(body, Symptom.NAUSEA) > 0 ? 0.5f : 1;
    }

    /** What aches add to the pain: as much as a lighter wound does, or as several; burning skin, as bad ones do. */
    public static float pain(Body body) {
        if (Illnesses.level(body, Symptom.BURNING_SKIN) > 0) return 3;
        return switch (Illnesses.level(body, Symptom.ACHES)) {
            case 0 -> 0;
            case Symptom.MILD -> 1;
            default -> 3;
        };
    }

    private static DamageSource source(ServerPlayer player) {
        return new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ILLNESS));
    }
}
