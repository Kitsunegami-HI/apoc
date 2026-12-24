package dev.apoc.companion.squad;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.body.Spots;
import dev.apoc.companion.brain.Halt;
import dev.apoc.companion.brain.Job;
import dev.apoc.companion.brain.SquadBrain;
import dev.apoc.companion.character.Specialty;
import dev.apoc.companion.hub.Duty;
import dev.apoc.gear.Locks;
import dev.apoc.lib.service.GunWear;
import dev.apoc.lib.service.SupplyPod;
import dev.apoc.lib.service.SupplyPod.Offer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;

/** A temporary errand per recipient. Only the raid module has access to actual pod stock. */
public final class Resupply {
    /** How long she may be on her way (ticks); and the longest between two rounds of the squad's brain, with time to spare. */
    private static final int TIMEOUT = 20 * 60, ROUND = 40;

    private static final class Trip {
        final UUID pod;
        final long started;
        final Vec3 position;
        final Map<Integer, Integer> amounts;
        /** Ticks she has been on her way, and when she was last seen to be. A fight does not count, nor being down. */
        long under, seen;

        Trip(UUID pod, long started, Vec3 position, Map<Integer, Integer> amounts) {
            this.pod = pod;
            this.started = started;
            this.position = position;
            this.amounts = amounts;
            seen = started;
        }

        String key(UUID id) { return "supply|" + pod + "|" + id + "|" + started; }

        void time(long now, boolean combat) {
            long since = now - seen;
            if (!combat && since > 0 && since <= ROUND) under += since;
            seen = now;
        }
    }

    private final Map<UUID, Trip> trips = new HashMap<>();

    public void cancel(@Nullable UUID to) {
        if (to == null) trips.clear();
        else trips.remove(to);
    }

    /** Whether {@code companion} is on such an errand, or has one put off by a fight. */
    public boolean going(UUID companion) {
        return trips.containsKey(companion);
    }

    /** Reserve space in copies only. A partially filled stack and an empty slot cannot be promised twice. */
    private static final class Bag {
        final LivingEntity member;
        final IItemHandler storage;
        final List<ItemStack> slots = new ArrayList<>();
        final Map<Integer, Integer> amounts = new HashMap<>();

        Bag(LivingEntity member) {
            this.member = member;
            storage = member instanceof ServerPlayer player
                    ? new CombinedInvWrapper(new PlayerMainInvWrapper(player.getInventory()), Carried.of(player))
                    : Carried.of(member);
            for (int i = 0; i < storage.getSlots(); i++) slots.add(storage.getStackInSlot(i).copy());
        }

        int slot(ItemStack sample) {
            int empty = -1;
            for (int i = 0; i < slots.size(); i++) {
                ItemStack old = slots.get(i);
                // A player's own slots come first; those apoc-gear has locked are empty for good.
                if (member instanceof Player player && i < Locks.MAIN_END && Locks.locked(player, i) || !storage.isItemValid(i, sample)) continue;
                if (old.isEmpty()) {
                    if (empty < 0) empty = i;
                } else if (ItemStack.isSameItemSameComponents(old, sample)
                        && old.getCount() < Math.min(storage.getSlotLimit(i), sample.getMaxStackSize())) return i;
            }
            return empty;
        }

        /** How many she has. Rounds and magazines only with the same in them; anything else however much it is used. */
        int stock(Offer offer) {
            int count = same(offer, member.getOffhandItem()) ? member.getOffhandItem().getCount() : 0;
            for (var stack : slots) if (same(offer, stack)) count += stack.getCount();
            return count;
        }

        private static boolean same(Offer offer, ItemStack stack) {
            return offer.kind() == SupplyPod.Kind.AMMO ? ItemStack.isSameItemSameComponents(offer.sample(), stack) : ItemStack.isSameItem(offer.sample(), stack);
        }

        void add(Offer offer, int slot) {
            ItemStack old = slots.get(slot);
            if (old.isEmpty()) slots.set(slot, offer.sample().copyWithCount(1));
            else old.grow(1);
            amounts.merge(offer.index(), 1, Integer::sum);
        }
    }

