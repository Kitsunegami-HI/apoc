package dev.apoc.companion.squad;

import dev.apoc.companion.Cargo;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.Lines;
import dev.apoc.companion.brain.FireControl;
import dev.apoc.companion.brain.Halt;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.WorkCover;
import dev.apoc.companion.hub.Duty;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.FieldSearch;
import dev.apoc.lib.service.FieldSearch.Site;
import dev.apoc.lib.service.ItemValues;
import dev.apoc.lib.service.Skills;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Player-local dispatch. Only live, assigned jobs may run a search or move inventory. */
public final class FieldTrips {
    private final Set<UUID> following = new LinkedHashSet<>();
    private final Map<UUID, Area> orders = new LinkedHashMap<>();
    private final Map<UUID, Trip> trips = new HashMap<>();
    private final Set<UUID> full = new HashSet<>();
    private final Map<UUID, Long> praise = new HashMap<>();
    private final Map<BlockPos, Long> checked = new HashMap<>();
    private @Nullable Area local;
    private @Nullable BlockPos playerBox;
    private long lastOpen, generation;
    private int mode = 1;

    private static final class Area {
        final BlockPos center;
        final long deadline;
        final Map<BlockPos, Site> sites = new LinkedHashMap<>();
        final Map<UUID,Integer> rank = new HashMap<>();
        boolean grouped;
        long scanAt;
        Area(BlockPos center, long deadline) { this.center = center; this.deadline = deadline; }
    }

    private static final class Trip {
        Area area;
        final String key;
        final long started;
        final @Nullable Site site;
        @Nullable UUID guard;
        @Nullable FieldSearch.Session session;
        long nextAction, lastTick;
        int value;
        boolean alerted;
        Trip(Area area, @Nullable Site site, long now, long serial) {
            this.area = area;
            this.site = site;
            this.key = "search|" + serial;
            started = lastTick = now;
        }

        BlockPos face() { return site == null ? area.center : site.face(); }
        void close() {
            if (session != null) session.close();
            session = null;
        }
    }

    public static int threshold(int mode, int room) {
        if (mode == 0) return room <= 1 ? 80 : room == 2 ? 40 : 20;
        if (mode == 2) return room <= 1 ? 300 : room == 2 ? 150 : 80;
        return room <= 1 ? 150 : room == 2 ? 80 : 40;
    }

    int valueMode() { return mode; }
    public boolean following(UUID id) { return following.contains(id); }
    public boolean assigned(UUID id) { return orders.containsKey(id); }

    public void command(ServerPlayer player, WheelEntry entry, @Nullable UUID to, @Nullable BlockPos center) {
        if (entry == WheelEntry.SEARCH_STOP) {
            cancel(to, true);
            tell(player, "stop");
            return;
        }
        if (entry == WheelEntry.SEARCH_VALUE) {
            mode = (mode + 1) % 3;
            tell(player, "threshold", threshold(mode, 3), threshold(mode, 2), threshold(mode, 1));
            return;
        }
        if (FieldSearch.get() == FieldSearch.ABSENT) { tell(player, "absent"); return; }
        boolean follow = entry == WheelEntry.SEARCH_FOLLOW;
        if (!follow && (center == null || !player.serverLevel().isLoaded(center)
                || player.distanceToSqr(Vec3.atCenterOf(center)) > 24 * 24)) {
            tell(player, "far");
            return;
        }
        Area area = follow ? null : new Area(center.immutable(), player.level().getGameTime() + 1200);
        var control = Squads.orders(player);
        int count = 0;
        for (var entity : Squads.recipients(player)) {
            if (!(entity instanceof CompanionEntity c)) continue;
            UUID id = c.getUUID();
            if (to != null && !to.equals(id)) continue;
            if (to == null && control.standing(id).kind() != OrderKind.FOLLOW
                    && !(follow && control.standing(id).kind() == OrderKind.REGROUP)) continue;
            cancel(id, false);
            control.bedDone(id);
            control.supplies().cancel(id);
            control.downtime().cancel(id);
            if (follow) {
                if (control.standing(id).kind() != OrderKind.FOLLOW)
                    control.give(new Order(OrderKind.FOLLOW, null, id, player.level().getGameTime()));
                following.add(id);
            } else orders.put(id, area);
            count++;
        }
        if (count > 0 && area != null) {
            Site pointed = FieldSearch.get().inspect(player, area.center);
            checked.remove(pointed == null ? area.center : pointed.main());
        }
        if (count > 0 && ApocServices.get(ItemValues.KEY) == ItemValues.ABSENT)
            player.sendSystemMessage(Component.translatable("apoc_companion.field.no_value"));
        tell(player, count == 0 ? "none" : follow ? "follow" : "area", count);
    }

