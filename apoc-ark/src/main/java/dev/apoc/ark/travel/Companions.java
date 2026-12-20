package dev.apoc.ark.travel;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ArkMilestones;
import dev.apoc.ark.cabin.Cabins;
import dev.apoc.ark.landing.Jumps;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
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
 *   <li>one companion: the nearest entity in {@code #apoc:companion} that the player owns, on duty (lib 1.25.0), within
 *   {@value #FOLLOW_RANGE} blocks and following them: on their lead, or else neither told to sit nor kept to a home area
 *   (a maid in home mode);</li>
 *   <li>coming back aboard (into an ark dimension from outside it), and going home to one's own cabin by lift, also one
 *   animal on the player's lead, within {@value #LEASH_RANGE} blocks: livestock for the cabins
 *   ({@link #CABIN_LIVESTOCK}, not somebody else's, no chest).</li>
 * </ul>
 *
 * Into a cabin whose room is full ({@code CabinTier#cap}), nobody follows: they stay where they were.
 *
 * <p>On an extraction (lib {@link SortieEvent.Extract} for the player that tick; the lead, 2026-12-19) the companion who
 * comes along has extracted too: apoc-medical takes her lethal wound and bleeding (lib 1.31.0
 * {@code MedicalApi#extracted}), and one who was down lands in the infirmary ({@link ArkQuery.Return#CASUALTY}) and is
 * brought round there, not beside him. One carried on a player's shoulder (his or another's) is not his follower: she
 * comes as carried (apoc-companion takes her aboard with whoever carries her).
 *
 * The gate gathers them as the player leaves ({@link TravelGate}); once the player has arrived, each gets a permit of
 * its own and follows to where the player stands. A change of dimension rebuilds the entity from its saved data, so its
 * owner, inventory, attachments and lead come with it; the lead is tied again on the animal's first tick there. Players
 * without a permit (an operator's {@code /tp}, a portal) take nobody, nor does one who jumps off the ark
 * ({@code Jumps}).
 */
@EventBusSubscriber(modid = ApocArk.MODID)
public final class Companions {
    /** Who issues the permit a companion follows on. */
    public static final ResourceLocation ISSUER = ApocArk.id("companion");
    /** What may be led aboard as cabin livestock: {@code #apoc_ark:cabin_livestock}. */
    public static final TagKey<EntityType<?>> CABIN_LIVESTOCK = TagKey.create(Registries.ENTITY_TYPE, ApocArk.id("cabin_livestock"));
    static final double FOLLOW_RANGE = 8, LEASH_RANGE = 10;
    private static final int PERMIT_TICKS = 20;

    /** Who is coming along, by player, gathered on the tick they left. */
    private static final Map<UUID, Going> GOING = new HashMap<>();
    /** Players who extracted, and the server tick they did: their trip home that tick is an extraction. */
    private static final Map<UUID, Integer> EXTRACTING = new HashMap<>();

    private record Going(List<Entity> entities, int tick) {}

    private Companions() {}

    /** The player is leaving for {@code to} with a permit: picks who comes along (nobody with one who jumped off the ark). */
    static void gather(ServerPlayer player, ResourceKey<Level> to) {
        List<Entity> going = new ArrayList<>(2);
        boolean lift = Cabins.inCabins(player.level()) || ArkDimension.isCabins(to);
        if (!Jumps.jumping(player)) follower(player).filter(e -> !lift || CompanionQuery.get().ownerOf(e) == null).ifPresent(going::add);
        ArkConfig.Rules rules = ArkConfig.rules();
        if (!Jumps.jumping(player) && (rules.isArk(to) && !rules.isArk(player.level().dimension()) || Cabins.leadsLivestock(player, to))) {
            leashed(player).filter(e -> !going.contains(e)).ifPresent(going::add);
        }
        if (going.isEmpty()) GOING.remove(player.getUUID());
        else GOING.put(player.getUUID(), new Going(going, player.server.getTickCount()));
    }

    /** The owner's active hires ride the lift as a party. No summoning anyone from the surface or from leave. */
    public static void rideLift(ServerPlayer player, ServerLevel from) {
        CompanionQuery query = CompanionQuery.get();
        ServerLevel to = player.serverLevel();
        if (!ArkConfig.rules().isArk(from.dimension()) || !ArkConfig.rules().isArk(to.dimension())) return;
        for (UUID id : query.onDutyOf(player.getUUID())) {
            Entity member = from.getEntity(id);
            if (!(member instanceof LivingEntity living) || !living.isAlive() || member.isPassenger() || member.isVehicle()
                    || !player.getUUID().equals(query.ownerOf(member)) || query.countedDead(id) || MedicalApi.get().isDowned(living)) continue;
            Vec3 at = player.position();
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos spot = player.blockPosition().relative(side);
                if (Cabins.inCabins(to) && Cabins.roomAt(to, spot).isEmpty()) continue;
                Vec3 next = Vec3.atBottomCenterOf(spot);
                if (to.noCollision(member, member.getBoundingBox().move(next.subtract(member.position())))
                        && to.getBlockState(spot.below()).isFaceSturdy(to, spot.below(), Direction.UP)) {
                    at = next;
                    break;
                }
            }
            if (from == to) member.teleportTo(at.x, at.y, at.z);
            else {
                TravelPermit.grant(member, to.dimension(), PERMIT_TICKS, ISSUER);
                member.changeDimension(new DimensionTransition(to, at, Vec3.ZERO, member.getYRot(), member.getXRot(),
                        DimensionTransition.DO_NOTHING));
            }
        }
    }

    /** The nearest companion of {@code player}'s that is following them. */
    public static Optional<Entity> follower(ServerPlayer player) {
        AABB around = player.getBoundingBox().inflate(FOLLOW_RANGE);
        return player.level().getEntities(player, around, e -> isFollowing(e, player)).stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
    }

    /**
     * Whether {@code entity} is a companion of {@code player}'s following them. One off duty never is (lib 1.25.0
     * {@code CompanionQuery#onDuty}). One on their lead is, whatever else:
     * vanilla keeps a leashed mob to an area round its holder ({@code restrictTo}), which would otherwise read as a home
     * area. Off the lead, it must not be told to sit nor kept to a home area (a maid in home mode).
     */
    static boolean isFollowing(Entity entity, ServerPlayer player) {
        if (!entity.isAlive() || !entity.getType().is(ApocTags.Entities.COMPANION)) return false;
        if (!(entity instanceof OwnableEntity owned) || !player.getUUID().equals(owned.getOwnerUUID())) return false;
        // Carried on a shoulder (one down), his or anyone's: she comes as carried, if at all, not as his follower.
        if (entity.getVehicle() instanceof net.minecraft.world.entity.player.Player) return false;
        // Off duty (lib 1.25.0; her owner's choice on the integrated screen) she stays where she is, lead or no lead.
        if (!CompanionQuery.get().onDuty(entity.getUUID())) return false;
        if (entity.distanceToSqr(player) > FOLLOW_RANGE * FOLLOW_RANGE) return false;
        if (entity instanceof Leashable leashable && leashable.getLeashHolder() == player) return true;
        if (entity instanceof TamableAnimal tamed && tamed.isOrderedToSit()) return false;
        return !(entity instanceof Mob mob && mob.hasRestriction());
    }

    /**
     * The nearest livestock on {@code player}'s lead: an animal in {@link #CABIN_LIVESTOCK}, not somebody else's, and
     * carrying no chest. Anything else on a lead stays: a boat (with a chest of goods, it would carry them past the
     * extraction rules), another player's tamed wolf or maid (leads do not ask the owner), a donkey with a chest.
     */
    public static Optional<Entity> leashed(ServerPlayer player) {
        AABB around = player.getBoundingBox().inflate(LEASH_RANGE);
        return player.level().getEntities(player, around, e -> isLeashedLivestock(e, player)).stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
    }

    static boolean isLeashedLivestock(Entity entity, ServerPlayer player) {
        if (!entity.isAlive() || !(entity instanceof Animal animal) || animal.getLeashHolder() != player) return false;
        if (!entity.getType().is(CABIN_LIVESTOCK) || entity.distanceToSqr(player) > LEASH_RANGE * LEASH_RANGE) return false;
        if (entity instanceof OwnableEntity owned && owned.getOwnerUUID() != null && !owned.getOwnerUUID().equals(player.getUUID())) return false;
        return !(entity instanceof AbstractChestedHorse chested && chested.hasChest());
    }

    @SubscribeEvent
    static void onArrived(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Going going = GOING.remove(player.getUUID());
        // Only those gathered for this trip: one that was called off after the gate let it through leaves nobody waiting.
        if (going == null || going.tick != player.server.getTickCount()) return;
        ServerLevel there = player.serverLevel();
        Integer extracted = EXTRACTING.remove(player.getUUID());
        boolean extraction = extracted != null && extracted == player.server.getTickCount();
        for (Entity entity : going.entities) {
            if (entity.isRemoved() || !entity.isAlive() || entity.level() == there) continue;
            // A full cabin turns it away at the door, and it would be lost on the way (the old one is gone by then).
            if (!Cabins.hasRoomFor(there, player.blockPosition())) continue;
            // Down on an extraction: to the infirmary (the arrivals hall if it is out of action), not beside him.
            boolean down = extraction && entity instanceof LivingEntity l && MedicalApi.get().isDowned(l);
            Optional<GlobalPos> infirmary = down ? ArkQuery.get().returnPoint(player, ArkQuery.Return.CASUALTY) : Optional.empty();
            ServerLevel to = infirmary.map(p -> player.server.getLevel(p.dimension())).orElse(there);
            Vec3 at = infirmary.isPresent() && to != null ? Vec3.atBottomCenterOf(infirmary.get().pos()) : player.position();
            if (to == null) to = there;
            TravelPermit.grant(entity, to.dimension(), PERMIT_TICKS, ISSUER);
            Entity arrived = entity.level() == to ? entity : entity.changeDimension(new DimensionTransition(to, at, Vec3.ZERO, entity.getYRot(), entity.getXRot(),
                    DimensionTransition.DO_NOTHING));
            if (arrived != null && arrived.level() == to && arrived.position().distanceToSqr(at) > 1e-4) arrived.teleportTo(at.x, at.y, at.z);
            if (arrived != null && ArkConfig.rules().isArk(there.dimension())) Milestones.grant(player, ArkMilestones.COMPANION);
            // Extracted with him: no lethal wound, no bleeding; one down brought round (apoc-medical).
            if (extraction && arrived instanceof LivingEntity companion) MedicalApi.get().extracted(companion);
        }
    }

    /** The player extracts: if he changes world this same tick, it is his trip home. */
    @SubscribeEvent
    static void onExtract(SortieEvent.Extract event) {
        EXTRACTING.put(event.player().getUUID(), event.player().server.getTickCount());
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        GOING.remove(event.getEntity().getUUID());
        EXTRACTING.remove(event.getEntity().getUUID());
    }
}
