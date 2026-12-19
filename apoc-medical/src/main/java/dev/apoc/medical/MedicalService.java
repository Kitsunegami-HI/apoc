package dev.apoc.medical;

import dev.apoc.lib.service.MedicalApi;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.injury.Injuries;
import dev.apoc.medical.downed.Downed;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * apoc-medical's side of the lib's {@link MedicalApi}: the downed mark; injuries, which go on a part of the body (the
 * part the last hit landed on, else the chest; see {@link Injuries#partFor}) and do what the injury data says; doses,
 * kept on the body. Players have bodies, and so do the non-players in {@code #apoc_medical:has_body}; for anything else
 * the caller's fallback applies, as it would without apoc-medical.
 */
final class MedicalService implements MedicalApi {
    @Override
    public boolean isDowned(LivingEntity entity) {
        return Bodies.has(entity) && Downed.is(entity);
    }

    /** Out cold: in a dying coma, or blacked out (lib 1.25.0). */
    @Override
    public boolean isOut(LivingEntity entity) {
        return Bodies.has(entity) && Downed.out(entity);
    }

    /** Held: a death called off, waiting to be rescued (lib 1.27.0). On the server, where the mark is kept. */
    @Override
    public boolean isHeld(LivingEntity entity) {
        return Bodies.has(entity) && Downed.held(entity);
    }

    /** Brought round aboard: up, heavily hurt, no lethal wound (lib 1.27.0). */
    @Override
    public void release(LivingEntity entity) {
        if (!entity.level().isClientSide() && Bodies.has(entity) && Downed.held(entity)) Downed.release(entity);
    }

    /** On a surgery bed: riding its seat (lib 1.31.0). Either side. */
    @Override
    public boolean onSurgeryBed(LivingEntity entity) {
        return dev.apoc.medical.drug.Lying.is(entity);
    }

    /** The surgery bed at {@code pos}, either half: its head, its way, whether somebody lies on it (lib 1.32.0). Either side. */
    @Override
    public @Nullable MedicalApi.SurgeryBed surgeryBed(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        net.minecraft.core.BlockPos head = dev.apoc.medical.drug.SurgeryBedBlock.headOf(level, pos);
        if (head == null) return null;
        return new MedicalApi.SurgeryBed(head, dev.apoc.medical.drug.SurgeryBedBlock.facing(level, head), dev.apoc.medical.drug.SurgeryBedSeat.occupied(level, head));
    }

    /** A non-player who is up lies down on a surgery bed by herself, awake (lib 1.32.0). On the server. */
    @Override
    public boolean lieOnSurgeryBed(LivingEntity entity, net.minecraft.core.BlockPos pos) {
        return dev.apoc.medical.drug.SurgeryBedSeat.lieDown(entity, pos);
    }

    /** Extracted: no lethal wound, no bleeding; one down or held brought round heavily hurt (lib 1.31.0). On the server. */
    @Override
    public void extracted(LivingEntity entity) {
        if (!entity.level().isClientSide() && Bodies.has(entity) && !entity.isDeadOrDying()) Downed.extracted(entity);
    }

    @Override
    public void injure(LivingEntity entity, ResourceLocation injury, float severity, @Nullable MobEffectInstance fallback) {
        if (kept(entity)) {
            Body body = Bodies.of(entity);
            if (Injuries.on(injury)) body.addWound(Injuries.partFor(body, injury), injury, severity);
        }
        else if (fallback != null) entity.addEffect(new MobEffectInstance(fallback));
    }

    @Override
    public void addDose(LivingEntity entity, ResourceLocation dose, float amount, @Nullable MobEffectInstance fallback) {
        if (kept(entity)) Bodies.of(entity).addDose(dose, amount);
        else if (fallback != null) entity.addEffect(new MobEffectInstance(fallback));
    }

    /** Whether apoc-medical keeps {@code entity}'s body here: on the server, a player or a non-player with a body. */
    private static boolean kept(LivingEntity entity) {
        return entity instanceof ServerPlayer || !(entity instanceof Player) && !entity.level().isClientSide && Bodies.has(entity);
    }

    @Override
    public boolean help(LivingEntity rescuer, LivingEntity downed) {
        return !rescuer.level().isClientSide() && dev.apoc.medical.downed.Rescue.help(rescuer, downed);
    }

    /** One not a player at a use on another this tick: their downed clock stands still (lib 1.36.0). On the server. */
    @Override
    public boolean tend(LivingEntity user, LivingEntity patient) {
        return !user.level().isClientSide() && dev.apoc.medical.drug.Treatments.tend(user, patient);
    }

    /** Whether someone else is at a use on {@code patient} now (lib 1.36.0). On the server. */
    @Override
    public boolean tended(LivingEntity patient) {
        return !patient.level().isClientSide() && Bodies.has(patient) && dev.apoc.medical.drug.Treatments.tended(patient);
    }

    /** Whether a use would stop a bleed of the patient's (lib 1.36.0). On the server. */
    @Override
    public boolean stopsBleeding(LivingEntity user, LivingEntity patient, net.minecraft.world.item.ItemStack drug) {
        return !user.level().isClientSide() && Bodies.has(patient) && dev.apoc.medical.drug.Drugs.stopsBleeding(user, patient, drug);
    }

    /** A non-player's rescue of one held with a surgery kit (lib 1.29.0): how, and a tick of it. On the server. */
    @Override
    public @Nullable MedicalApi.Use planRescue(LivingEntity rescuer, LivingEntity held, net.minecraft.world.item.ItemStack kit) {
        return rescuer.level().isClientSide() ? null : dev.apoc.medical.downed.Rescue.planHeld(rescuer, held, kit);
    }

    @Override
    public boolean rescue(LivingEntity rescuer, LivingEntity held, net.minecraft.world.item.ItemStack kit) {
        return !rescuer.level().isClientSide() && dev.apoc.medical.downed.Rescue.rescue(rescuer, held, kit);
    }

    @Override
    public @Nullable MedicalApi.Use plan(LivingEntity user, net.minecraft.world.item.ItemStack drug) {
        return user.level().isClientSide() ? null : dev.apoc.medical.drug.Drugs.plan(user, drug);
    }

    @Override
    public boolean use(LivingEntity user, net.minecraft.world.item.ItemStack drug) {
        return !user.level().isClientSide() && dev.apoc.medical.drug.Drugs.selfUse(user, drug);
    }

    /** A non-player's use of a medical item on another, or on itself (lib 1.26.0). */
    @Override
    public @Nullable MedicalApi.Use plan(LivingEntity user, LivingEntity patient, net.minecraft.world.item.ItemStack drug) {
        if (user == patient) return plan(user, drug);
        return user.level().isClientSide() ? null : dev.apoc.medical.drug.Drugs.planOn(user, patient, drug);
    }

    @Override
    public boolean use(LivingEntity user, LivingEntity patient, net.minecraft.world.item.ItemStack drug) {
        if (user == patient) return use(user, drug);
        return !user.level().isClientSide() && dev.apoc.medical.drug.Drugs.useOn(user, patient, drug);
    }

    /** What a paid treatment would mend: the wounds to the body, nothing inside it (lib 1.30.0). On the server. */
    @Override
    public java.util.Optional<MedicalApi.Treatment> treatment(LivingEntity patient) {
        return dev.apoc.medical.injury.Mending.of(patient);
    }

    @Override
    public boolean treat(LivingEntity patient) {
        return dev.apoc.medical.injury.Mending.mend(patient);
    }

    /** What a paid treatment that brings one down or held round would mend (lib 1.33.0). On the server. */
    @Override
    public java.util.Optional<MedicalApi.Treatment> bringingRound(LivingEntity patient) {
        return dev.apoc.medical.injury.Mending.ofDown(patient);
    }

    /** Brings one down or held round, whole: up, every part full, no injury, no lethal wound (lib 1.33.0). On the server. */
    @Override
    public boolean bringRound(LivingEntity patient) {
        return dev.apoc.medical.injury.Mending.bringRound(patient);
    }
}