    public void pause(UUID id) {
        Trip trip = trips.remove(id);
        if (trip != null) trip.close();
    }

    public void cancel(@Nullable UUID id, boolean stopFollow) {
        if (id == null) {
            trips.values().forEach(Trip::close);
            trips.clear();
            orders.clear();
            full.clear();
            local = null;
            playerBox = null;
            if (stopFollow) { following.clear(); checked.clear(); praise.clear(); }
        } else {
            pause(id);
            orders.remove(id);
            full.remove(id);
            if (stopFollow) { following.remove(id); praise.remove(id); }
        }
    }

    private static void tell(ServerPlayer owner, String key, Object... args) {
        owner.displayClientMessage(Component.translatable("apoc_companion.field." + key, args), true);
    }

    /** A group of three stays together instead of leaving the last member on her own. */
    public static int groupSize(int remaining) { return remaining == 3 ? 3 : Math.min(2, remaining); }

    public void plan(ServerPlayer player, List<CompanionEntity> team, SquadBrain brain, Map<UUID,Job> jobs, long now) {
        if (following.isEmpty() && orders.isEmpty() && trips.isEmpty()) return;
        FieldSearch service = FieldSearch.get();
        if (service == FieldSearch.ABSENT) { cancel(null, true); return; }
        checked.values().removeIf(expiry -> now >= expiry);
        BlockPos opened = service.browsing(player);
        playerBox = opened;
        if (opened != null) {
            if (local == null || !opened.equals(local.center)) {
                Area previous = local;
                local = new Area(opened, Long.MAX_VALUE);
                if (previous != null && horizontal(opened, previous.center) <= 36) {
                    local.rank.putAll(previous.rank);
                    local.grouped = previous.grouped;
                }
                // Moving to the next cabinet in the same room should not restart a partner's reveal.
                for (var trip : trips.values()) if (trip.area == previous && trip.site != null
                        && horizontal(opened, trip.face()) <= 36 && Math.abs(opened.getY() - trip.face().getY()) <= 2)
                    trip.area = local;
            }
            checked.put(opened, now + 800);
            lastOpen = now;
        } else if (local != null && (now - lastOpen > 80 || player.isSprinting()
                || player.distanceToSqr(Vec3.atCenterOf(local.center)) > 36)) local = null;
        var areas = new LinkedHashMap<Area,List<CompanionEntity>>();
        var control = Squads.orders(player);
        for (var c : team) {
            UUID id = c.getUUID();
            Area area = orders.get(id);
            if (area != null && now >= area.deadline) {
                cancel(id, false);
                tell(player, "expired", c.getDisplayName());
                continue;
            }
            if (area == null && local != null && following.contains(id)
                    && control.standing(id).kind() == OrderKind.FOLLOW && !player.isSprinting()
                    && c.distanceToSqr(player) <= 100) area = local;
            Job job = jobs.get(id);
            if (area == null || job == null || control.focus(id) != null || control.help(id) != null
                    || control.supplies().going(id) || control.bed(id) != null
                    || !(job.kind() == Job.Kind.FORMATION || job.kind() == Job.Kind.FIGHT || job.kind() == Job.Kind.HOLD
                        || job.kind() == Job.Kind.SOCIAL)) continue;
            areas.computeIfAbsent(area, a -> new ArrayList<>()).add(c);
        }
        var claimed = new HashSet<BlockPos>();
        var active = new HashSet<UUID>();
        for (var e : areas.entrySet()) {
            Area area = e.getKey();
            var candidates = e.getValue();
            if (area.scanAt <= now) {
                scan(service, player, area, now);
                area.scanAt = now + 20;
            }
            // Keep partner identities stable throughout a room, including while members walk to opposite cabinets.
            for (var c : candidates) area.rank.putIfAbsent(c.getUUID(), area.rank.size());
            candidates.sort(Comparator.comparingInt(c -> area.rank.get(c.getUUID())));
            if (!area.grouped) {
                for (int i = 0; candidates.size() - i > 3; i += 2) {
                    var a = candidates.get(i);
                    var partner = candidates.subList(i+1, candidates.size()).stream()
                            .min(Comparator.comparingDouble(c -> a.distanceToSqr(c))).orElseThrow();
                    java.util.Collections.swap(candidates, i+1, candidates.indexOf(partner));
                }
                for (int i = 0; i < candidates.size(); i++) area.rank.put(candidates.get(i).getUUID(), i);
                area.grouped = true;
            }
            for (int i = 0; i < candidates.size();) {
                int end = i + groupSize(candidates.size() - i);
                teamUp(player, brain, jobs, area, new ArrayList<>(candidates.subList(i, end)), claimed, active, now);
                i = end;
            }
        }
        for (UUID id : List.copyOf(trips.keySet())) if (!active.contains(id)) pause(id);
    }

