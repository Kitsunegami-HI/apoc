package dev.apoc.medical.radiation;

import dev.apoc.lib.service.RadiationQuery;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.damage.DamagePipeline;
import dev.apoc.medical.drug.Drug;
import dev.apoc.medical.drug.Drugs;
import dev.apoc.medical.drug.Lying;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Radiation (design doc, medical: M2.5): a dose that only ever adds up, never felt as it is taken, where there is any
 * ({@link RadiationQuery}, apoc-facility's). Past each of three marks the player is sicker, with what being data
 * ({@code illness/radiation.json}); past the fourth they die. A suit ({@link HazmatItem}) keeps it out, iodine taken
 * beforehand half of it, and other drugs take some of it out again.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Radiation {
    /** The dose, among the body's ({@link Body#doses}), and the illness it makes. */
    public static final ResourceLocation RADIATION = ApocMedical.id("radiation");
    public static final ResourceKey<DamageType> DEATH = ResourceKey.create(Registries.DAMAGE_TYPE, RADIATION);

    private Radiation() {}

    /** {@code player} is where they would take {@code dose}: they take what their suit and any iodine let through. */
    public static void expose(ServerPlayer player, float dose) {
        if (!Subsystem.RADIATION.on() || player.getAbilities().invulnerable || !(dose > 0)) return;
        Body body = Bodies.of(player);
        float taken = dose * HazmatItem.leak(player) * (1 - Math.min(1, Drugs.level(body, Drug.EffectTypes.BLOCK_RADIATION, null)));
        if (taken > 0) body.addDose(RADIATION, taken);
    }

    public static float dose(Body body) {
        return body.doses().getOrDefault(RADIATION, 0f);
    }

    /** Takes {@code amount} of the dose out. */
    public static void purge(Body body, float amount) {
        body.setDose(RADIATION, dose(body) - amount);
    }

    /** How sick of it the body is: 1–3, 0 for not yet or suppressed by a rad kit. */
    public static int stage(Body body) {
        if (Drugs.level(body, Drug.EffectTypes.SUPPRESS_RADIATION, null) >= 0.5f) return 0;
        float dose = dose(body);
        if (dose <= 0) return 0;
        if (dose >= MedicalConfig.value(MedicalConfig.DOSE_SEVERE)) return 3;
        if (dose >= MedicalConfig.value(MedicalConfig.DOSE_BAD)) return 2;
        return dose >= MedicalConfig.value(MedicalConfig.DOSE_SICK) ? 1 : 0;
    }

    /** Whether {@code drug} can only be given to someone lying on a surgery bed, and {@code patient} is not. */
    public static boolean needsBed(LivingEntity patient, Drug drug) {
        return drug.has(Drug.EffectTypes.DRIP) && !Lying.is(patient);
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 0) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Body body = Bodies.peek(player);
            if (body != null && !player.isDeadOrDying()) second(player, body, RadiationQuery.get().at(player.serverLevel(), player.position()));
        }
    }

    /** One second of where they would take {@code around}, and of the dose they carry. Public for GameTests, which run the clock by hand. */
    public static void second(ServerPlayer player, Body body, double around) {
        if (!Subsystem.RADIATION.on()) body.setDose(RADIATION, 0);
        expose(player, (float) around);
        if (!(dose(body) > 0) || dose(body) < MedicalConfig.value(MedicalConfig.DOSE_LETHAL)
                || Drugs.level(body, Drug.EffectTypes.SUPPRESS_RADIATION, null) >= 0.5f || player.getAbilities().invulnerable) return;
        DamagePipeline.kill(player, new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(DEATH)));
    }
}
