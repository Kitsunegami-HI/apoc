package dev.apoc.companion.hub;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.CompanionMenu;
import dev.apoc.companion.Outfit;
import dev.apoc.companion.rescue.Rescues;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.SquadControl;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;

/**
 * What the integrated screen's buttons do, on the server. Each posts the lib's {@code PlayerActionEvent} first
 * ({@code apoc_companion:hub/<action>}; apoc-medical refuses them all to a player who is down or out cold), then: the
 * squad's through the lib's {@link SquadControl} (apoc-raid's rules); a companion's only for her owner: on or off duty
 * ({@link Duty}), the outfit he picks for her (while she can act), her equipment screen (near her, as her own screen keeps to), giving
 * up her rescue while she waits for it, and paying her revival fee while she lies in the infirmary for it ({@link Rescues});
 * recalling her out of the danger zone, her things left behind, is a button of its own.
 */
public final class HubActions {
    /** The buttons. */
    public enum Kind {
        INVITE, ACCEPT, DECLINE, LEAVE, KICK, DUTY_ON, DUTY_OFF, OUTFIT, EQUIPMENT, GIVE_UP, REVIVE, ABANDON, BED_IN, BED_OUT, EXPEDITE, NURSE;

        /**
         * The action posted before it: {@code apoc_companion:hub/<name>}, both duty buttons {@code hub/duty}, giving up her
         * rescue {@code hub/give_up}, her revival fee {@code hub/revive}, her recall out of the danger zone {@code hub/abandon}.
         */
        public ResourceLocation action() {
            return this == DUTY_ON || this == DUTY_OFF ? Duty.ACTION : ApocCompanion.id("hub/" + name().toLowerCase(Locale.ROOT));
        }
    }

    private HubActions() {}

    /** {@link #act(ServerPlayer, Kind, Optional, Optional)}, for every button but the outfits'. */
    public static SquadControl.Outcome act(ServerPlayer player, Kind kind, Optional<UUID> target) {
        return act(player, kind, target, Optional.empty());
    }

    /**
     * {@code player} pressed {@code kind}, about {@code target} (a player or a companion) where it is about one; {@code outfit}
     * is the one picked, for {@link Kind#OUTFIT}.
     */
    public static SquadControl.Outcome act(ServerPlayer player, Kind kind, Optional<UUID> target, Optional<Outfit> outfit) {
        return act(player, kind, target, outfit, 0, -1);
    }

    public static SquadControl.Outcome act(ServerPlayer player, Kind kind, Optional<UUID> target,
                                           Optional<Outfit> outfit, long episode, long value) {
        if (!player.isAlive() || player.isSpectator()) return no("apoc_companion.hub.refused");
        PlayerActionEvent check = PlayerActionEvent.check(player, kind.action());
        if (check.isCanceled()) return SquadControl.Outcome.no(check.reason() != null ? check.reason() : Component.translatable("apoc_companion.hub.refused"));
        SquadControl squads = SquadControl.get();
        return switch (kind) {
            case INVITE -> {
                ServerPlayer to = target.map(id -> player.server.getPlayerList().getPlayer(id)).orElse(null);
                yield to == null ? no("apoc_companion.hub.offline") : squads.invite(player, to);
            }
            case ACCEPT -> squads.accept(player);
            case DECLINE -> squads.decline(player);
            case LEAVE -> squads.leave(player);
            case KICK -> target.isEmpty() ? no("apoc_companion.hub.refused") : squads.kick(player, target.get());
            case DUTY_ON, DUTY_OFF -> target.isEmpty() ? no("apoc_companion.hub.refused") : Duty.set(player, target.get(), kind == Kind.DUTY_ON);
            case OUTFIT -> outfit.isEmpty() ? no("apoc_companion.hub.refused") : outfit(player, target, outfit.get());
            case EQUIPMENT -> equipment(player, target);
            case GIVE_UP -> target.isEmpty() ? no("apoc_companion.hub.refused") : Rescues.giveUp(player, target.get());
            case REVIVE -> target.isEmpty() ? no("apoc_companion.hub.refused") : Rescues.pay(player, target.get());
            case BED_IN, BED_OUT, EXPEDITE, NURSE -> {
                if (target.isEmpty()) yield no("apoc_companion.hub.refused");
                var id = target.get();
                var hires = dev.apoc.companion.recruit.Hires.of(player.server);
                var plan = hires.care(id);
                if (plan == null || plan.episode != episode || hires.of(id).filter(h -> h.owner().equals(player.getUUID())).isEmpty())
                    yield no("apoc_companion.care.busy");
                if (kind == Kind.EXPEDITE) yield dev.apoc.companion.rescue.Ward.expedite(player, id, episode, value);
                if (kind == Kind.NURSE) yield dev.apoc.companion.rescue.Ward.nurse(player, id, value);
                yield Duty.set(player, id, kind == Kind.BED_IN);
            }
            case ABANDON -> target.isEmpty() ? no("apoc_companion.hub.refused") : Duty.set(player, target.get(), false, true);
        };
    }

    /** {@code outfit} on her, as her equipment screen's list does: hers, loaded and able to act. */
    private static SquadControl.Outcome outfit(ServerPlayer player, Optional<UUID> target, Outfit outfit) {
        CompanionEntity her = his(player, target);
        if (her == null) return no("apoc_companion.duty.not_yours");
        if (!Duty.canAct(her)) return SquadControl.Outcome.no(Component.translatable("apoc_companion.duty.cannot_act", her.getDisplayName()));
        if (!her.persona().outfits().contains(outfit)) return no("apoc_companion.hub.refused");
        outfit.putOn(her);
        return SquadControl.Outcome.done(Component.translatable("apoc_companion.hub.outfit.changed", her.getDisplayName(), outfit.label(her.character().getPath())));
    }

    /** Her equipment screen, if she is near enough for it ({@link HubViews#inReach}). */
    private static SquadControl.Outcome equipment(ServerPlayer player, Optional<UUID> target) {
        CompanionEntity her = his(player, target);
        if (her == null) return no("apoc_companion.duty.not_yours");
        if (!HubViews.inReach(player, her)) return SquadControl.Outcome.no(Component.translatable("apoc_companion.hub.equipment.far", her.getDisplayName()));
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new CompanionMenu(id, inventory, her), her.getDisplayName()),
                buf -> buf.writeVarInt(her.getId()));
        return SquadControl.Outcome.done(Component.translatable("apoc_companion.hub.equipment.open", her.getDisplayName()));
    }

    /** The companion {@code target}, loaded somewhere, if she is {@code player}'s; null otherwise. */
    private static @Nullable CompanionEntity his(ServerPlayer player, Optional<UUID> target) {
        CompanionEntity her = target.map(id -> Whereabouts.find(player.server, id)).orElse(null);
        return her != null && player.getUUID().equals(her.getOwnerUUID()) ? her : null;
    }

    private static SquadControl.Outcome no(String key) {
        return SquadControl.Outcome.no(Component.translatable(key));
    }
}