    private void scan(FieldSearch service, ServerPlayer player, Area area, long now) {
        area.sites.clear();
        int r = area == local ? 6 : 8;
        var level = player.serverLevel();
        for (BlockPos pos : BlockPos.betweenClosed(area.center.offset(-r,-2,-r), area.center.offset(r,2,r))) {
            if (horizontal(area.center, pos) > r*r || !level.isLoaded(pos) || level.getBlockState(pos).isAir()) continue;
            Site site = service.inspect(player, pos);
            if (site == null || checked.containsKey(site.main())) continue;
            area.sites.merge(site.main(), site, (a,b) -> a.face().distSqr(area.center) <= b.face().distSqr(area.center) ? a : b);
        }
    }

    private static double horizontal(BlockPos a, BlockPos b) {
        double x=a.getX()-b.getX(), z=a.getZ()-b.getZ();
        return x*x+z*z;
    }

    private static boolean visible(CompanionEntity c, Site site) {
        var ray = c.level().clip(new ClipContext(c.getEyePosition(), Vec3.atCenterOf(site.face()),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c));
        return ray.getType() == HitResult.Type.MISS || ray.getBlockPos().equals(site.face()) || ray.getBlockPos().equals(site.main());
    }

    private boolean validSite(ServerPlayer player, CompanionEntity c, Site site, Area area, @Nullable BlockPos near) {
        if (checked.containsKey(site.main()) || site.main().equals(playerBox)
                || near != null && near.distSqr(site.face()) > 36) return false;
        if (area == local && player.distanceToSqr(Vec3.atCenterOf(site.face())) > 64) return false;
        if (!visible(c, site) && (area == local || !area.center.equals(site.face()))) return false;
        if (c.distanceToSqr(Vec3.atCenterOf(site.face())) <= 6.25) {
            if (area != local || c.distanceToSqr(player) <= 16 && c.hasLineOfSight(player)) return true;
            var back = c.getNavigation().createPath(player.blockPosition(), 1);
            return back != null && back.canReach() && back.getNodeCount() <= 12;
        }
        var path = c.getNavigation().createPath(site.face(), 1);
        if (path == null || !path.canReach()) return false;
        if (area != local) return true;
        if (path.getNodeCount() > 12) return false;
        // Bound the return route via the current position, including detours around walls.
        var back = c.getNavigation().createPath(player.blockPosition(), 1);
        return back != null && back.canReach() && back.getNodeCount() + path.getNodeCount() <= 16;
    }

