package dev.apoc.medical.illness;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.MedicalTags;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.injury.Bleeding;
import dev.apoc.medical.temperature.Temperature;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * How illnesses are caught (design doc, medical: M2.5): a cold from being chilled ({@link Temperature}); a wound's
 * infection from bleeding untreated; typhoid from raw or rotten food. Chance alone, nothing is counted up and the
 * player is not told.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Catching {
    public static final ResourceLocation COLD = ApocMedical.id("cold"), WOUND_INFECTION = ApocMedical.id("wound_infection"),
            TYPHOID = ApocMedical.id("typhoid");

    private Catching() {}

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 0) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Body body = Bodies.peek(player);
            if (body != null && !player.isDeadOrDying()) second(player, body);
        }
    }

    /** One second of it. Public for GameTests, which run the clock by hand. */
    public static void second(ServerPlayer player, Body body) {
        if (Temperature.stage(body) > 0) maybe(player, body, COLD, MedicalConfig.value(MedicalConfig.COLD_CHANCE));
        if (Bleeding.worst(body) != Bleeding.NONE) maybe(player, body, WOUND_INFECTION, MedicalConfig.value(MedicalConfig.WOUND_INFECTION_CHANCE));
    }

    @SubscribeEvent
    static void eaten(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getItem().is(MedicalTags.DIRTY_FOOD)) {
            maybe(player, Bodies.of(player), TYPHOID, MedicalConfig.value(MedicalConfig.DIRTY_FOOD_CHANCE));
        }
    }

    /** {@code illness} caught, {@code chance} (0–1) likely; never by one in creative. */
    public static void maybe(ServerPlayer player, Body body, ResourceLocation illness, double chance) {
        if (!player.getAbilities().invulnerable && player.getRandom().nextDouble() < chance) Illnesses.infect(body, illness);
    }
}
