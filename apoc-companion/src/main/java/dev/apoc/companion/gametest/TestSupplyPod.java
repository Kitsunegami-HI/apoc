package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.SupplyPod;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * apoc-raid's supply pod (lib {@link SupplyPod}) for her GameTests, which run without it: an armour stand put down with
 * lots in it, all of them for all whom {@link #put} names, divided once. Only without apoc-raid; not in the jar.
 */
@SuppressWarnings("removal") // Bus.MOD: a mod-bus event
@EventBusSubscriber(modid = ApocCompanion.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class TestSupplyPod implements SupplyPod {
    private record Pod(List<UUID> all, List<Offer> lots) {}

    private static final Map<UUID, Pod> PODS = new HashMap<>();

    private TestSupplyPod() {}

    @SubscribeEvent
    static void onConstruct(FMLConstructModEvent event) {
        if (!ModList.get().isLoaded("apoc_raid")) ApocServices.provide(SupplyPod.KEY, new TestSupplyPod(), ApocCompanion.MODID);
    }

    /** A pod at {@code x, z} of the test with {@code things} in it, to share among {@code all}. */
    static Entity put(GameTestHelper h, double x, double z, List<? extends Entity> all, ItemStack... things) {
        ArmorStand stand = h.spawn(EntityType.ARMOR_STAND, new Vec3(x, 0, z));
        stand.setInvulnerable(true);
        List<Offer> lots = offers(all, things);
        PODS.put(stand.getUUID(), new Pod(ids(all), new ArrayList<>(lots)));
        return stand;
    }

    /** {@code things} for all of {@code all}, not yet divided: food for each of them, the rest shared. */
    static List<Offer> offers(List<? extends Entity> all, ItemStack... things) {
        List<Offer> lots = new ArrayList<>();
        for (ItemStack thing : things) {
            Kind kind = thing.has(net.minecraft.core.component.DataComponents.FOOD) ? Kind.PERSONAL : Kind.SHARED;
            lots.add(new Offer(lots.size(), kind, thing.copyWithCount(1), thing.getCount(), null, ids(all)));
        }
        return lots;
    }

    private static List<UUID> ids(List<? extends Entity> all) {
        return all.stream().map(Entity::getUUID).sorted().toList();
    }

    /** What is set aside in {@code pod} for {@code who} and not yet fetched. */
    static int due(Entity pod, Entity who) {
        return PODS.get(pod.getUUID()).lots.stream().filter(o -> who.getUUID().equals(o.intended())).mapToInt(Offer::amount).sum();
    }

    @Override
    public boolean landed(Entity entity) {
        return PODS.containsKey(entity.getUUID()) && entity.isAlive();
    }

    @Override
    public List<Offer> offers(ServerPlayer owner, Entity pod) {
        if (!landed(pod) || !PODS.get(pod.getUUID()).all.contains(owner.getUUID())) return List.of();
        return PODS.get(pod.getUUID()).lots.stream().filter(o -> o.amount() > 0 && (o.intended() == null || his(owner, o.intended()) != null)).toList();
    }

    private static @Nullable CompanionEntity his(ServerPlayer owner, UUID id) {
        return owner.serverLevel().getEntity(id) instanceof CompanionEntity c && owner.getUUID().equals(c.getOwnerUUID()) ? c : null;
    }

    @Override
    public boolean allocate(ServerPlayer owner, Entity pod, List<Portion> plan) {
        List<Offer> lots = PODS.get(pod.getUUID()).lots;
        if (lots.stream().anyMatch(o -> o.intended() != null) || plan.stream().noneMatch(p -> his(owner, p.recipient()) != null)) return false;
        List<Offer> divided = new ArrayList<>();
        for (Portion p : plan) {
            Offer from = lots.get(p.index());
            if (!(owner.serverLevel().getEntity(p.recipient()) instanceof CompanionEntity)) continue;
            divided.add(new Offer(divided.size(), from.kind(), from.sample(), p.amount(), p.recipient(), List.of(p.recipient())));
        }
        lots.clear();
        lots.addAll(divided);
        return true;
    }

    @Override
    public int collect(ServerPlayer owner, Entity pod, LivingEntity who, int index, int count, IItemHandler storage) {
        List<Offer> lots = PODS.get(pod.getUUID()).lots;
        Offer lot = lots.get(index);
        if (!who.getUUID().equals(lot.intended()) || who.distanceToSqr(pod) > 9 || !who.hasLineOfSight(pod)) return 0;
        int wanted = Math.min(count, lot.amount());
        int moved = wanted - ItemHandlerHelper.insertItemStacked(storage, lot.sample().copyWithCount(wanted), false).getCount();
        lots.set(index, new Offer(index, lot.kind(), lot.sample(), lot.amount() - moved, lot.intended(), lot.eligible()));
        return moved;
    }
}