    /**
     * How much {@code member} needs some of {@code item}, 1 for as much as anyone: the same shortage calculation for players
     * and companions. No reserved percentage.
     */
    public static double need(LivingEntity member, SupplyPod.Kind kind, ResourceLocation item) {
        Specialty role = member instanceof CompanionEntity c ? c.persona().specialty() : null;
        if (kind == SupplyPod.Kind.PERSONAL && member instanceof ServerPlayer player)
            return 1 + (20 - player.getFoodData().getFoodLevel()) / 20.;
        if (kind == SupplyPod.Kind.PERSONAL && member instanceof CompanionEntity her)
            return 1 + Math.max(0, 50 - her.satiety()) / 50.;
        if (kind != SupplyPod.Kind.SHARED) return 1;
        if (item.getNamespace().equals("apoc_medical")) {
            double hurt = 1 - member.getHealth() / Math.max(1, member.getMaxHealth());
            return 1 + 2 * hurt + (role == Specialty.MEDIC ? .75 : 0);
        }
        if (item.getNamespace().equals("apoc_gear"))
            return role == Specialty.BREACHER || role == Specialty.ASSAULT ? 1.5 : 1;
        if (item.getPath().equals("armor_repair_kit")) {
            double worst = 0;
            for (var armor : member.getArmorSlots()) worst = Math.max(worst, worn(armor));
            return 1 + 2 * worst;
        }
        return item.getPath().equals("gun_oil") ? 1 + 2 * worn(member.getMainHandItem()) : 1;
    }

    /** How much of what it can have {@code piece} (a gun, or armour of the guns mod) has lost, 0 to 1; 0 for what does not wear so. */
    private static double worn(ItemStack piece) {
        var wear = GunWear.get();
        return wear.wears(piece) && wear.most(piece) > 0 ? 1 - Math.clamp(wear.left(piece) / wear.most(piece), 0, 1) : 0;
    }

    /**
     * Divide one physical pool across the entire present squad, including the players. One who cannot come for it now
     * (down, in a bed) has her share all the same, since it is divided only once.
     */
    public static List<SupplyPod.Portion> divide(ServerPlayer owner, List<Offer> offers) {
        List<Bag> bags = new ArrayList<>();
        offers.stream().flatMap(o -> o.eligible().stream()).distinct().sorted().forEach(id -> {
            Entity e = owner.serverLevel().getEntity(id);
            if (e instanceof ServerPlayer p) bags.add(new Bag(p));
            else if (e instanceof CompanionEntity c) bags.add(new Bag(c));
        });
        offers.sort(Comparator.comparing(Offer::kind));
        for (Offer offer : offers) {
            List<Bag> candidates = bags.stream().filter(b -> offer.eligible().contains(b.member.getUUID())).toList();
            int[] stock = candidates.stream().mapToInt(b -> b.stock(offer)).toArray();
            double[] need = candidates.stream().mapToDouble(b -> need(b.member, offer.kind(), BuiltInRegistries.ITEM.getKey(offer.sample().getItem()))).toArray();
            for (int n = 0; n < offer.amount(); n++) {
                double best = Double.MAX_VALUE;
                int chosen = -1, slot = -1;
                for (int i = 0; i < candidates.size(); i++) {
                    var bag = candidates.get(i);
                    double score = (stock[i] + 1) / need[i];
                    if (score >= best) continue;
                    int free = bag.slot(offer.sample());
                    if (free >= 0) {
                        chosen = i;
                        slot = free;
                        best = score;
                    }
                }
                if (chosen < 0) break;
                candidates.get(chosen).add(offer, slot);
                stock[chosen]++;
            }
        }
        List<SupplyPod.Portion> plan = new ArrayList<>();
        for (var bag : bags) bag.amounts.forEach((index, n) -> plan.add(new SupplyPod.Portion(index, bag.member.getUUID(), n)));
        return plan;
    }

    /** One plan per pod, even when individuals receive their orders at different times. */
    public int dispatch(ServerPlayer owner, Entity pod, @Nullable UUID selected, long now) {
        var api = SupplyPod.get();
        if (!api.landed(pod) || pod.level() != owner.level()) return 0;
        var candidates = Squads.recipients(owner).stream().filter(CompanionEntity.class::isInstance)
                // One who lies in a bed awake is got up by the order, as by any other.
                .map(CompanionEntity.class::cast).filter(c -> Duty.free(c) || c.lyingAwake())
                .filter(c -> selected == null || selected.equals(c.getUUID())).sorted(Comparator.comparing(Entity::getUUID)).toList();
        if (candidates.isEmpty()) return 0;
        var offers = api.offers(owner, pod);
        if (!offers.isEmpty() && offers.getFirst().intended() == null) {
            var plan = divide(owner, new ArrayList<>(offers));
            if (plan.stream().noneMatch(p -> candidates.stream().anyMatch(c -> c.getUUID().equals(p.recipient())))
                    || !api.allocate(owner, pod, plan)) return 0;
            offers = api.offers(owner, pod);
        }
        int sent = 0;
        for (var member : candidates) {
            Map<Integer, Integer> amounts = new HashMap<>();
            for (var offer : offers) {
                if (member.getUUID().equals(offer.intended())) amounts.put(offer.index(), offer.amount());
            }
            if (amounts.isEmpty()) continue;
            // On her way there already: the same errand.
            var old = trips.get(member.getUUID());
            if (old != null && old.pod.equals(pod.getUUID())) {
                sent++;
                continue;
            }
            var position = approach(member, pod, sent);
            if (position == null) continue;
            trips.put(member.getUUID(), new Trip(pod.getUUID(), now, position, Map.copyOf(amounts)));
            sent++;
        }
        return sent;
    }