    private void teamUp(ServerPlayer owner, SquadBrain brain, Map<UUID,Job> jobs, Area area, List<CompanionEntity> group,
                        Set<BlockPos> claimed, Set<UUID> active, long now) {
        boolean danger = owner.hurtTime > 0 || group.stream().anyMatch(c -> !brain.quietFor(c, now));
        // Keep a working searcher when an alert starts. The other member takes up the watch.
        group.sort(Comparator.comparingInt((CompanionEntity c) -> (trips.containsKey(c.getUUID()) ? 20 : 0)
                + Skills.get().level(c, Skills.SEARCHING)).reversed());
        var partners = group;
        CompanionEntity guard = null;
        if (danger) {
            // Resolve a real pair, including the case where the first choice is reloading or screened.
            CompanionEntity selected = null;
            for (var c : group) {
                if (Cargo.bag(c) == null || c.cargo().free(c) == 0 || c.hurtTime > 0 || c.body().fight().pinned()
                        || FireControl.pointBlank(c, brain, now) != null) continue;
                for (var other : group.reversed()) {
                    if (WorkCover.covers(other, c, brain, now)) {
                        guard = other;
                        selected = c;
                        break;
                    }
                }
                if (guard != null) break;
            }
            if (guard == null) return;
            for (var c : group) if (c != selected) pause(c.getUUID());
            group = List.of(selected);
        }

        BlockPos near = null;
        CompanionEntity worker = null;
        for (var c : group) {
            UUID id = c.getUUID();
            if (Cargo.bag(c) == null) {
                if (full.add(id)) tell(owner, "no_bag", c.getDisplayName());
                orders.remove(id);
                continue;
            }
            var trip = trips.get(id);
            if (c.cargo().free(c) > 0) full.remove(id);
            else if (trip == null) {
                full(owner, c, c.blockPosition());
                orders.remove(id);
                continue;
            }
            if (trip != null && (trip.area != area || now - trip.lastTick > 30 || trip.site != null &&
                    (claimed.contains(trip.site.main()) || checked.containsKey(trip.site.main())
                            || near != null && trip.face().distSqr(near) > 36
                            || area == local && owner.distanceToSqr(Vec3.atCenterOf(trip.face())) > 64))) {
                pause(id);
                trip = null;
            }
            if (trip == null) {
                if (area == local && FieldSearch.get().browsing(owner) == null) continue;
                BlockPos anchor = near;
                Site next = area.sites.values().stream().filter(s -> !claimed.contains(s.main()))
                        .sorted(Comparator.comparingDouble(s -> s.face().equals(area.center) ? -1 : c.distanceToSqr(Vec3.atCenterOf(s.face()))))
                        .filter(s -> validSite(owner, c, s, area, anchor)).findFirst().orElse(null);
                if (next == null) {
                    if (near != null) continue;
                    if (area == local) continue;
                    if (c.distanceToSqr(Vec3.atCenterOf(area.center)) < 9) {
                        orders.remove(id);
                        tell(owner, "done", c.getDisplayName());
                        continue;
                    }
                }
                trip = new Trip(area, next, now, ++generation);
                trips.put(id, trip);
                // Never announce a hidden container or turn a simple visual ping into a search order.
                if (next != null && area != local && area.center.equals(next.face()) && visible(c, next)
                        && dev.apoc.companion.character.Persona.YUI.equals(c.character())
                        && !danger && !Squads.orders(owner).engagement().quiet()) c.say(Lines.SALVAGE);
            }
            if (trip.site != null) claimed.add(trip.site.main());
            if (near == null) { near = trip.face(); worker = c; }
            trip.guard = guard == null ? null : guard.getUUID();
            active.add(id);
            jobs.put(id,new Job(Job.Kind.SEARCH, trip.key, owner.getUUID(), Vec3.atCenterOf(trip.face()),
                    c.getYRot(), trip.guard, null, false, Halt.MOVING, true));
        }
        if (worker != null) {
            for (var partner : partners) if (!active.contains(partner.getUUID())) watch(jobs, partner, worker, brain);
        }
    }

