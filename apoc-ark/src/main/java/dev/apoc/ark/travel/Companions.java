package dev.apoc.ark.travel;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Who comes along when a player changes dimension with a travel permit (a landing pod, an extraction, the beacon):
 *
 * <ul>
 *   <li>one companion: the nearest entity in {@code #apoc:companion} that the player owns, within {@value #FOLLOW_RANGE}
 *   blocks and following them (not told to sit, not kept to a home area, as a maid in home mode is);</li>
 *   <li>coming back aboard (into an ark dimension from outside it), also one animal on the player's lead, within
 *   {@value #LEASH_RANGE} blocks: livestock for the cabins.</li>
 * </ul>
 *
 * The gate gathers them as the player leaves ({@link TravelGate}); once the player has arrived, each gets a permit of
 * its own and follows to where the player stands. A change of dimension rebuilds the entity from its saved data, so its
 * owner, inventory, attachments and lead come with it; the lead is tied again on the animal's first tick there. Players
 * without a permit (an operator's {@code /tp}, a portal) take nobody.
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Companions {
    /** Who issues the permit a companion follows on. */
    public static final ResourceLocation ISSUER = ApocArk.id("companion");
    static final double FOLLOW_RANGE = 8, LEASH_RANGE = 10;
    private static final int PERMIT_TICKS = 20;

    /** Who is coming along, by player, gathered on the tick they left. */
    private static final Map<UUID, Going> GOING = new HashMap<>();

    private record Going(List<Entity> entities, int tick) {}

    private Companions() {}

    /** The player is leaving for {@code to} with a permit: picks who comes along. */
    static void gather(ServerPlayer player, ResourceKey<Level> to) {
        List<Entity> going = new ArrayList<>(2);
        follower(player).ifPresent(going::add);
        ArkConfig.Rules rules = ArkConfig.rules();
        if (rules.isArk(to) && !rules.isArk(player.level().dimension())) {
            leashed(player).filter(e -> !going.contains(e)).ifPresent(going::add);
        }
        if (going.isEmpty()) GOING.remove(player.getUUID());
        else GOING.put(player.getUUID(), new Going(going, player.server.getTickCount()));
    }

    /** The nearest companion of {@code player}'s that is following them. */
    public static Optional<Entity> follower(ServerPlayer player) {
        AABB around = player.getBoundingBox().inflate(FOLLOW_RANGE);
        return player.level().getEntities(player, around, e -> isFollowing(e, player)).stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
    }

    static boolean isFollowing(Entity entity, ServerPlayer player) {
        if (!entity.isAlive() || !entity.getType().is(ApocTags.Entities.COMPANION)) return false;
        if (!(entity instanceof OwnableEntity owned) || !player.getUUID().equals(owned.getOwnerUUID())) return false;
        if (entity instanceof TamableAnimal tamed && tamed.isOrderedToSit()) return false;
        if (entity instanceof Mob mob && mob.hasRestriction()) return false;
        return entity.distanceToSqr(player) <= FOLLOW_RANGE * FOLLOW_RANGE;
    }

    /** The nearest animal on {@code player}'s lead. */
    public static Optional<Entity> leashed(ServerPlayer player) {
        AABB around = player.getBoundingBox().inflate(LEASH_RANGE);
        return player.level().getEntities(player, around, e -> e.isAlive() && e instanceof Leashable l && l.getLeashHolder() == player
                        && e.distanceToSqr(player) <= LEASH_RANGE * LEASH_RANGE).stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
    }

    @SubscribeEvent
    static void onArrived(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Going going = GOING.remove(player.getUUID());
        // Only those gathered for this trip: one that was called off after the gate let it through leaves nobody waiting.
        if (going == null || going.tick != player.server.getTickCount()) return;
        ServerLevel there = player.serverLevel();
        for (Entity entity : going.entities) {
            if (entity.isRemoved() || !entity.isAlive() || entity.level() == there) continue;
            TravelPermit.grant(entity, there.dimension(), PERMIT_TICKS, ISSUER);
            entity.changeDimension(new DimensionTransition(there, player.position(), Vec3.ZERO, entity.getYRot(), entity.getXRot(),
                    DimensionTransition.DO_NOTHING));
        }
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        GOING.remove(event.getEntity().getUUID());
    }
}