    /** Use different sides of the pod, with an unobstructed last reach. */
    private static @Nullable Vec3 approach(CompanionEntity c, Entity pod, int index) {
        var level = pod.level();
        // What she has to see it by, once there (LivingEntity.hasLineOfSight).
        var seen = pod.getEyePosition();
        double eyes = c.getDimensions(Pose.STANDING).eyeHeight();
        double start = Math.atan2(c.getZ() - pod.getZ(), c.getX() - pod.getX()) + index * Math.PI * .5;
        for (int n = 0; n < 16; n++) {
            double angle = start + (n % 2 == 0 ? 1 : -1) * ((n + 1) / 2) * Math.PI / 8;
            BlockPos base = BlockPos.containing(pod.position().add(Math.cos(angle) * 2, 0, Math.sin(angle) * 2));
            for (int dy : new int[] {0, 1, -1}) {
                BlockPos cell = base.above(dy);
                if (!level.hasChunksAt(cell.offset(-1,-1,-1), cell.offset(1,2,1)) || !Spots.ok(c, null, cell)) continue;
                Vec3 feet = Vec3.atBottomCenterOf(cell);
                if (feet.distanceToSqr(pod.position()) > 8 || pod.getBoundingBox().inflate(.45).contains(feet)) continue;
                if (level.clip(new ClipContext(feet.add(0, eyes, 0), seen, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, c)).getType() == HitResult.Type.MISS) return feet;
            }
        }
        return null;
    }

    public @Nullable Job job(ServerPlayer owner, CompanionEntity c, long now, boolean combat) {
        UUID id = c.getUUID();
        var trip = trips.get(id);
        if (trip == null) return null;
        Entity pod = owner.serverLevel().getEntity(trip.pod);
        trip.time(now, combat);
        if (trip.under >= TIMEOUT || pod == null || !SupplyPod.get().landed(pod)) {
            trips.remove(id);
            owner.displayClientMessage(Component.translatable("apoc_companion.supply.failed", c.getDisplayName()), true);
            return null;
        }
        if (combat) return null;
        return new Job(Job.Kind.RESUPPLY, trip.key(id), owner.getUUID(), trip.position, 0, trip.pod, null, false, Halt.MOVING, true);
    }

    public void failed(ServerPlayer owner, CompanionEntity her, Job job) {
        var trip = trips.get(her.getUUID());
        if (trip != null && trip.key(her.getUUID()).equals(job.key())) {
            trips.remove(her.getUUID());
            owner.displayClientMessage(Component.translatable("apoc_companion.supply.failed", her.getDisplayName()), true);
        }
    }

    /** Returns true when this job no longer needs to walk. A superseded job must not take a new trip's stock. */
    public boolean collect(ServerPlayer owner, CompanionEntity her, Job job, @Nullable SquadBrain brain) {
        var trip = trips.get(her.getUUID());
        if (trip == null || !trip.key(her.getUUID()).equals(job.key())) return true;
        if (brain == null || brain.fighting() || !Duty.free(her)) return true;
        Entity pod = owner.serverLevel().getEntity(trip.pod);
        if (pod == null || !SupplyPod.get().landed(pod)) {
            failed(owner, her, job);
            return true;
        }
        if (her.distanceToSqr(pod) > 9 || !her.hasLineOfSight(pod)) return false;
        trips.remove(her.getUUID());
        int received = 0;
        var storage = Carried.of(her);
        for (var entry : trip.amounts.entrySet()) {
            received += SupplyPod.get().collect(owner, pod, her, entry.getKey(), entry.getValue(), storage);
        }
        if (received > 0) {
            Carried.flush(her);
            her.swing(InteractionHand.MAIN_HAND);
            owner.displayClientMessage(Component.translatable("apoc_companion.supply.received", her.getDisplayName(), received), true);
        } else owner.displayClientMessage(Component.translatable("apoc_companion.supply.failed", her.getDisplayName()), true);
        return true;
    }
}
