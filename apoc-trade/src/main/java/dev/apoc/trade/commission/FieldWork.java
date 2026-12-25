package dev.apoc.trade.commission;

import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.place.Place;
import dev.apoc.trade.place.Site;
import dev.apoc.trade.point.TradeIcon;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * What players do for a commission at the spots it names: going there ({@link Goal.Visit}), working there
 * ({@link Goal.Work}) and taking what lies there ({@link Goal.Fetch}). For the latter two a {@link CommissionPoint} floats
 * at the spot. Used once, the work goes on for its time by itself while the player stays by it.
 */
@EventBusSubscriber(modid = ApocTrade.MODID)
public final class FieldWork {
    /** The action posted as a {@link PlayerActionEvent} before a player begins to work at a spot or takes what lies there. */
    public static final ResourceLocation ACTION = ApocTrade.id("commission_work");
    /** Where each player is is looked at this often, in ticks. */
    static final int EVERY = 10;
    /** From how far, in blocks, what floats at a spot is there for a player. */
    static final int NEAR = 24;
    /** How far from it a player may go while working at it: reach, and a little. */
    static final double STAYS = 4;

    private record Spot(ResourceKey<Level> dimension, BlockPos at, ResourceLocation commission, int goal) {}

    /** What floats where. */
    private static final Map<Spot, CommissionPoint> POINTS = new HashMap<>();

    /** Somebody at work: on what, and since when (the server's ticks). */
    private record Work(Spot spot, CommissionPoint point, int since) {}

    private static final Map<UUID, Work> WORKING = new HashMap<>();

