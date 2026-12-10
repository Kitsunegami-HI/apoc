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
 * kept on the body. Only players have bodies yet; for anything else the caller's fallback applies, as it would without
 * apoc-medical.
 */
final class MedicalService implements MedicalApi {
    @Override
    public boolean isDowned(LivingEntity entity) {
        return entity instanceof Player player && Downed.is(player);
    }

    @Override
    public void injure(LivingEntity entity, ResourceLocation injury, float severity, @Nullable MobEffectInstance fallback) {
        if (entity instanceof ServerPlayer player) {
            Body body = Bodies.of(player);
            if (Injuries.on(injury)) body.addWound(Injuries.partFor(body, injury), injury, severity);
        }
        else if (fallback != null) entity.addEffect(new MobEffectInstance(fallback));
    }

    @Override
    public void addDose(LivingEntity entity, ResourceLocation dose, float amount, @Nullable MobEffectInstance fallback) {
        if (entity instanceof ServerPlayer player) Bodies.of(player).addDose(dose, amount);
        else if (fallback != null) entity.addEffect(new MobEffectInstance(fallback));
    }
}