    private static void watch(Map<UUID, Job> jobs, CompanionEntity guard, CompanionEntity worker, SquadBrain brain) {
        Vec3 dir = guard.position().subtract(worker.position()).multiply(1,0,1).normalize();
        if (dir.lengthSqr() < .01) dir = new Vec3(1,0,0);
        Vec3 anchor = worker.position().add(dir.scale(2.5));
        Vec3 threat = brain.board().enemies();
        float yaw = threat == null ? guard.getYRot() : (float)Math.toDegrees(Math.atan2(anchor.x-threat.x,threat.z-anchor.z));
        jobs.put(guard.getUUID(), new Job(Job.Kind.COVER, "watch|" + worker.getUUID(), guard.getOwnerUUID(),
                anchor, yaw, worker.getUUID(), null, false, Halt.MOVING, true));
    }

    private void finish(ServerPlayer player, CompanionEntity c, Trip trip, long now, boolean completed) {
        if (trip.site != null) checked.put(trip.site.main(), now + (completed ? 1200 : 100));
        if (trip.value > 0 && !trip.alerted) tell(player, "received", c.getDisplayName(), trip.value);
        pause(c.getUUID());
    }

    /** Called from the urgent job goal, not the policy loop. Never finish a stale trip after regroup. */
    public void work(ServerPlayer owner, CompanionEntity her, Job job, long now) {
        UUID id = her.getUUID();
        var trip = trips.get(id);
        var brain = SquadBrains.of(her);
        if (trip == null || !trip.key.equals(job.key()) || brain == null || !Duty.free(her)) return;
        trip.lastTick = now;
        var to = Vec3.atCenterOf(trip.face());
        if ((trip.area == local && (owner.isSprinting() || her.distanceToSqr(owner) > 100
                || owner.distanceToSqr(to) > 64 || now-lastOpen > 80))
                || (trip.area != local && orders.get(id) != trip.area)
                || now >= trip.area.deadline || owner.level() != her.level() || !owner.isAlive() || her.hurtTime > 0
                || FireControl.pointBlank(her, brain, now) != null
                || ((brain.fighting() || trip.guard != null) && !WorkCover.protectedWork(her))) {
            pause(id);
            her.getNavigation().stop();
            return;
        }
        if (trip.site == null && her.distanceToSqr(to) < 9) {
            her.getNavigation().stop();
            trip.area.scanAt = now;
            pause(id);
            return;
        }
        if (trip.site == null || her.getEyePosition().distanceToSqr(to) > 9 || !visible(her, trip.site)) {
            trip.close();
            if (now - trip.started >= 200) {
                if (trip.site == null && orders.remove(id) != null) tell(owner, "blocked", her.getDisplayName());
                finish(owner, her, trip, now, false);
                return;
            }
            if (her.getNavigation().isDone() || (now - trip.started) % 20 == 0) {
                var path = her.getNavigation().createPath(trip.face(), 1);
                if (path == null || !path.canReach()) {
                    if (trip.site == null && orders.remove(id) != null) tell(owner, "blocked", her.getDisplayName());
                    finish(owner, her, trip, now, false);
                    return;
                }
                her.getNavigation().moveTo(path, 1.05);
            }
            return;
        }
        her.getNavigation().stop();
        her.getLookControl().setLookAt(to.x, to.y, to.z, 45, 45);
        her.setGun(dev.apoc.companion.Doing.Gun.LOWERED);
        if (trip.session == null) {
            if (now - trip.started < 6) return;
            trip.session = FieldSearch.get().open(owner, her, trip.site);
            if (trip.session == null) { finish(owner, her, trip, now, false); return; }
            her.swing(InteractionHand.MAIN_HAND);
        }
        switch (trip.session.step()) {
            case INTERRUPTED -> finish(owner, her, trip, now, false);
            case READY -> {
                if (now >= trip.nextAction) collect(owner, her, trip, now);
            }
            case SEARCHING -> {}
        }
    }

