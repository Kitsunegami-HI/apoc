package dev.apoc.ark.travel;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ArkMilestones;
import dev.apoc.ark.cabin.Cabins;
import dev.apoc.ark.ferry.FerryCabin;
import dev.apoc.ark.tram.Tram;
import dev.apoc.ark.tram.TramCabin;
import dev.apoc.ark.tram.TramLine;
import dev.apoc.ark.tram.TramSeat;
import dev.apoc.ark.landing.Jumps;
import dev.apoc.ark.ship.ArkDimension;
import dev.apoc.lib.attach.TravelPermit;
import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.CraftCabin;
import dev.apoc.lib.service.MedicalApi;
import dev.apoc.lib.tag.ApocTags;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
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
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/**
 * Who comes along when a player changes dimension with a travel permit (a landing pod, an extraction, the beacon):
 *
 * <ul>
 *   <li>the companions they have taken on ({@link CompanionQuery#ownerOf}) that are on duty (lib 1.25.0): leaving an ark
 *   dimension, all who can go, wherever in it; from anywhere else, those within {@value #SQUAD_RANGE} blocks, as far back
 *   as the last of a full squad runs in a file, those he told to hold a place near him too;</li>
 *   <li>one pet: the nearest other entity in {@code #apoc:companion} that the player owns, within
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
 * its own and follows: into a place in the ferry the player arrives in ({@link FerryCabin}), else beside them. A change of dimension rebuilds the entity from its saved data, so its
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
    static final double FOLLOW_RANGE = 8, SQUAD_RANGE = 20, LEASH_RANGE = 10;
    private static final int PERMIT_TICKS = 20;

    /** Who is coming along, by player, gathered on the tick they left. */
    private static final Map<UUID, Going> GOING = new HashMap<>();
    /** Players who extracted, and the server tick they did: their trip home that tick is an extraction. */
    private static final Map<UUID, Integer> EXTRACTING = new HashMap<>();

    private record Going(List<Entity> entities, int tick) {}

    private Companions() {}

    /** The player is leaving for {@code to} with a permit: picks who comes along (nobody with one who jumped off the ark). */
    static void gather(ServerPlayer player, ResourceKey<Level> to) {
        List<Entity> going = new ArrayList<>();
        // By lift the hires go as a party of their own ({@link #rideLift}).
        boolean lift = Cabins.inCabins(player.level()) || ArkDimension.isCabins(to);
        List<Entity> byTram = TramLine.along(player);
        if (byTram != null) going.addAll(byTram);
        else if (!Jumps.jumping(player)) {
            if (!lift) going.addAll(hires(player));
            follower(player).ifPresent(going::add);
        }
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
        Set<BlockPos> taken = new HashSet<>();
        for (UUID id : query.onDutyOf(player.getUUID())) {
            Entity member = from.getEntity(id);
            if (!(member instanceof LivingEntity living) || !living.isAlive() || member.isPassenger() || member.isVehicle()
                    || !player.getUUID().equals(query.ownerOf(member)) || query.countedDead(id) || MedicalApi.get().isDowned(living)) continue;
            Vec3 at = beside(player, member, taken);
            if (from == to) member.teleportTo(at.x, at.y, at.z);
            else {
                TravelPermit.grant(member, to.dimension(), PERMIT_TICKS, ISSUER);
                member.changeDimension(new DimensionTransition(to, at, Vec3.ZERO, member.getYRot(), member.getXRot(),
                        DimensionTransition.DO_NOTHING));
            }
        }
    }

    /**
     * A free spot for {@code member} to stand beside {@code player}, where they are: a block of floor near them, in their
     * sight, none of {@code taken}, which it joins; where they stand if there is none.
     */
    private static Vec3 beside(ServerPlayer player, Entity member, Set<BlockPos> taken) {
        ServerLevel level = player.serverLevel();
        BlockPos at = player.blockPosition();
        for (BlockPos p : BlockPos.withinManhattan(at, 2, 1, 2)) {
            if (p.getX() == at.getX() && p.getZ() == at.getZ() || taken.contains(p)) continue;
            if (Cabins.inCabins(level) && Cabins.roomAt(level, p).isEmpty()) continue;
            Vec3 spot = Vec3.atBottomCenterOf(p);
            if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
                    || !level.noCollision(member, member.getDimensions(Pose.STANDING).makeBoundingBox(spot))
                    || level.clip(new ClipContext(player.getEyePosition(), spot.add(0, 1, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS) continue;
            taken.add(p.immutable());
            return spot;
        }
        return player.position();
    }

    /**
     * The companions {@code player} has taken on who go where they go, the nearest first: on duty, in their world, and
     * leaving the ark, all who are up and about, not lying in a bed nor on anyone's shoulder or mount but a ferry's seat;
     * from anywhere else, those who follow them ({@link #isFollowing}), down or not.
     */
    public static List<Entity> hires(ServerPlayer player) {
        CompanionQuery query = CompanionQuery.get();
        boolean ark = ArkConfig.rules().isArk(player.level().dimension());
        return query.onDutyOf(player.getUUID()).stream().map(player.serverLevel()::getEntity)
                .filter(e -> e != null && player.getUUID().equals(query.ownerOf(e)) && !query.countedDead(e.getUUID()) && (ark ? able(e) : isFollowing(e, player, SQUAD_RANGE)))
                .sorted(Comparator.comparingDouble(e -> e.distanceToSqr(player))).toList();
    }

    /** Whether {@code entity} is up and about: alive, not down, not in a bed, on nothing but a ferry's seat, carrying nobody. */
    public static boolean able(Entity entity) {
        return entity instanceof LivingEntity living && living.isAlive() && !living.isSleeping() && !MedicalApi.get().isDowned(living)
                && !entity.isVehicle() && (!entity.isPassenger() || CraftCabin.get().placed(entity));
    }

    /**
     * Those who go with {@code player} in a tram that leaves {@code stop}: as through the gate, hires and a pet, from where
     * they got on; and of those in the place it {@code leaves}, all they have taken on, whatever those were told and whatever
     * ails them, and those whose own player is not there any more.
     */
    public static List<Entity> byTram(ServerPlayer player, Vec3 stop, Predicate<Entity> leaves) {
        CompanionQuery query = CompanionQuery.get();
        ServerLevel level = player.serverLevel();
        List<Entity> all = new ArrayList<>();
        for (UUID id : query.onDutyOf(player.getUUID())) {
            Entity e = level.getEntity(id);
            if (e != null && e.isAlive() && player.getUUID().equals(query.ownerOf(e)) && !query.countedDead(id) && isFollowing(e, player, stop, SQUAD_RANGE)) all.add(e);
        }
        for (Entity e : level.getAllEntities()) {
            UUID owner = query.ownerOf(e);
            if (owner == null || !e.isAlive() || query.countedDead(e.getUUID()) || e.getVehicle() instanceof Player || !leaves.test(e) || all.contains(e)) continue;
            if (owner.equals(player.getUUID()) || !(level.getPlayerByUUID(owner) instanceof Player there && there.isAlive() && leaves.test(there))) all.add(e);
        }
        player.serverLevel().getEntities(player, new AABB(stop, stop).inflate(FOLLOW_RANGE), e -> isFollowing(e, player, stop, FOLLOW_RANGE) && query.ownerOf(e) == null).stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(stop))).ifPresent(all::add);
        return all;
    }

    /** {@code players}, and after them their companions who go with them ({@link #hires}) and can sit up: who sits in a ferry that takes them. */
    public static List<LivingEntity> withThem(List<ServerPlayer> players) {
        List<LivingEntity> all = new ArrayList<>(players);
        for (ServerPlayer player : players) {
            for (Entity hire : hires(player)) if (able(hire) && !all.contains(hire)) all.add((LivingEntity) hire);
        }
        return all;
    }

    /** The nearest pet of {@code player}'s that is following them: a companion, but none they have taken on ({@link #hires}). */
    public static Optional<Entity> follower(ServerPlayer player) {
        AABB around = player.getBoundingBox().inflate(FOLLOW_RANGE);
        return player.level().getEntities(player, around, e -> isFollowing(e, player, FOLLOW_RANGE) && CompanionQuery.get().ownerOf(e) == null).stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
    }

    /**
     * Whether {@code entity} is a companion of {@code player}'s following them, within {@code range} blocks. One off duty never is (lib 1.25.0
     * {@code CompanionQuery#onDuty}). One on their lead is, whatever else:
     * vanilla keeps a leashed mob to an area round its holder ({@code restrictTo}), which would otherwise read as a home
     * area. Off the lead, it must not be told to sit nor kept to a home area (a maid in home mode).
     */
    static boolean isFollowing(Entity entity, ServerPlayer player, double range) {
        return isFollowing(entity, player, player.position(), range);
    }

    private static boolean isFollowing(Entity entity, ServerPlayer player, Vec3 from, double range) {
        if (!entity.isAlive() || !entity.getType().is(ApocTags.Entities.COMPANION)) return false;
        if (!(entity instanceof OwnableEntity owned) || !player.getUUID().equals(owned.getOwnerUUID())) return false;
        // Carried on a shoulder (one down), his or anyone's: she comes as carried, if at all, not as his follower.
        if (entity.getVehicle() instanceof net.minecraft.world.entity.player.Player) return false;
        // Off duty (lib 1.25.0; her owner's choice on the integrated screen) she stays where she is, lead or no lead.
        if (!CompanionQuery.get().onDuty(entity.getUUID())) return false;
        if (entity.distanceToSqr(from) > range * range && !(entity.getVehicle() instanceof TramSeat)) return false;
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
        Set<BlockPos> taken = new HashSet<>();
        for (Entity entity : going.entities) {
            if (entity.isRemoved() || !entity.isAlive() || entity.level() == there) continue;
            // A full cabin turns it away at the door, and it would be lost on the way (the old one is gone by then).
            if (!Cabins.hasRoomFor(there, player.blockPosition())) continue;
            // Down on an extraction: to the infirmary (the arrivals hall if it is out of action), not beside him.
            boolean down = extraction && entity instanceof LivingEntity l && MedicalApi.get().isDowned(l);
            Optional<GlobalPos> infirmary = down ? ArkQuery.get().returnPoint(player, ArkQuery.Return.CASUALTY) : Optional.empty();
            ServerLevel to = infirmary.map(p -> player.server.getLevel(p.dimension())).orElse(there);
            boolean casualty = infirmary.isPresent() && to != null;
            Vec3 at = casualty ? Vec3.atBottomCenterOf(infirmary.get().pos()) : beside(player, entity, taken);
            if (to == null) to = there;
            TravelPermit.grant(entity, to.dimension(), PERMIT_TICKS, ISSUER);
            Entity arrived = entity.level() == to ? entity : entity.changeDimension(new DimensionTransition(to, at, Vec3.ZERO, entity.getYRot(), entity.getXRot(),
                    DimensionTransition.DO_NOTHING));
            if (arrived != null && arrived.level() == to && arrived.position().distanceToSqr(at) > 1e-4) arrived.teleportTo(at.x, at.y, at.z);
            if (TramLine.bringing(player) instanceof Tram tram && arrived != null && arrived.level() == there) TramCabin.arrive(tram, arrived, able(arrived));
            else if (arrived instanceof LivingEntity living && !casualty && able(living) && CompanionQuery.get().ownerOf(arrived) != null) FerryCabin.arrive(player, arrived);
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