    private FieldWork() {}

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        tick(player);
        if ((player.tickCount + player.getId()) % EVERY == 0) look(player);
    }

    /** Looks at where {@code player} is: what they came to see is seen, and what they are to do near by floats there. */
    public static void look(ServerPlayer player) {
        if (player.isSpectator() || !player.isAlive()) return;
        for (Commissions.Open o : Commissions.open(player)) {
            if (o.site() == null || !o.site().dimension().equals(player.level().dimension())) continue;
            if (o.goal() instanceof Goal.Visit visit) {
                if (o.at(player.level(), player.blockPosition()) && visit.common().holds(player, player)) Commissions.credit(player, o.id(), o.commission(), o.index(), 1);
                continue;
            }
            at(o).filter(at -> at.closerToCenterThan(player.position(), NEAR) && player.serverLevel().isLoaded(at)).ifPresent(at -> show(player, o, at));
        }
    }

    /** The block goal {@code o} is done in, if it is done in one. */
    private static Optional<BlockPos> at(Commissions.Open o) {
        if (!(o.goal() instanceof Goal.Work) && !(o.goal() instanceof Goal.Fetch) || o.site() == null) return Optional.empty();
        Place place = o.commission().where().orElse(null);
        Place.Spot spot = place == null ? null : place.spots().get(o.goal().common().at().orElseThrow());
        return spot == null ? Optional.empty() : Optional.of(o.site().at(place, spot.middle()));
    }

    private static void show(ServerPlayer player, Commissions.Open o, BlockPos at) {
        Spot spot = new Spot(player.level().dimension(), at, o.id(), o.index());
        CommissionPoint point = POINTS.get(spot);
        if (o.goal() instanceof Goal.Fetch && Carried.count(player, s -> CommissionItem.is(s, o.errand(), o.index())) > 0) {
            if (point != null) point.notFor(player);
            return;
        }
        if (point != null && !point.isRemoved()) {
            point.keepFor(player);
            return;
        }
        point = CommissionPoint.of(player.level(), look(o));
        Vec3 middle = Vec3.atBottomCenterOf(at);
        // Over what has come to lie there since it was drawn: a ruin's rubble.
        double up = 0.2 + Mth.clamp(player.level().getBlockState(at).getCollisionShape(player.level(), at).max(Direction.Axis.Y), 0, 1);
        while (floats(spot, middle.y + up)) up += 0.5;
        point.setPos(middle.x, middle.y + up, middle.z);
        point.keepFor(player);
        if (player.serverLevel().addFreshEntity(point)) POINTS.put(spot, point);
    }

    /** Whether something floats at height {@code y} where {@code spot} is already: another thing to do there. */
    private static boolean floats(Spot spot, double y) {
        return POINTS.entrySet().stream().anyMatch(e -> !e.getValue().isRemoved() && e.getKey().at.equals(spot.at) && e.getKey().dimension.equals(spot.dimension)
                && Math.abs(e.getValue().getY() - y) < 0.1);
    }

    private static ItemStack look(Commissions.Open o) {
        if (o.goal() instanceof Goal.Fetch) return CommissionItem.of(o.errand(), o.commission(), o.index());
        return new ItemStack(o.goal().type().equals("mark") ? TradeIcon.MARK : TradeIcon.INSPECT);
    }

    /**
     * {@code player} used {@code used}. Of several things to do at that spot it is the one they used that is done, or if that
     * cannot be done now, one that can.
     */
    static void use(ServerPlayer player, CommissionPoint used) {
        Spot there = spot(used).orElse(null);
        if (there == null) return;
        List<Commissions.Open> here = Commissions.open(player).stream().filter(o -> at(o).filter(there.at::equals).isPresent() && o.site().dimension().equals(there.dimension)
                && point(there, o).filter(p -> p.isFor(player)).isPresent()).sorted(Comparator.comparing(o -> point(there, o).orElseThrow() != used)).toList();
        Commissions.Open o = here.stream().filter(one -> able(player, one)).findFirst().or(() -> here.stream().findFirst()).orElse(null);
        if (o == null) return;
        CommissionPoint point = point(there, o).orElseThrow();
        Work working = WORKING.get(player.getUUID());
        if (working != null && working.point == point) return;
        PlayerActionEvent check = PlayerActionEvent.check(player, ACTION);
        if (check.isCanceled()) {
            if (check.reason() != null) player.displayClientMessage(check.reason(), true);
            return;
        }
        if (!o.goal().common().holds(player, player)) {
            player.displayClientMessage(o.goal().describe(player, o.commission().where()), true);
            return;
        }
        if (o.goal() instanceof Goal.Fetch) {
            fetch(player, o, point);
        } else if (o.goal() instanceof Goal.Work w && !lacks(player, w)) {
            WORKING.put(player.getUUID(), new Work(spot(point).orElseThrow(), point, player.server.getTickCount()));
        }
    }

    /** What floats at {@code there} for {@code o}. */
    private static Optional<CommissionPoint> point(Spot there, Commissions.Open o) {
        return Optional.ofNullable(POINTS.get(new Spot(there.dimension, there.at, o.id(), o.index()))).filter(p -> !p.isRemoved());
    }

    /** Whether {@code player} can do {@code o} as things stand. */
    private static boolean able(ServerPlayer player, Commissions.Open o) {
        return o.goal().common().holds(player, player) && !(o.goal() instanceof Goal.Work w && tooFew(player, w));
    }

    private static Optional<Spot> spot(CommissionPoint point) {
        return POINTS.entrySet().stream().filter(e -> e.getValue() == point).map(Map.Entry::getKey).findFirst();
    }

    /** What {@code player} is to do at {@code point}. */
    private static Optional<Commissions.Open> open(ServerPlayer player, CommissionPoint point) {
        return spot(point).flatMap(spot -> Commissions.open(player).stream()
                .filter(o -> o.id().equals(spot.commission) && o.index() == spot.goal && at(o).filter(spot.at::equals).isPresent()).findFirst());
    }

    private static void fetch(ServerPlayer player, Commissions.Open o, CommissionPoint point) {
        ItemStack thing = CommissionItem.of(o.errand(), o.commission(), o.index());
        Component name = thing.getHoverName();
        if (!player.getInventory().add(thing)) {
            player.displayClientMessage(Component.translatable("apoc_trade.commission.full"), true);
            return;
        }
        point.notFor(player);
        player.displayClientMessage(Component.translatable("apoc_trade.commission.fetched", name), false);
    }

    /** Whether {@code player} has too few of what {@code work} uses up. */
    private static boolean tooFew(ServerPlayer player, Goal.Work work) {
        return work.uses().isPresent() && Carried.count(player, work.uses().get()) < work.items();
    }

    /** The same; and they are told. */
    private static boolean lacks(ServerPlayer player, Goal.Work work) {
        if (!tooFew(player, work)) return false;
        Ingredient uses = work.uses().get();
        // Of a tag or several things only the first has a name; the goal's own words say it then.
        player.displayClientMessage(work.common().text().filter(text -> !When.named(uses)).orElseGet(() -> Component.translatable("apoc_trade.commission.lacks", work.items(), When.name(uses))), true);
        return true;
    }

    /** A tick of what {@code player} is at, if they are at anything. */
    public static void tick(ServerPlayer player) {
        Work working = WORKING.get(player.getUUID());
        if (working == null) return;
        Commissions.Open o = open(player, working.point).orElse(null);
        if (o == null || !(o.goal() instanceof Goal.Work w) || working.point.isRemoved()) {
            WORKING.remove(player.getUUID());
            return;
        }
        if (!player.isAlive() || player.level() != working.point.level() || player.distanceToSqr(working.point) > STAYS * STAYS
                || PlayerActionEvent.check(player, ACTION).isCanceled()) {
            WORKING.remove(player.getUUID());
            player.displayClientMessage(Component.translatable("apoc_trade.commission.left"), true);
            return;
        }
        int done = player.server.getTickCount() - working.since;
        if (done < w.ticks()) {
            if (done % 4 == 0) player.displayClientMessage(Component.translatable("apoc_trade.commission.working." + w.type(), 100 * done / w.ticks()), true);
            return;
        }
        WORKING.remove(player.getUUID());
        if (lacks(player, w)) return;
        w.uses().ifPresent(uses -> Carried.take(player, uses, w.items()));
        working.point.notFor(player);
        player.displayClientMessage(Component.translatable("apoc_trade.commission.worked." + w.type()), true);
        Commissions.credit(player, o.id(), o.commission(), o.index(), 1);
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        WORKING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 100 == 0) POINTS.values().removeIf(CommissionPoint::isRemoved);
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        POINTS.clear();
        WORKING.clear();
    }

    /** What floats in {@code level} for {@code player}: for GameTests. */
    public static List<CommissionPoint> points(ServerPlayer player) {
        return POINTS.values().stream().filter(p -> !p.isRemoved() && p.isFor(player) && p.level() == player.level()).toList();
    }
}
