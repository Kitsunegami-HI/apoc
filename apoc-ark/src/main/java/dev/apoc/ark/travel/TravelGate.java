package dev.apoc.ark.travel;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.landing.Jumps;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.log.ViolationLog;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;

/**
 * The dimension gate (design doc, "core guardrails"). By default it guards the way into the ark: nothing enters an ark
 * dimension without a {@link TravelPermit}. With the pack's {@code travelGate.permitOnly} on, every change of dimension
 * needs one, nether and end portals included. A permit is spent by the trip it allows.
 *
 * <p>Dimension changes pass {@link EntityTravelToDimensionEvent}: portals, a player's {@code /tp} across dimensions,
 * Logos's blink. Moves within one dimension pass it too (an end gateway, an ender pearl) and are let through: they are
 * not a change of dimension. Mixins into vanilla ask the gate where the event comes too late or not at all: {@code /tp}
 * of anything but a player to another dimension (1.21.1 copies the entity across without {@code changeDimension}); a
 * player's {@code /tp}, which loads the far end and dismounts and wakes the player first; nether and end portals, which
 * build their far end (or spend a respawn anchor's charge) before they ask. Respawning and logging in are not gated.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class TravelGate {
    public static final ResourceLocation GUARD = ApocArk.id("travel_gate");

    private TravelGate() {}

    /** Whether {@code entity}, where it is now, needs a permit to go to {@code to}. */
    public static boolean needsPermit(Entity entity, ResourceKey<Level> to, ArkConfig.Rules rules) {
        if (entity.level().dimension().equals(to)) return false;
        return rules.permitOnlyTravel() || rules.isArk(to);
    }

    /**
     * Whether the gate would turn {@code entity} away from {@code to}, spending nothing. For portals, which work out
     * (and build) their far end before the dimension change is asked for: they ask this first.
     */
    public static boolean wouldRefuse(Entity entity, ResourceKey<Level> to) {
        if (entity.level().isClientSide() || !needsPermit(entity, to, ArkConfig.rules())) return false;
        if (TravelPermit.holds(entity, to)) return false;
        refused(entity, to);
        return true;
    }

    /** Whether {@code entity} may go to {@code to} now; spends the permit that lets it, or turns it away. */
    public static boolean letThrough(Entity entity, ResourceKey<Level> to) {
        if (entity.level().isClientSide() || !needsPermit(entity, to, ArkConfig.rules())) return true;
        if (TravelPermit.consume(entity, to).isPresent()) return true;
        refused(entity, to);
        return false;
    }

    // Last, so that a permit is spent only on a trip nobody else has called off.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onTravel(EntityTravelToDimensionEvent event) {
        Entity entity = event.getEntity();
        ResourceKey<Level> to = event.getDimension();
        // A player who leaves with a permit (whether or not this trip spends it) takes their companions along; one who
        // has jumped off the ark goes alone.
        boolean permitted = entity instanceof ServerPlayer && !entity.level().dimension().equals(to) && TravelPermit.holds(entity, to)
                && !Jumps.jumping(entity);
        if (!letThrough(entity, to)) {
            event.setCanceled(true);
        } else if (permitted) {
            Companions.gather((ServerPlayer) entity, to);
        }
    }

    private static void refused(Entity entity, ResourceKey<Level> to) {
        ViolationLog.record(GUARD, "{} has no permit to go from {} to {}", entity, entity.level().dimension().location(), to.location());
        if (entity instanceof Player player) {
            player.displayClientMessage(Component.translatable("apoc_ark.travel_gate.refused", to.location().toString()), true);
        }
    }
}
