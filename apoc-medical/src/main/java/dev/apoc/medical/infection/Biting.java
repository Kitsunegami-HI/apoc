package dev.apoc.medical.infection;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.Subsystem;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.damage.DamagePipeline;
import java.util.function.Supplier;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * The infection's last minute ({@link Infection#LAST}; decision 57): with an empty hand the player bites whoever they
 * strike, and lives a while longer for each bite. Whoever is bitten is infected. An animal or a companion dies of it in
 * the end; one with a body ({@link Bodies#has}) dies outright then, not downed.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Biting {
    public static final ResourceKey<DamageType> BITE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocMedical.id("bite"));
    private static final float DAMAGE = 3;

    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, ApocMedical.MODID);
    /** On whoever is infected and is no player: the game time it dies at. */
    public static final Supplier<AttachmentType<Long>> DIES_AT = ATTACHMENTS.register("infected_until",
            () -> AttachmentType.builder(() -> 0L).serialize(com.mojang.serialization.Codec.LONG).build());

    private Biting() {}

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
    }

    @SubscribeEvent
    static void strike(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof LivingEntity victim)) return;
        Body body = Bodies.peek(player);
        if (body == null || Infection.stageOf(body) != Infection.LAST || !player.getMainHandItem().isEmpty()) return;
        if (victim instanceof Enemy || victim.getType().is(ApocTags.Entities.INFECTED)) return;
        event.setCanceled(true);
        bite(player, body, victim);
    }

    private static void bite(ServerPlayer player, Body body, LivingEntity victim) {
        DamageSource source = new DamageSource(player.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BITE), player);
        player.swing(InteractionHand.MAIN_HAND, true);
        if (!victim.hurt(source, DAMAGE)) return;
        Infection.prolong(body);
        player.serverLevel().playSound(null, victim.blockPosition(), SoundEvents.FOX_BITE, SoundSource.PLAYERS, 1, 0.7f);
        if (victim instanceof ServerPlayer bitten) {
            if (!bitten.getAbilities().invulnerable) Infection.infect(bitten, Bodies.of(bitten));
        } else if (victim.isAlive() && !victim.hasData(DIES_AT)) {
            victim.setData(DIES_AT, victim.level().getGameTime() + 20L * MedicalConfig.value(MedicalConfig.BITTEN_SECONDS));
        }
    }

    /** What was bitten dies when its time comes. */
    @SubscribeEvent
    static void tick(EntityTickEvent.Post event) {
        if (event.getEntity().tickCount % 20 != 0 || !(event.getEntity() instanceof LivingEntity bitten) || !(bitten.level() instanceof ServerLevel level)) return;
        if (!bitten.hasData(DIES_AT) || !bitten.isAlive() || !Subsystem.INFECTION.on()) return;
        if (level.getGameTime() < bitten.getData(DIES_AT)) return;
        if (Bodies.has(bitten)) DamagePipeline.kill(bitten, Infection.source(bitten));
        else bitten.hurt(Infection.source(bitten), Float.MAX_VALUE);
    }

    /** Ash off someone in their last minute, for all to see. */
    static void ash(ServerPlayer player) {
        player.serverLevel().sendParticles(ParticleTypes.WHITE_ASH, player.getX(), player.getY() + 1, player.getZ(), 12, 0.4, 0.6, 0.4, 0);
    }
}
