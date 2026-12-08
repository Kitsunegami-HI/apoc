package dev.apoc.medical.downed;

import dev.apoc.lib.service.SquadView;
import dev.apoc.medical.ApocMedical;
import dev.apoc.medical.MedicalConfig;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Getting a downed player up (design doc, medical: downed and lethal wounds): another player holds the use key on them
 * for {@code rescueSeconds}. Holding the key on an entity makes the client send an interaction every four ticks, so a
 * rescuer counts as at it while their last one is under {@link #GRACE} ticks old and they are still within reach.
 * Rescuers add up (two get them up twice as fast); while anyone is at it the downed clock stands still; once nobody is,
 * the progress is lost. By default anyone who is up can help; with {@code rescueSquadOnly} only squad mates (the lib's
 * {@link SquadView}: apoc-raid's squads, else scoreboard teams).
 *
 * <p>The interaction is the rescue and nothing else: it is cancelled before the held item acts on the downed player.
 */
@EventBusSubscriber(modid = ApocMedical.MODID)
public final class Rescue {
    /** How long after their last interaction a rescuer still counts as at it, in ticks: a little over the 4 between. */
    static final int GRACE = 6;
    /** How far a rescuer may be from the downed player, in blocks (vanilla's entity reach, plus a little). */
    static final double REACH = 4.5;

    /** Per downed player: who is helping and the server tick of their last interaction, and the ticks done so far. */
    private static final class Effort {
        final Map<ServerPlayer, Integer> rescuers = new LinkedHashMap<>();
        int progress;
    }

    private static final Map<ServerPlayer, Effort> EFFORTS = Collections.synchronizedMap(new WeakHashMap<>());

    private Rescue() {}

    /** A rescuer's use key on a downed player. Both sides, so the client does not also act with the held item. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void interact(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Player downed) || !Downed.is(downed)) return;
        Player rescuer = event.getEntity();
        if (!canRescue(rescuer, downed)) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (rescuer instanceof ServerPlayer r && downed instanceof ServerPlayer d) {
            EFFORTS.computeIfAbsent(d, p -> new Effort()).rescuers.put(r, r.server.getTickCount());
        }
    }

    /** Whether {@code rescuer} may help {@code downed} up: up themselves, not a spectator, a squad mate if that is the rule. */
    public static boolean canRescue(Player rescuer, Player downed) {
        if (rescuer == downed || rescuer.isSpectator() || !rescuer.isAlive() || Downed.is(rescuer)) return false;
        return !MedicalConfig.value(MedicalConfig.RESCUE_SQUAD_ONLY) || SquadView.get().sameSquad(rescuer, downed);
    }

    /**
     * From the downed clock, each tick: drops rescuers who let go or moved off, adds a tick of progress for each who is
     * still at it, and gets the player up once it is done. Whether anyone is at it (the clock then stands still).
     */
    static boolean tick(ServerPlayer downed) {
        Effort effort = EFFORTS.get(downed);
        if (effort == null) return false;
        int now = downed.server.getTickCount();
        effort.rescuers.entrySet().removeIf(e -> now - e.getValue() > GRACE || !canRescue(e.getKey(), downed)
                || e.getKey().isRemoved() || e.getKey().level() != downed.level() || e.getKey().distanceTo(downed) > REACH);
        if (effort.rescuers.isEmpty()) {
            EFFORTS.remove(downed);
            return false;
        }
        effort.progress += effort.rescuers.size();
        if (effort.progress >= MedicalConfig.rescueTicks()) Downed.revive(downed, effort.rescuers.keySet().iterator().next());
        return true;
    }

    /** How far along getting {@code downed} up is, 0–1; 0 when nobody is at it. */
    public static float progress(ServerPlayer downed) {
        Effort effort = EFFORTS.get(downed);
        return effort == null ? 0 : Math.min(1, effort.progress / (float) MedicalConfig.rescueTicks());
    }

    /** The downed player {@code rescuer} is helping up right now, if any. */
    public static @Nullable ServerPlayer helping(ServerPlayer rescuer) {
        synchronized (EFFORTS) {
            for (Map.Entry<ServerPlayer, Effort> e : EFFORTS.entrySet()) if (e.getValue().rescuers.containsKey(rescuer)) return e.getKey();
        }
        return null;
    }

    /** Forgets any rescue of {@code player} (they are up). */
    static void forget(ServerPlayer player) {
        EFFORTS.remove(player);
    }
}
