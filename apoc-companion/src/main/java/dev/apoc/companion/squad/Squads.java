package dev.apoc.companion.squad;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.bond.Together.Pose;
import dev.apoc.companion.body.Meals;
import dev.apoc.lib.event.DownedEvent;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.SquadView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The squad command key on the server (design doc: companions, squad AI, the command key). A tap is a ping: the squad
 * is shown it and who made it, and the pinger's companions take what it landed on as an order ({@link PingKind#defaultOrder}).
 * The wheel gives an order of the player's choosing. Each player's orders are kept in his {@link Orders} for the squad
 * brain, and each is posted as a {@link SquadEvent}. Companions act on none of it yet: that is the brain's part. Whom
 * they are for is his to choose ({@link #step}: the mouse wheel while he holds the key, or a ping on one of his own): the
 * whole squad, or one of his companions alone.
 *
 * <p>Both go through the lib's {@code PlayerActionEvent} first ({@link #PING}, {@link #ORDER}): a player that may not,
 * cannot (apoc-medical's rule for the downed, say). What the client aimed at is checked here: within reach, the entity
 * there and alive, the block loaded; what it is, the server reads for itself.
 */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Squads {
    /** The actions posted before a ping and before an order from the wheel. */
    public static final ResourceLocation PING = ApocCompanion.id("ping"), ORDER = ApocCompanion.id("order");
    /**
     * How much farther than the range an aim is taken, in blocks: the client sees entities a moment late, and its idea of
     * where the player stands is a little ahead of the server's.
     */
    static final double SLACK = 8;
    /** How far a retreat with nothing aimed at points, in blocks. */
    static final double RETREAT_REACH = 32;

    private static final Map<UUID, Orders> ORDERS = new HashMap<>();

    private Squads() {}

    /** {@code leader}'s orders: all followed and on his lead until he says otherwise. Server side. */
    public static Orders orders(UUID leader) {
        return ORDERS.computeIfAbsent(leader, id -> new Orders());
    }

    public static Orders orders(Player leader) {
        return orders(leader.getUUID());
    }

    /** Drops {@code leader}'s orders from memory (used by apoc-rltrainer when cleaning up a simulated leader). */
    public static void forget(UUID leader) {
        Orders removed = ORDERS.remove(leader);
        if (removed != null) removed.search().cancel(null, true);
    }

    // --- what comes from the client

    /** {@code player} tapped the key, aiming at {@code aim}. */
    public static void ping(ServerPlayer player, Aim aim) {
        if (!able(player, PING)) return;
        Spot spot = resolve(player, aim, SquadConfig.range());
        if (spot == null) return;
        Orders orders = orders(player);
        long now = player.level().getGameTime();
        if (spot.entity() instanceof CompanionEntity patient && patient.bedside() != 0
                && player.getUUID().equals(patient.getOwnerUUID())) {
            dev.apoc.companion.rescue.Ward.interact(player, patient);
            return;
        }
        if (spot.kind() == PingKind.GROUND && (dev.apoc.companion.bond.Music.point(player,spot.target().block(),now)
                || dev.apoc.companion.bond.Sofa.point(player, spot.target().block(), now)
                || dev.apoc.companion.bond.RoomTime.point(player,spot.target().block(),now))) {
            mark(player, orders, spot, null, orders.selected(), now);
            return;
        }
        if (spot.kind() == PingKind.GROUND && dev.apoc.companion.rescue.Ward.point(player, spot.target().pos())) {
            mark(player, orders, spot, null, null, now);
            return;
        }
        switch (spot.kind()) {
            // One's own companion: select her, or let her go if she was.
            case MINE -> select(player, orders, spot.entity().getUUID().equals(orders.selected()) ? null : spot.entity());
            // Nothing: follow; with one selected, she follows, and the next orders are for all again.
            case NOTHING -> {
                UUID to = orders.selected();
                if (to != null) select(player, orders, null);
                order(player, orders, new Order(OrderKind.FOLLOW, null, to, now), null);
            }
            default -> {
                // On the door or wall they were ordered to: the word to go in.
                Order breach = breachHere(orders, spot);
                if (breach != null) {
                    word(player, orders, breach, spot, now);
                    return;
                }
                OrderKind kind = spot.kind().defaultOrder();
                if (kind == OrderKind.LIE_DOWN) lieDown(player, orders, spot, now);
                else if (kind == null) mark(player, orders, spot, null, null, now);
                else order(player, orders, new Order(kind, spot.target(), orders.selected(), now), spot);
            }
        }
    }

    /** {@code player} gave {@code entry} from the wheel, which opened on {@code aim}. */
    public static void wheel(ServerPlayer player, Aim aim, WheelEntry entry) {
        if (!entry.enabled() || !able(player, ORDER)) return;
        Spot spot = resolve(player, aim, SquadConfig.range());
        if (spot == null || !Wheel.offers(spot.kind(), entry)) return;
        if (spot.entity() instanceof CompanionEntity c && c.reserve() && (entry.social() || entry == WheelEntry.OFFER_FOOD)) return;
        Orders orders = orders(player);
        long now = player.level().getGameTime();
        UUID to = orders.selected();
        Engagement engagement = entry.engagement();
        if (engagement != null) {
            engage(player, orders, engagement);
            return;
        }
        switch (entry) {
            case SEARCH_FOLLOW, SEARCH_STOP, SEARCH_AREA, SEARCH_VALUE -> {
                orders.search().command(player, entry, to, spot.target().block());
                sendState(player);
            }
            case DOWNTIME -> {
                orders.search().cancel(null, true);
                orders.downtime().toggle();
                sendState(player);
                player.displayClientMessage(Component.translatable(orders.downtime().relaxed()
                        ? "apoc_companion.downtime.on" : "apoc_companion.downtime.off"), true);
            }
            case MEAL -> {
                Vec3 point = spot.kind() == PingKind.NOTHING ? player.position() : spot.target().pos();
                if (!Double.isFinite(point.lengthSqr()) || player.distanceToSqr(point) > 12 * 12
                        || spot.kind() == PingKind.GROUND && (spot.target().block() == null || player.level().getBlockState(spot.target().block()).isAir())) {
                    player.displayClientMessage(Component.translatable("apoc_companion.downtime.far"), true);
                    return;
                }
                orders.search().cancel(to, false);
                int guests = orders.downtime().invite(player, to, point, false);
                if (guests > 0) {
                    mark(player, orders, new Spot(PingKind.GROUND, Target.at(point), null), OrderKind.MEAL, to, now);
                    player.displayClientMessage(Component.translatable("apoc_companion.downtime.invited", guests), true);
                } else player.displayClientMessage(Component.translatable("apoc_companion.downtime.none"), true);
            }
            case PAT, HUG, STROLL, LEAN, EAR, EAR_OTHER, TAIL, ANSWER, CHEEK, CUP, NEST, LINGER, LAP, BRUSH, COMB_TAIL, PARADE, COMPLIMENT, TOWEL, GIFT, PILLOW, RUB, CURL, SNUG, DANCE, END_MOMENT -> {
                if (spot.entity() instanceof CompanionEntity her && orders.downtime().relaxed()) {
                    if (entry == WheelEntry.GIFT) {
                        her.together().askGift(player);
                        return;
                    }
                    if (entry == WheelEntry.TOWEL) {
                        her.together().dryHair(player);
                        return;
                    }
                    if (entry == WheelEntry.COMPLIMENT) {
                        her.together().compliment(player);
                        return;
                    }
                    if (entry == WheelEntry.ANSWER) {
                        her.together().answer(player);
                        return;
                    }
                    her.together().invite(player, switch (entry) {
                        case EAR, EAR_OTHER -> Pose.EAR;
                        case TAIL -> Pose.TAIL;
                        case PAT -> Pose.PAT;
                        case CHEEK -> Pose.CHEEK;
                        case CUP -> Pose.CUP;
                        case NEST -> Pose.NEST;
                        case LINGER -> Pose.LINGER;
                        case LAP -> Pose.LAP;
                        case PILLOW -> Pose.PILLOW;
                        case RUB -> Pose.RUB;
                        case CURL -> Pose.CURL;
                        case SNUG -> Pose.SNUG;
                        case DANCE -> Pose.DANCE;
                        case BRUSH, COMB_TAIL -> Pose.BRUSH;
                        case PARADE -> Pose.PARADE;
                        case HUG -> Pose.HUG;
                        case STROLL -> Pose.HAND;
                        case LEAN -> Pose.LEAN;
                        default -> Pose.NONE;
                    }, entry == WheelEntry.EAR_OTHER || entry == WheelEntry.COMB_TAIL);
                }
            }
            case OFFER_FOOD -> {
                if (spot.entity() instanceof CompanionEntity her) Meals.offer(player, her);
            }
            case MARK -> mark(player, orders, spot, null, null, now);
            case SELECT -> select(player, orders, spot.entity().getUUID().equals(orders.selected()) ? null : spot.entity());
            case HER_FOLLOW -> order(player, orders, new Order(OrderKind.FOLLOW, null, spot.entity().getUUID(), now), null);
            case HER_HOLD -> order(player, orders, new Order(OrderKind.HOLD, null, spot.entity().getUUID(), now), null);
            case RESUPPLY -> order(player, orders, new Order(OrderKind.RESUPPLY, spot.target(), to, now), spot);
            case MOVE_THERE -> order(player, orders, new Order(OrderKind.MOVE_TO, spot.target(), to, now), spot);
            case FOCUS_FIRE -> order(player, orders, new Order(OrderKind.FOCUS_FIRE, spot.target(), to, now), spot);
            case STACK -> order(player, orders, new Order(OrderKind.STACK, spot.target(), to, now), spot);
            case OPEN_GO -> order(player, orders, new Order(OrderKind.OPEN_GO, spot.target(), to, now), spot);
            case FLASH_GO -> order(player, orders, new Order(OrderKind.FLASH_GO, spot.target(), to, now), spot);
            case CHARGE_GO -> order(player, orders, new Order(OrderKind.CHARGE_GO, spot.target(), to, now), spot);
            case WALL_CHARGE -> {
                if (wall(player.serverLevel(), spot)) order(player, orders, new Order(OrderKind.WALL_CHARGE, spot.target(), to, now), spot);
            }
            // The word on what they were ordered to; on a door (or wall) they were not, in at once once they are in place.
            case GO -> {
                Order breach = breachHere(orders, spot);
                if (breach == null) {
                    OrderKind kind = spot.kind() == PingKind.DOOR ? OrderKind.OPEN_GO : wall(player.serverLevel(), spot) ? OrderKind.WALL_CHARGE : null;
                    if (kind == null) return;
                    breach = new Order(kind, spot.target(), to, now);
                    order(player, orders, breach, spot);
                }
                word(player, orders, breach, spot, now);
            }
            case HOLD_DOOR -> order(player, orders, new Order(OrderKind.HOLD_DOOR, spot.target(), to, now), spot);
            case HELP_UP -> order(player, orders, new Order(OrderKind.HELP_UP, spot.target(), to, now), spot);
            case LIE_DOWN -> lieDown(player, orders, spot, now);
            case FOLLOW -> order(player, orders, new Order(OrderKind.FOLLOW, null, to, now), null);
            case HOLD_HERE -> order(player, orders, new Order(OrderKind.HOLD, null, to, now), null);
            case REGROUP -> order(player, orders, new Order(OrderKind.REGROUP, null, to, now), null);
            // Toward where he looks: the spot he aimed at, shown as a place, or a point that way when he aimed at nothing.
            case RETREAT -> {
                Target toward = Target.at(spot.target().pos());
                order(player, orders, new Order(OrderKind.RETREAT, toward, to, now),
                        spot.kind() == PingKind.NOTHING ? null : new Spot(PingKind.GROUND, toward, null));
            }
            default -> {}
        }
    }

    /**
     * {@code player} turned the mouse wheel {@code step} notches (down the list: more than 0) holding the key: whom his
     * orders are for steps on through the whole squad and each of his own companions here ({@link #recipients}), round
     * and round ({@link Recipients}). The same choice as a ping on one of them makes; kept until he changes it.
     */
    public static void step(ServerPlayer player, int step) {
        if (step == 0 || !able(player, ORDER)) return;
        Orders orders = orders(player);
        List<Entity> his = recipients(player);
        List<UUID> ids = new ArrayList<>();
        for (Entity e : his) ids.add(e.getUUID());
        UUID next = Recipients.step(ids, orders.selected(), step);
        select(player, orders, next == null ? null : his.get(ids.indexOf(next)));
    }

    /**
     * Whom {@code player}'s orders may be for, one alone: his own companions on duty (lib {@code CompanionQuery}, in the
     * order he took them on), alive and here in his world.
     */
    public static List<Entity> recipients(ServerPlayer player) {
        List<Entity> out = new ArrayList<>();
        for (UUID id : CompanionQuery.get().onDutyOf(player.getUUID())) {
            Entity e = player.serverLevel().getEntity(id);
            if (e != null && e.isAlive() && Sightings.mine(player, e)) out.add(e);
        }
        return out;
    }

    /**
     * {@code player} sent one of his companions to lie down in the bed {@code spot} is on: the one he selected; for the
     * whole squad, of his companions here who can act and are not carried, on a surgery bed the one who needs surgery most,
     * else the nearest ({@link Beds#choose}). With none, a mark only.
     */
    private static void lieDown(ServerPlayer player, Orders orders, Spot spot, long now) {
        Beds.Bed bed = spot.target().block() == null ? null : Beds.at(player.level(), spot.target().block());
        if (bed == null || !Beds.operational(player, bed)) return;
        UUID to = orders.selected();
        if (to == null) {
            List<Beds.Candidate> candidates = new ArrayList<>();
            for (Entity e : recipients(player)) {
                if (!(e instanceof dev.apoc.companion.CompanionEntity her) || !dev.apoc.companion.hub.Duty.canAct(her) || her.isPassenger() && her.bed() == null) continue;
                candidates.add(new Beds.Candidate(her.getUUID(), Beds.need(her), Math.sqrt(her.distanceToSqr(Vec3.atBottomCenterOf(bed.head())))));
            }
            to = Beds.choose(candidates, bed.surgery());
        }
        if (to == null) mark(player, orders, spot, null, null, now);
        else order(player, orders, new Order(OrderKind.LIE_DOWN, spot.target(), to, now), spot);
    }

    /** Whether {@code player} may command now: alive, playing, and no mod's rule against it. */
    private static boolean able(ServerPlayer player, ResourceLocation action) {
        if (!player.isAlive() || player.isSpectator()) return false;
        PlayerActionEvent check = PlayerActionEvent.check(player, action);
        if (check.isCanceled() && check.reason() != null) player.displayClientMessage(check.reason(), true);
        return !check.isCanceled();
    }

    /**
     * What an aim landed on, checked: within the range (and {@link #SLACK}) of the player's eyes, the entity there, alive
     * and not him, the block loaded. Null when it does not hold.
     *
     * @param kind   what it is, by the server's reading
     * @param target where, and the block or entity
     * @param entity the entity it is about, if any
     */
    record Spot(PingKind kind, Target target, @Nullable Entity entity) {}

    static @Nullable Spot resolve(ServerPlayer player, Aim aim, double range) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        double reach = range + SLACK;
        switch (aim.what()) {
            case NOTHING -> {
                Vec3 look = aim.look().lengthSqr() > 1e-6 ? aim.look().normalize() : player.getLookAngle();
                return new Spot(PingKind.NOTHING, Target.at(eye.add(look.scale(RETREAT_REACH))), null);
            }
            case ENTITY -> {
                Entity e = level.getEntity(aim.entity());
                if (e == null || !e.isAlive() || e == player || e.isSpectator()) return null;
                if (e.getBoundingBox().distanceToSqr(eye) > reach * reach) return null;
                PingKind kind = Sightings.kind(player, e);
                // A thing that is nothing to the squad marks the ground it stands on.
                if (kind == PingKind.GROUND) return new Spot(kind, new Target(e.position(), e.blockPosition(), null, null), null);
                return new Spot(kind, new Target(e.position(), null, null, e.getUUID()), e);
            }
            case BLOCK -> {
                BlockPos pos = aim.block();
                if (aim.at().distanceToSqr(eye) > reach * reach || aim.at().distanceToSqr(Vec3.atCenterOf(pos)) > 3 || !level.isLoaded(pos)) return null;
                BlockState state = level.getBlockState(pos);
                if (Sightings.door(state)) {
                    BlockPos base = Sightings.doorBase(pos, state);
                    return new Spot(PingKind.DOOR, new Target(Vec3.atCenterOf(base), base, aim.face(), null), null);
                }
                // A bed: its head.
                Beds.Bed bed = Beds.at(level, pos);
                if (bed != null) return new Spot(PingKind.BED, new Target(Vec3.atBottomCenterOf(bed.head()), bed.head(), aim.face(), null), null);
                return new Spot(PingKind.GROUND, new Target(aim.at(), pos, aim.face(), null), null);
            }
        }
        return null;
    }

    // --- the word to go in

    /**
     * The way in his word on {@code spot} is for: his standing order to the one he selected, or to all, if it is a way in
     * through that very door (or, for a wall, within a block of the wall's spot). Null for none.
     */
    static @Nullable Order breachHere(Orders orders, Spot spot) {
        UUID to = orders.selected();
        Order o = to != null ? orders.standing(to) : orders.squad(OrderKind.Slot.STANDING);
        BlockPos at = spot.target().block();
        if (o == null || !o.kind().breach() || o.target() == null || o.target().block() == null || at == null) return null;
        BlockPos b = o.target().block();
        if (o.kind() == OrderKind.WALL_CHARGE) {
            return spot.kind() == PingKind.GROUND && Math.abs(at.getX() - b.getX()) + Math.abs(at.getZ() - b.getZ()) <= 1 && Math.abs(at.getY() - b.getY()) <= 2 ? o : null;
        }
        return spot.kind() == PingKind.DOOR && at.equals(b) ? o : null;
    }

    /** Whether {@code spot} is the side of a block one could blow a way in through: a solid block, hit on a side. */
    static boolean wall(ServerLevel level, Spot spot) {
        Target t = spot.target();
        return spot.kind() == PingKind.GROUND && t.block() != null && t.face() != null && t.face().getAxis().isHorizontal()
                && !level.getBlockState(t.block()).getCollisionShape(level, t.block()).isEmpty();
    }

    /** {@code player} gives the word to go in on {@code breach}: the brain hears it, and his squad sees it on the spot. */
    private static void word(ServerPlayer player, Orders orders, Order breach, Spot spot, long now) {
        NeoForge.EVENT_BUS.post(new SquadEvent.Word(player, breach));
        mark(player, orders, spot, OrderKind.GO, breach.to(), now);
    }

    // --- what an order does

    private static void order(ServerPlayer player, Orders orders, Order order, @Nullable Spot shown) {
        for (Entity e : recipients(player)) if (e instanceof CompanionEntity c && (c.together().music().active() || c.together().sofa().active() || c.together().room().active())
                && (order.to() == null || order.to().equals(c.getUUID()))) c.together().end();
        if (orders.engagement() == Engagement.SILENT && order.kind().explosive()) {
            player.displayClientMessage(Component.translatable("apoc_companion.field.hold"), true);
            return;
        }
        if (order.kind() == OrderKind.RESUPPLY) {
            if (shown == null || shown.entity() == null) return;
            int sent = orders.supplies().dispatch(player, shown.entity(), order.to(), order.givenAt());
            if (sent == 0) {
                mark(player, orders, shown, null, null, order.givenAt());
                player.displayClientMessage(Component.translatable("apoc_companion.supply.none"), true);
                return;
            }
            // As any order that reaches her, it ends one to lie down she has not yet carried out.
            for (Entity e : recipients(player)) if (orders.supplies().going(e.getUUID())) {
                orders.search().cancel(e.getUUID(), false);
                orders.bedDone(e.getUUID());
                orders.downtime().cancel(e.getUUID());
            }
            player.displayClientMessage(Component.translatable("apoc_companion.supply.sent", sent), true);
        } else orders.give(order);
        NeoForge.EVENT_BUS.post(new SquadEvent.Ordered(player, order));
        if (shown != null) mark(player, orders, shown, order.kind(), order.to(), order.givenAt());
        else toSquad(player, new SquadPayloads.NotePayload(player.getUUID(), player.getGameProfile().getName(), Optional.of(order.kind()),
                name(player, order.to()), Optional.empty()));
    }

    /** {@code player}'s new ping, in place of the one before, shown to his squad. */
    private static void mark(ServerPlayer player, Orders orders, Spot spot, @Nullable OrderKind order, @Nullable UUID to, long now) {
        int ticks = SquadConfig.pingTicks();
        Ping ping = new Ping(spot.kind(), spot.target(), order, now, now + ticks);
        orders.ping(ping);
        NeoForge.EVENT_BUS.post(new SquadEvent.Pinged(player, ping));
        toSquad(player, new SquadPayloads.MarkPayload(player.getUUID(), player.getGameProfile().getName(), spot.kind(), spot.target().pos(),
                spot.entity() != null ? spot.entity().getId() : -1, Optional.ofNullable(order), order != null ? name(player, to) : Optional.empty(), ticks));
    }

    private static void engage(ServerPlayer player, Orders orders, Engagement engagement) {
        orders.engage(engagement);
        if (engagement == Engagement.SILENT) {
            for (Entity entity : recipients(player)) if (entity instanceof CompanionEntity her)
                dev.apoc.companion.speech.Reactions.hush(her);
        }
        NeoForge.EVENT_BUS.post(new SquadEvent.Engaged(player, engagement));
        toSquad(player, new SquadPayloads.NotePayload(player.getUUID(), player.getGameProfile().getName(), Optional.empty(), Optional.empty(),
                Optional.of(engagement)));
        sendState(player);
    }

    private static void select(ServerPlayer player, Orders orders, @Nullable Entity companion) {
        orders.select(companion != null ? companion.getUUID() : null);
        NeoForge.EVENT_BUS.post(new SquadEvent.Selected(player, companion));
        sendState(player);
    }

    /** The name of the companion an order is for; empty for the whole squad. */
    private static Optional<Component> name(ServerPlayer player, @Nullable UUID to) {
        if (to == null) return Optional.empty();
        Entity her = player.serverLevel().getEntity(to);
        return Optional.of(her != null ? her.getDisplayName() : Component.translatable("apoc_companion.squad.companion"));
    }

    /** To everyone in {@code player}'s squad who is in his level, him too. */
    private static void toSquad(ServerPlayer player, CustomPacketPayload payload) {
        for (ServerPlayer mate : SquadView.get().onlineSquad(player)) {
            if (mate.level() == player.level() && mate.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(mate, payload);
        }
    }

    /** {@code player}'s own command state, for his screen. */
    static void sendState(ServerPlayer player) {
        Orders orders = orders(player);
        UUID selected = orders.selected();
        Entity her = selected != null ? player.serverLevel().getEntity(selected) : null;
        SquadPayloads.StatePayload state = new SquadPayloads.StatePayload(orders.engagement(), her != null ? her.getId() : -1,
                selected == null ? Optional.empty() : Optional.of(her != null ? her.getDisplayName() : Component.translatable("apoc_companion.squad.companion")),
                orders.downtime().relaxed(), selected == null
                        ? (int) recipients(player).stream().filter(e -> orders.search().following(e.getUUID())).count()
                        : orders.search().following(selected) ? 1 : 0, orders.search().valueMode());
        if (player.connection != null && player.connection.hasChannel(state)) PacketDistributor.sendToPlayer(player, state);
    }

    /** Recalled companions cannot be selected for orders targeting a world entity. */
    public static void recalled(MinecraftServer server, UUID owner, UUID id) {
        Orders orders = ORDERS.get(owner);
        if (orders == null) return;
        orders.downtime().cancel(id);
        orders.supplies().cancel(id);
        orders.search().cancel(id, true);
        if (id.equals(orders.selected())) {
            orders.select(null);
            ServerPlayer player = server.getPlayerList().getPlayer(owner);
            if (player != null) sendState(player);
        }
    }

    /** She follows {@code owner} from now on. A summon must not send her back to a hold point from the previous deployment, nor a story that has brought her to him. */
    public static void returned(ServerPlayer owner, UUID id) {
        Orders orders = orders(owner);
        orders.give(new Order(OrderKind.FOLLOW, null, id, owner.level().getGameTime()));
        sendState(owner);
    }

    // --- keeping the orders true

    /** Focus fire on the dead, and helping them up, ends; a dead companion is no longer selected. */
    @SubscribeEvent
    static void unloaded(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof CompanionEntity c)) return;
        Orders owner = ORDERS.get(c.getOwnerUUID());
        if (owner != null) owner.search().pause(c.getUUID());
    }

    @SubscribeEvent
    static void died(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide() || ORDERS.isEmpty()) return;
        UUID dead = event.getEntity().getUUID();
        ORDERS.forEach((leader, orders) -> {
            orders.search().cancel(dead.equals(leader) ? null : dead, true);
            orders.end(dead, OrderKind.Slot.FOCUS);
            orders.end(dead, OrderKind.Slot.HELP);
            if (dead.equals(orders.selected())) {
                orders.select(null);
                ServerPlayer player = event.getEntity().level().getServer().getPlayerList().getPlayer(leader);
                if (player != null) sendState(player);
            }
        });
    }

    /** Helping someone up ends once they are up. */
    @SubscribeEvent
    static void revived(DownedEvent.Revive event) {
        UUID up = event.entity().getUUID();
        ORDERS.values().forEach(orders -> orders.end(up, OrderKind.Slot.HELP));
    }

    @SubscribeEvent
    static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sendState(player);
    }

    @SubscribeEvent
    static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            orders(player).downtime().cancel(null);
            orders(player).search().cancel(null, true);
            sendState(player);
        }
    }

    @SubscribeEvent
    static void respawned(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sendState(player);
    }

    /** A ping is gone with the player who made it. */
    @SubscribeEvent
    static void loggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        Orders orders = ORDERS.get(event.getEntity().getUUID());
        if (orders != null) {
            orders.clearPing();
            orders.downtime().cancel(null);
            orders.supplies().cancel(null);
            orders.search().cancel(null, true);
        }
    }

    /** The orders belong to the server that kept them: a single player client keeps running after it stops. */
    @SubscribeEvent
    static void stopped(ServerStoppedEvent event) {
        ORDERS.values().forEach(o -> o.search().cancel(null, true));
        ORDERS.clear();
    }
}
