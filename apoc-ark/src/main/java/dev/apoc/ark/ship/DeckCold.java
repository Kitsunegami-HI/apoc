package dev.apoc.ark.ship;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.lib.body.Cold;
import dev.apoc.lib.event.ClimateEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * The cold of the open deck (design doc, raid: M3b natural disasters and body temperature): out under the sky in the
 * hull's dimension it is {@code [deck] cold} degrees colder, for body temperature ({@link ClimateEvent}, apoc-medical's).
 * Under a roof it is not, and the cabins have a dimension of their own. Nothing in the hull is marked for it: whatever
 * blocks motion overhead is a roof, so a rebuilt hull needs nothing new. Without apoc-medical the lib's {@link Cold}
 * freezes the player instead.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class DeckCold {
    /** The term's id, for whoever reads them (apoc-trade's prices, a thermometer). */
    public static final ResourceLocation DECK = ApocArk.id("deck");

    private DeckCold() {}

    /** What the deck adds for {@code entity} where it is: {@code [deck] cold} out on it, 0 anywhere else. */
    public static float at(LivingEntity entity) {
        if (!entity.level().dimension().equals(ArkDimension.key())) return 0;
        BlockPos head = BlockPos.containing(entity.getEyePosition());
        return head.getY() >= entity.level().getHeight(Heightmap.Types.MOTION_BLOCKING, head.getX(), head.getZ()) ? ArkConfig.deckCold() : 0;
    }

    @SubscribeEvent
    static void onClimate(ClimateEvent event) {
        float cold = at(event.entity());
        if (cold != 0) event.add(DECK, cold);
    }

    @SubscribeEvent
    static void tick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 0 || Cold.kept()) return;
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            if (!player.isSpectator() && !player.isDeadOrDying() && player.level().dimension().equals(ArkDimension.key())) second(player);
        }
    }

    /** One second of the deck's cold without apoc-medical. Public for GameTests, which run the clock by hand. */
    public static void second(ServerPlayer player) {
        Cold.second(player, at(player));
    }
}