    private void full(ServerPlayer owner, CompanionEntity her, BlockPos at) {
        if (!full.add(her.getUUID())) return;
        owner.sendSystemMessage(Component.translatable("apoc_companion.field.full", her.getDisplayName(), at.toShortString()));
        if (!Squads.orders(owner).engagement().quiet()) her.say(Lines.PACK_FULL);
    }

    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> REPORT_ONLY =
            net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                    dev.apoc.companion.ApocCompanion.id("report_only"));

    private static boolean reservedForPlayer(ItemStack stack) {
        return stack.is(REPORT_ONLY) || "apoc_anomaly".equals(net.minecraft.core.registries.BuiltInRegistries.ITEM
                .getKey(stack.getItem()).getNamespace());
    }

    // Only observed items participate. Estimate an actual destination stack, so two identical partial stacks can
    // qualify together. An overflow has to pass the threshold all over again on the next transfer.
    private void collect(ServerPlayer owner, CompanionEntity her, Trip trip, long now) {
        var cargo = her.cargo();
        var session = trip.session;
        int free = cargo.free(her);
        int threshold = threshold(mode, free);
        Cargo.Fit best = null;
        double worth = 0;
        ItemStack selected = ItemStack.EMPTY;
        ItemStack leftover = ItemStack.EMPTY;
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < session.slots(); i++) {
            ItemStack s = session.visible(i);
            if (s.isEmpty()) continue;
            if (reservedForPlayer(s) || !(ItemValues.of(s) > 0) || !Double.isFinite(ItemValues.of(s))) {
                if (leftover.isEmpty() && (session.notable(i) || reservedForPlayer(s))) leftover = s;
                continue;
            }
            ItemStack same = stacks.stream().filter(t -> ItemStack.isSameItemSameComponents(t, s)).findFirst().orElse(null);
            if (same != null) same.setCount(Math.min(same.getMaxStackSize(), same.getCount() + s.getCount()));
            else stacks.add(s);
        }
        for (var s : stacks) {
            var fit = cargo.fit(her, s, true);
            if (fit == null) fit = cargo.fit(her, s, false);
            if (fit == null) {
                if (ItemValues.of(s) >= threshold && (leftover.isEmpty() || ItemValues.of(s) > ItemValues.of(leftover))) leftover = s;
                continue;
            }
            double v = ItemValues.of(s.copyWithCount(fit.count()));
            if (!Double.isFinite(v) || v <= 0 || !fit.merge() && v < threshold) continue;
            if (best == null || fit.merge() && !best.merge() || fit.merge() == best.merge() && v > worth) {
                best = fit;
                worth = v;
                selected = s;
            }
        }
        if (best == null) {
            if (free == 0) full(owner, her, trip.face());
            if (!leftover.isEmpty()) {
                owner.sendSystemMessage(Component.translatable("apoc_companion.field.left", her.getDisplayName(),
                        leftover.getHoverName(), trip.face().toShortString()));
            }
            if (free == 0) orders.remove(her.getUUID());
            finish(owner, her, trip, now, true);
            return;
        }
        var destination = cargo.destination(her, best.index());
        int n = 0;
        for (int i = 0; i < session.slots() && n < best.count(); i++) {
            var s = session.visible(i);
            if (!ItemStack.isSameItemSameComponents(s, selected)) continue;
            int moved = session.take(i, s, Math.min(s.getCount(), best.count() - n), destination);
            if (moved == 0) break;
            n += moved;
        }
        if (n <= 0) { finish(owner, her, trip, now, false); return; }
        worth = ItemValues.of(selected.copyWithCount(n));
        if (trip.value == 0 && worth > 0 && dev.apoc.companion.character.Persona.YUI.equals(her.character()))
            her.rapport().record(owner, dev.apoc.companion.bond.Bond.Event.SHARED_FIND);
        trip.value += (int)Math.round(worth);
        if (cargo.free(her) == 0) full(owner, her, trip.face());
        trip.nextAction = now + 4;
        her.swing(InteractionHand.MAIN_HAND);
        if (worth >= 80 && !trip.alerted && now - praise.getOrDefault(her.getUUID(), -1000L) >= 120) {
            trip.alerted = true;
            praise.put(her.getUUID(), now);
            owner.sendSystemMessage(Component.translatable("apoc_companion.field.good", her.getDisplayName(),
                    selected.getHoverName(), n, (int)Math.round(worth)));
            if (!Squads.orders(owner).engagement().quiet()) her.say(Lines.FOUND_LOOT);
        }
    }
}
