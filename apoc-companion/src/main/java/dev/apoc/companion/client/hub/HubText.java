package dev.apoc.companion.client.hub;

import dev.apoc.companion.hub.HubView;
import dev.apoc.companion.squad.Engagement;
import dev.apoc.companion.squad.OrderKind;
import dev.apoc.ui.client.UiSkin;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** The integrated screen's words for what the server sent: how someone is, their health, where they are, their order. */
final class HubText {
    private static final Component NONE = Component.literal("—");

    private HubText() {}

    /** How one is; a player away is offline, a companion away not known. */
    static Component state(HubView.State state, boolean player) {
        if (state == HubView.State.AWAY && player) return Component.translatable("apoc_companion.hub.state.offline");
        return Component.translatable("apoc_companion.hub.state." + state.name().toLowerCase(Locale.ROOT));
    }

    /** The skin's colour for a state: well, in trouble, or out of it. */
    static int stateColour(HubView.State state) {
        UiSkin skin = UiSkin.get();
        return switch (state) {
            case FINE -> skin.colour(UiSkin.POSITIVE);
            case DOWNED, RESTING, RETURNING -> skin.colour(UiSkin.WARNING);
            case OUT, AWAITING -> skin.colour(UiSkin.NEGATIVE);
            case DEAD, AWAY, INFIRMARY, STORED, DISTANT -> skin.colour(UiSkin.MUTED);
        };
    }

    /** {@code seconds} as a clock: minutes and seconds ({@code 29:05}). */
    static String clock(int seconds) {
        int s = Math.max(0, seconds);
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** Health in short: a percentage; a dash for not known. */
    static Component health(float health) {
        return health < 0 ? NONE : Component.translatable("apoc_companion.hub.health", Math.round(health * 100));
    }

    /**
     * Where someone is from the player: with him (within {@link Bearing#WITH_YOU}), so far that way (an arrow as he faces
     * and the point of the compass), in another dimension, or not known; {@code short} for a list's narrow column (the
     * arrow alone, no compass). Where she was last seen, not now, says so.
     */
    static Component where(Optional<HubView.Spot> spot, boolean brief) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (spot.isEmpty() || me == null) return brief ? NONE : Component.translatable("apoc_companion.hub.where.unknown");
        HubView.Spot s = spot.get();
        Component where;
        if (!s.dimension().equals(me.level().dimension().location())) {
            where = Component.translatable("apoc_companion.hub.where.elsewhere", dimension(s.dimension()));
        } else {
            Vec3 at = Vec3.atBottomCenterOf(s.pos());
            double dx = at.x - me.getX(), dz = at.z - me.getZ();
            double distance = Math.sqrt(dx * dx + dz * dz + (at.y - me.getY()) * (at.y - me.getY()));
            if (distance < Bearing.WITH_YOU) where = Component.translatable("apoc_companion.hub.where.near");
            else {
                Component arrow = Component.literal(Bearing.arrow(dx, dz, me.getYRot()));
                where = brief ? Component.translatable("apoc_companion.hub.where.brief", Math.round(distance), arrow)
                        : Component.translatable("apoc_companion.hub.where.far", Math.round(distance), arrow,
                                Component.translatable("apoc_companion.hub.compass." + Bearing.compass(dx, dz)));
            }
        }
        return s.live() ? where : Component.translatable("apoc_companion.hub.where.last", where);
    }

    /** A dimension's name: its translation if a mod gives one ({@code dimension.<namespace>.<path>}), else its path. */
    static Component dimension(ResourceLocation id) {
        return Component.translatableWithFallback("dimension." + id.getNamespace() + "." + id.getPath().replace('/', '.'), id.getPath());
    }

    static Component order(OrderKind order) {
        return Component.translatable("apoc_companion.order." + order.key());
    }

    static Component engagement(Engagement engagement) {
        return Component.translatable("apoc_companion.engagement." + engagement.key());
    }

    /** A companion's order and her owner's rule of engagement, in one. */
    static Component orders(Optional<OrderKind> order, Optional<Engagement> engagement) {
        if (order.isEmpty()) return Component.empty();
        return engagement.isEmpty() ? order(order.get())
                : Component.translatable("apoc_companion.hub.orders", order(order.get()), engagement(engagement.get()));
    }

    /** The kind of gun, as the server named it; nothing for none. */
    static Component gunClass(String gunClass) {
        return gunClass.isEmpty() ? Component.empty() : Component.translatable("apoc_companion.hub.gun." + gunClass);
    }

    /** A count; a dash for not known (below 0). */
    static Component count(int n) {
        return n < 0 ? NONE : Component.literal(Integer.toString(n));
    }
}
