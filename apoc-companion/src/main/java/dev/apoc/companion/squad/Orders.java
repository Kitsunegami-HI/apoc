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
 * stands until the next order of its slot to her or to all. Also his live ping.
 */
public final class Orders {
    private Engagement engagement = Engagement.DEFAULT;
    private @Nullable UUID selected;
    private final EnumMap<OrderKind.Slot, Order> squad = new EnumMap<>(OrderKind.Slot.class);
    private final Map<UUID, EnumMap<OrderKind.Slot, Order>> own = new HashMap<>();
    private @Nullable Ping ping;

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
