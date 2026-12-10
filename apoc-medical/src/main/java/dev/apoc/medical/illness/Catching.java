package dev.apoc.medical.illness;

import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import dev.apoc.medical.MedicalTags;
import dev.apoc.medical.body.Bodies;
import dev.apoc.medical.body.Body;
import dev.apoc.medical.injury.Bleeding;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * How illnesses are caught (design doc, medical: M2.5): a cold from being wet or snowed on in a cold place, or in powder
 * snow; a wound's infection from bleeding untreated; typhoid from raw or rotten food. Chance alone, nothing is counted
 * up and the player is not told.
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
        if (chilled(player)) maybe(player, body, COLD, MedicalConfig.COLD_CHANCE);
        if (Bleeding.worst(body) != Bleeding.NONE) maybe(player, body, WOUND_INFECTION, MedicalConfig.WOUND_INFECTION_CHANCE);
    }

    private static boolean chilled(ServerPlayer player) {
        if (player.getTicksFrozen() > 0) return true;
        BlockPos at = player.blockPosition();
        return player.level().getBiome(at).is(Tags.Biomes.IS_COLD)
                && (player.isInWater() || player.level().isRaining() && player.level().canSeeSky(at));
    }

    @SubscribeEvent
    static void eaten(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getItem().is(MedicalTags.DIRTY_FOOD)) {
            maybe(player, Bodies.of(player), TYPHOID, MedicalConfig.DIRTY_FOOD_CHANCE);
        }
    }

    private static void maybe(ServerPlayer player, Body body, ResourceLocation illness, MedicalConfig.Setting<Double> chance) {
        if (!player.getAbilities().invulnerable && player.getRandom().nextDouble() < MedicalConfig.value(chance)) Illnesses.infect(body, illness);
    }
}
