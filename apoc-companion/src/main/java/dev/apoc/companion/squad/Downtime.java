package dev.apoc.companion.squad;

import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.Formation;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.hub.Duty;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The owner's preference and temporary invitations. These never change the rules of engagement. */
public final class Downtime {
    /** A shared start time for one invitation, not a lock. A blocked guest never holds the others indefinitely. */
    public static final class Table {
        private final Set<UUID> waiting = new HashSet<>();
        private long first = -1;
        private long start = -1;

        public boolean ready(UUID guest, long now) {
            waiting.remove(guest);
            if (first < 0) first = now;
            if (start < 0 && (waiting.isEmpty() || now - first >= 120)) start = now + 8;
            return start >= 0 && now >= start;
        }
    }

    public record Place(Vec3 centre, Vec3 seat, long invited, ResourceKey<Level> dimension, Table table) {}

    private final Map<UUID, Place> places = new HashMap<>();
    private boolean relaxed;
    private long nextAsk, nextTurn;

    public boolean turnAvailable(long now) { return relaxed && now >= nextTurn; }
    public void takeTurn(long now) { nextTurn = now + 1200; asked(now); }

    public boolean mayAsk(long now) { return relaxed && now >= nextAsk; }
    public void asked(long now) { nextAsk = now + 4800; }
    private long lastShared = Long.MIN_VALUE / 2;

    public boolean relaxed() { return relaxed; }

    public void toggle() {
        relaxed = !relaxed;
        cancel(null);
    }

    public void cancel(@Nullable UUID companion) {
        if (companion == null) places.clear();
        else {
            Place old = places.remove(companion);
            if (old != null) old.table.waiting.remove(companion);
        }
    }

    /** An explicit ping or seeing the owner eat. Only free followers join; assigned posts stay manned. */
    public int invite(ServerPlayer player, @Nullable UUID to, Vec3 point, boolean observed) {
        long now = player.level().getGameTime();
        expire(player, now);
        if (!player.isAlive() || player.isSpectator() || player.distanceToSqr(point) > 12 * 12) return 0;
        if (observed && (!relaxed || now - lastShared < 400 || !places.isEmpty())) return 0;
        var orders = Squads.orders(player);
        var guests = Squads.recipients(player).stream().filter(CompanionEntity.class::isInstance).map(CompanionEntity.class::cast)
                .filter(c -> !c.reserve() && (to == null || c.getUUID().equals(to)))
                .filter(c -> {
                    var brain = SquadBrains.of(c);
                    return brain != null && brain.quietFor(c, now);
                })
                .filter(c -> Duty.free(c) && c.distanceToSqr(player) <= (observed ? 144 : 576) && (!observed || c.hasLineOfSight(player)))
                .filter(c -> orders.standing(c.getUUID()).kind() == OrderKind.FOLLOW && orders.bed(c.getUUID()) == null
                        && orders.help(c.getUUID()) == null && !orders.supplies().going(c.getUUID()))
                .sorted(Comparator.comparing(CompanionEntity::getUUID)).toList();
        if (guests.isEmpty()) return 0;
        cancel(to);
        if (observed) lastShared = now;
        Table table = new Table();
        for (int i = 0; i < guests.size(); i++) {
            var her = guests.get(i);
            Vec3 seat = seat(point, player.getYRot(), i, guests.size());
            table.waiting.add(her.getUUID());
            places.put(her.getUUID(), new Place(point, seat, now, player.level().dimension(), table));
        }
        return guests.size();
    }

    /** Leave the near side of the circle open for the player. */
    public static Vec3 seat(Vec3 centre, float yaw, int index, int size) {
        double arc = size == 1 ? 0 : 260.0 * (index / (size - 1.) - .5);
        return centre.add(Formation.travel(yaw + (float) arc).scale(Math.max(2.15, size * .48)));
    }

    public @Nullable Place place(ServerPlayer owner, UUID member, long now) {
        expire(owner, now);
        return places.get(member);
    }

    private void expire(ServerPlayer owner, long now) {
        if (places.isEmpty()) return;
        places.values().removeIf(p -> now < p.invited || now - p.invited >= 600
                || !owner.level().dimension().equals(p.dimension) || owner.distanceToSqr(p.centre) > 14 * 14);
    }
}
