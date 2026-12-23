package dev.apoc.raid.supply;

import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.SupplyPod;
import dev.apoc.lib.service.SquadView;
import dev.apoc.raid.search.SearchState;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/** The drop owns its allowances, and only the live pod can supply actual items. */
public enum PodAccess implements SupplyPod {
    INSTANCE;

    /** Whether a gun {@code who} has on them, in hand or not, takes {@code ammo}, which was bought for one that fires {@code round}. */
    public static boolean takes(LivingEntity who, ItemStack ammo, ItemStack round) {
        return SupplyAmmo.takes(SupplyAmmo.carried(who), ammo, round);
    }

    @Override
    public boolean landed(Entity entity) {
        return entity instanceof SupplyCrate pod && pod.isAlive() && pod.kind() == SupplyCrate.Kind.ARK
                && pod.state() != SupplyCrate.State.FALLING;
    }

    private @Nullable PodManifest manifest(ServerPlayer owner, Entity entity) {
        if (!landed(entity) || owner.level() != entity.level() || !owner.isAlive() || owner.isSpectator()) return null;
        SupplyCrate pod = (SupplyCrate) entity;
        Drop drop = SupplyDrops.of(owner.server).get(pod.drop()).orElse(null);
        if (drop == null || drop.phase() != Drop.Phase.LANDED || drop.kind() != SupplyCrate.Kind.ARK
                || drop.crate().filter(pod.getUUID()::equals).isEmpty()) return null;
        return drop.manifest;
    }

    private static boolean stock(SearchState state, int slot, ItemStack sample) {
        return state.revealed(slot) && state.placedBy(slot) == null
                && ItemStack.isSameItemSameComponents(sample, state.item(slot));
    }

    @Override
    public List<Offer> offers(ServerPlayer owner, Entity entity) {
        PodManifest manifest = manifest(owner, entity);
        if (manifest == null || manifest.lots.isEmpty() || !manifest.owners.containsKey(owner.getUUID())) return List.of();
        SearchState search = ((SupplyCrate) entity).search();
        Map<UUID, List<ItemStack>> guns = new HashMap<>();
        for (ServerPlayer member : SquadView.get().onlineSquad(owner)) {
            UUID player = member.getUUID();
            if (!manifest.owners.containsKey(player) || !member.isAlive() || member.level() != owner.level() || member.isSpectator()) continue;
            guns.put(player, SupplyAmmo.carried(member));
            for (UUID id : CompanionQuery.get().onDutyOf(player)) {
                if (player.equals(manifest.owners.get(id)) && owner.serverLevel().getEntity(id) instanceof LivingEntity who
                        && who.isAlive()) guns.put(id, SupplyAmmo.carried(who));
            }
        }
        if (guns.isEmpty()) return List.of();
        List<Offer> result = new ArrayList<>();
        int[] available = new int[search.size()];
        for (int i = 0; i < available.length; i++) available[i] = search.item(i).getCount();
        for (int index = 0; index < manifest.lots.size(); index++) {
            var lot = manifest.lots.get(index);
            if (lot.remaining <= 0 || lot.intended != null && !owner.getUUID().equals(manifest.owners.get(lot.intended))) continue;
            var eligible = guns.keySet().stream().filter(id -> lot.suits(id, guns.get(id))).sorted().toList();
            if (eligible.isEmpty()) continue;
            int amount = 0;
            for (int i = 0; i < available.length && amount < lot.remaining; i++) {
                if (available[i] == 0 || !stock(search, i, lot.sample)) continue;
                int n = Math.min(available[i], lot.remaining - amount);
                available[i] -= n;
                amount += n;
            }
            if (amount > 0) result.add(new Offer(index, lot.kind, lot.sample.copy(), amount, lot.intended, eligible));
        }
        return result;
    }

    @Override
    public boolean allocate(ServerPlayer owner, Entity entity, List<Portion> plan) {
        var manifest = manifest(owner, entity);
        if (manifest == null || plan.isEmpty() || manifest.lots.stream().anyMatch(lot -> lot.intended != null)) return false;
        Map<Integer, Offer> offers = new HashMap<>();
        for (var offer : offers(owner, entity)) offers.put(offer.index(), offer);
        Map<Integer, Integer> used = new HashMap<>();
        List<PodManifest.Lot> reserved = new ArrayList<>();
        boolean sent = false;
        for (var portion : plan) {
            Offer offer = offers.get(portion.index());
            if (offer == null || portion.amount() <= 0 || !offer.eligible().contains(portion.recipient())
                    || portion.amount() > offer.amount() - used.getOrDefault(portion.index(), 0)) return false;
            used.merge(portion.index(), portion.amount(), Integer::sum);
            UUID employer = manifest.owners.get(portion.recipient());
            if (employer == null) return false;
            if (employer.equals(portion.recipient())) continue; // A player's portion stays in the actual crate.
            sent |= employer.equals(owner.getUUID());
            var lot = manifest.lots.get(portion.index());
            reserved.add(new PodManifest.Lot(lot.kind, portion.recipient(), lot.sample, lot.round, portion.amount()));
        }
        if (!sent) return false;
        manifest.lots.clear();
        manifest.lots.addAll(reserved);
        SupplyDrops.of(owner.server).setDirty();
        return true;
    }

    @Override
    public int collect(ServerPlayer owner, Entity entity, LivingEntity who, int index, int count, IItemHandler storage) {
        PodManifest manifest = manifest(owner, entity);
        if (manifest == null || index < 0 || index >= manifest.lots.size() || count <= 0 || !who.isAlive()
                || who.level() != entity.level() || who.distanceToSqr(entity) > 9 || !who.hasLineOfSight(entity)) return 0;
        var lot = manifest.lots.get(index);
        if (!owner.getUUID().equals(manifest.owners.get(who.getUUID()))
                || !CompanionQuery.get().onDutyOf(owner.getUUID()).contains(who.getUUID())
                || !who.getUUID().equals(lot.intended)
                || !lot.suits(who.getUUID(), SupplyAmmo.carried(who))) return 0;
        var pod = (SupplyCrate) entity;
        var search = pod.search();
        int limit = Math.min(count, lot.remaining);
        int moved = 0;
        for (int i = 0; i < search.size() && moved < limit; i++) {
            if (!stock(search, i, lot.sample)) continue;
            ItemStack stack = search.item(i);
            int wanted = Math.min(stack.getCount(), limit - moved);
            ItemStack rest = ItemHandlerHelper.insertItemStacked(storage, stack.copyWithCount(wanted), false);
            int taken = wanted - rest.getCount();
            if (taken <= 0) continue;
            search.setItem(i, stack.copyWithCount(stack.getCount() - taken));
            lot.remaining -= taken;
            moved += taken;
        }
        if (moved > 0) {
            Supplies.open(pod);
            pod.searchChanged();
            SupplyDrops.of(owner.server).setDirty();
        }
        return moved;
    }
}
