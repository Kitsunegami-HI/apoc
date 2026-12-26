package dev.apoc.companion.squad;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;

/**
 * One player's orders to his companions, kept on the server for the squad brain to read: the rule of engagement, the
 * companion he has selected, and in each {@linkplain OrderKind.Slot slot} the order for the whole squad and those given
 * to one companion since. An order to the whole squad replaces, in its slot, the orders given to one; an order to one
 * stands until the next order of its slot to her or to all. An order to lie down in a bed ({@link OrderKind#LIE_DOWN}) is
 * always to one, and ends once she lies there ({@link #bedDone}) or any other order reaches her. Also his live ping.
 */
public final class Orders {
    private Engagement engagement = Engagement.DEFAULT;
    private @Nullable UUID selected;
    private final EnumMap<OrderKind.Slot, Order> squad = new EnumMap<>(OrderKind.Slot.class);
    private final Map<UUID, EnumMap<OrderKind.Slot, Order>> own = new HashMap<>();
    private @Nullable Ping ping;
    private final Downtime downtime = new Downtime();

    public Downtime downtime() { return downtime; }

    private final FieldTrips search = new FieldTrips();

    public FieldTrips search() { return search; }

    private final Resupply supplies = new Resupply();

    public Resupply supplies() { return supplies; }

    public Orders() {
        squad.put(OrderKind.Slot.STANDING, Order.START);
    }

    public Engagement engagement() {
        return engagement;
    }

    /** Sets the rule of engagement; whether it changed. */
    public boolean engage(Engagement engagement) {
        boolean changed = this.engagement != engagement;
        this.engagement = engagement;
        if (engagement == Engagement.SILENT) {
            // Do not leave a priming or throwing order waiting to resume when silence is lifted.
            var slot = OrderKind.Slot.STANDING;
            if (squad.get(slot).kind().explosive()) squad.put(slot, Order.START);
            for (var personal : own.values()) {
                var order = personal.get(slot);
                if (order != null && order.kind().explosive()) personal.put(slot, Order.START);
            }
        }
        return changed;
    }

    /** The companion the next orders are for; null for the whole squad. */
    public @Nullable UUID selected() {
        return selected;
    }

    public void select(@Nullable UUID companion) {
        selected = companion;
    }

    public void give(Order order) {
        OrderKind.Slot slot = order.kind().slot();
        downtime.cancel(order.to());
        search.cancel(order.to(), false);
        if (slot == OrderKind.Slot.STANDING || slot == OrderKind.Slot.BED || slot == OrderKind.Slot.HELP)
            supplies.cancel(order.to());
        // Any other order that reaches her ends one to lie down she has not yet carried out.
        if (slot != OrderKind.Slot.BED) {
            for (Map.Entry<UUID, EnumMap<OrderKind.Slot, Order>> e : own.entrySet()) {
                if (order.to() == null || order.to().equals(e.getKey())) e.getValue().remove(OrderKind.Slot.BED);
            }
            own.values().removeIf(Map::isEmpty);
        } else if (order.to() == null) {
            // One goes to lie down, never the whole squad (whom, the command key's server side decides).
            return;
        }
        if (order.to() == null) {
            squad.put(slot, order);
            for (EnumMap<OrderKind.Slot, Order> hers : own.values()) hers.remove(slot);
            own.values().removeIf(Map::isEmpty);
        } else {
            own.computeIfAbsent(order.to(), id -> new EnumMap<>(OrderKind.Slot.class)).put(slot, order);
        }
    }

    /** {@code companion}'s order in {@code slot}: hers if she was given one since the squad's, else the squad's; null for none. */
    public @Nullable Order order(OrderKind.Slot slot, UUID companion) {
        EnumMap<OrderKind.Slot, Order> hers = own.get(companion);
        Order order = hers == null ? null : hers.get(slot);
        return order != null ? order : squad.get(slot);
    }

    /** Where {@code companion} is to be: follow, hold, move, regroup, retreat, stack or hold a door. Never null. */
    public Order standing(UUID companion) {
        Order order = order(OrderKind.Slot.STANDING, companion);
        return order != null ? order : Order.START;
    }

    public @Nullable Order focus(UUID companion) {
        return order(OrderKind.Slot.FOCUS, companion);
    }

    public @Nullable Order help(UUID companion) {
        return order(OrderKind.Slot.HELP, companion);
    }

    /** The bed {@code companion} is to go and lie down in ({@link OrderKind#LIE_DOWN}); null for none. */
    public @Nullable Order bed(UUID companion) {
        EnumMap<OrderKind.Slot, Order> hers = own.get(companion);
        return hers == null ? null : hers.get(OrderKind.Slot.BED);
    }

    /** {@code companion}'s order to lie down is over: she lies there, or cannot. Whether she had one. */
    public boolean bedDone(UUID companion) {
        EnumMap<OrderKind.Slot, Order> hers = own.get(companion);
        if (hers == null || hers.remove(OrderKind.Slot.BED) == null) return false;
        if (hers.isEmpty()) own.remove(companion);
        return true;
    }

    /** The whole squad's order in {@code slot}; null for none. */
    public @Nullable Order squad(OrderKind.Slot slot) {
        return squad.get(slot);
    }

    /**
     * Ends the orders about {@code entity} that end with it: focus fire on it once it is dead, helping it up once it is up
     * or dead. Whether any did.
     */
    public boolean end(UUID entity, OrderKind.Slot slot) {
        boolean ended = about(squad.get(slot), entity) && squad.remove(slot) != null;
        for (Iterator<EnumMap<OrderKind.Slot, Order>> it = own.values().iterator(); it.hasNext(); ) {
            EnumMap<OrderKind.Slot, Order> hers = it.next();
            if (about(hers.get(slot), entity)) {
                hers.remove(slot);
                ended = true;
            }
            if (hers.isEmpty()) it.remove();
        }
        return ended;
    }

    private static boolean about(@Nullable Order order, UUID entity) {
        return order != null && order.target() != null && entity.equals(order.target().entity());
    }

    /** His live ping at {@code now} (game time); null for none, or once it has gone. */
    public @Nullable Ping ping(long now) {
        if (ping != null && now >= ping.until()) ping = null;
        return ping;
    }

    /** His new ping, in place of the one before. */
    public void ping(Ping ping) {
        this.ping = ping;
    }

    public void clearPing() {
        ping = null;
    }
}
