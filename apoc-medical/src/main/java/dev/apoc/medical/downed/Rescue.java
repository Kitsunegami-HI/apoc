package dev.apoc.medical.downed;

import dev.apoc.lib.data.Milestones;
import dev.apoc.lib.service.SquadView;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.Firsts;
import dev.apoc.medical.MedicalConfig;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Getting a downed player up (design doc, medical: downed and lethal wounds): another player holds the use key on them
 * for {@code rescueSeconds}. Holding the key on an entity makes the client send an interaction every four ticks, so a
 * rescuer counts as at it while their last one is under {@link #GRACE} ticks old (room for a lag spike or a jittery
 * connection) and they are within reach and can see the downed player. Rescuers add up (two get them up twice as fast);
 * while anyone is at it the downed clock stands still; once nobody is, the progress wears off a tick a tick rather than
 * all at once. By default anyone who is up can help; with {@code rescueSquadOnly} only squad mates (the lib's
 * {@link SquadView}: apoc-raid's squads, else scoreboard teams). Fake players (a machine clicking) never can.
 *
 * <p>The interaction is the rescue and nothing else: it is cancelled before the held item acts on the downed player.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Rescue {
    /** How long after their last interaction a rescuer still counts as at it, in ticks: three of the four-tick gaps. */
    static final int GRACE = 12;
    /** How far a rescuer may be from the downed player, in blocks (vanilla's entity reach, plus a little). */
    static final double REACH = 4.5;

    /** Per downed player: who is helping and the server tick of their last interaction, and the ticks done so far. */
    private static final class Effort {
        final Map<ServerPlayer, Integer> rescuers = new LinkedHashMap<>();
        int progress;
    }

    private static final Map<ServerPlayer, Effort> EFFORTS = Collections.synchronizedMap(new WeakHashMap<>());

    private Rescue() {}

    /** A rescuer's use key on a downed or fainted player. Both sides, so the client does not also act with the held item. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void interact(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Player target) || !(Downed.is(target) || Downed.fainted(target))) return;
        Player rescuer = event.getEntity();
        if (!canRescue(rescuer, target)) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (rescuer instanceof ServerPlayer r && target instanceof ServerPlayer d) {
            EFFORTS.computeIfAbsent(d, p -> new Effort()).rescuers.put(r, r.server.getTickCount());
        }
    }

    /** Whether {@code rescuer} may help {@code downed} up: up themselves, not a spectator, a squad mate if that is the rule. */
    public static boolean canRescue(Player rescuer, Player downed) {
        if (rescuer == downed || rescuer instanceof FakePlayer || rescuer.isSpectator() || !rescuer.isAlive()
                || Downed.is(rescuer) || Downed.out(rescuer)) return false;
        return !MedicalConfig.value(MedicalConfig.RESCUE_SQUAD_ONLY) || SquadView.get().sameSquad(rescuer, downed);
    }

    /**
     * From the downed clock, each tick: drops rescuers who let go, moved off or lost sight of the downed player, adds a
     * tick of progress for each who is still at it, and gets the player up once it is done; with nobody at it, a tick of
     * progress wears off. Whether anyone is at it (the clock then stands still).
     */
    static boolean tick(ServerPlayer downed) {
        Effort effort = EFFORTS.get(downed);
        if (effort == null) return false;
        int now = downed.server.getTickCount();
        effort.rescuers.entrySet().removeIf(e -> !active(e.getKey(), e.getValue(), downed, now));
        if (effort.rescuers.isEmpty()) {
            if (--effort.progress <= 0) EFFORTS.remove(downed);
            return false;
        }
        effort.progress += effort.rescuers.size();
        if (effort.progress >= MedicalConfig.rescueTicks()) {
            List<ServerPlayer> rescuers = List.copyOf(effort.rescuers.keySet());
            Downed.revive(downed, rescuers.getFirst());
            // The revive event names the first alone.
            for (ServerPlayer rescuer : rescuers) Milestones.grant(rescuer, Firsts.HELP_UP);
        }
        return true;
    }

    /** Waking a temporarily fainted player takes half as long as a full rescue and grants no lethal wound or milestone. */
    static boolean tickFainted(ServerPlayer fainted) {
        Effort effort = EFFORTS.get(fainted);
        if (effort == null) return false;
        int now = fainted.server.getTickCount();
        effort.rescuers.entrySet().removeIf(e -> !active(e.getKey(), e.getValue(), fainted, now));
        if (effort.rescuers.isEmpty()) {
            if (--effort.progress <= 0) EFFORTS.remove(fainted);
            return false;
        }
        effort.progress += effort.rescuers.size();
        if (effort.progress >= wakeTicks()) {
            Downed.wake(fainted, dev.apoc.medical.body.Bodies.of(fainted));
        }
        return true;
    }

    public static int wakeTicks() {
        return Math.max(20, MedicalConfig.rescueTicks() / 2);
    }

    /** Whether a rescuer last seen at {@code seen} is still at it. */
    private static boolean active(ServerPlayer rescuer, int seen, ServerPlayer downed, int now) {
        return now - seen <= GRACE && canRescue(rescuer, downed) && !rescuer.isRemoved() && rescuer.level() == downed.level()
                && rescuer.distanceTo(downed) <= REACH && rescuer.hasLineOfSight(downed);
    }

    /** A downed player who dies or leaves takes their rescue with them, and a rescuer who leaves lets go. */
    @SubscribeEvent
    static void died(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forgetAll(player);
    }

    @SubscribeEvent
    static void left(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forgetAll(player);
    }

    private static void forgetAll(ServerPlayer player) {
        synchronized (EFFORTS) {
            EFFORTS.remove(player);
            for (Effort e : EFFORTS.values()) e.rescuers.remove(player);
        }
    }

    /** How far along getting {@code downed} up (or waking a fainted player) is, 0–1 (wearing off once nobody is at it). */
    public static float progress(ServerPlayer downed) {
        Effort effort = EFFORTS.get(downed);
        int needed = Downed.fainted(downed) ? wakeTicks() : MedicalConfig.rescueTicks();
        return effort == null ? 0 : Math.min(1, effort.progress / (float) needed);
    }

    /** The downed or fainted player {@code rescuer} is helping up right now, if any. */
    public static @Nullable ServerPlayer helping(ServerPlayer rescuer) {
        int now = rescuer.server.getTickCount();
        synchronized (EFFORTS) {
            for (Map.Entry<ServerPlayer, Effort> e : EFFORTS.entrySet()) {
                ServerPlayer downed = e.getKey();
                Integer seen = e.getValue().rescuers.get(rescuer);
                if (seen == null || now - seen > GRACE || downed.isRemoved() || downed.isDeadOrDying()
                        || !(Downed.is(downed) || Downed.fainted(downed))) continue;
                return downed;
            }
        }
        return null;
    }

    /** Forgets any rescue of {@code player} (they are up). */
    static void forget(ServerPlayer player) {
        EFFORTS.remove(player);
    }
}
