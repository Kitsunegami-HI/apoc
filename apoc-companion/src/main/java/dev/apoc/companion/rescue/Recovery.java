package dev.apoc.companion.rescue;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.CompanionMenu;
import dev.apoc.companion.compat.ark.RecoveryStore;
import dev.apoc.companion.reserve.Merits;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.Gear;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.event.SortieEvent;
import dev.apoc.lib.service.ArkQuery;
import dev.apoc.lib.service.MedicalApi;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** No rescue tickets. The actual passenger, not a copy of her inventory, is the source of a return. */
@EventBusSubscriber(modid = ApocCompanion.MODID)
public final class Recovery {
    private static final String PENDING = "apoc_companion:returned_kit";
    private record Crossing(Fallen body, int tick) {}
    private static final Map<ServerPlayer, Crossing> EXTRACTING = new WeakHashMap<>();

    private Recovery() {}

    static void open(ServerPlayer player, CompanionEntity her) {
        if (!CompanionMenu.accessible(player, her) || MedicalApi.get().isDowned(player)
                || !PlayerActionEvent.allowed(player, ApocCompanion.id("recover_equipment"))
                || !CompanionMenu.accessible(player, her)) return;
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new CompanionMenu(id, inventory, her),
                her.getDisplayName()), buf -> buf.writeVarInt(her.getId()));
    }

    /** Reserve a distinct gesture before medical consumes the interaction. Empty hand stays available for aid/carry. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void interact(PlayerInteractEvent.EntityInteract e) {
        if (e.getHand() != InteractionHand.MAIN_HAND || !(e.getTarget() instanceof CompanionEntity her)) return;
        var player = e.getEntity();
        if (player.isSpectator()) return;
        if (her instanceof Fallen body) {
            if (player instanceof ServerPlayer p && body.accessibleBy(p) && !body.expired()) {
                if (p.isShiftKeyDown() && p.getMainHandItem().isEmpty()) body.lift(p);
                else open(p, body);
            }
        } else {
            if (!player.isShiftKeyDown() || player.getMainHandItem().isEmpty() || !player.getUUID().equals(her.getOwnerUUID())
                    || !(her.limp() || her.downed() || MedicalApi.get().isHeld(her))) return;
            if (player instanceof ServerPlayer p) open(p, her);
        }
        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void lower(PlayerInteractEvent.RightClickBlock e) {
        var p = e.getEntity();
        if (!p.isShiftKeyDown() || !p.getMainHandItem().isEmpty() || e.getHand() != InteractionHand.MAIN_HAND) return;
        for (var passenger : p.getPassengers()) if (passenger instanceof Fallen body) {
            if (p instanceof ServerPlayer server && PlayerActionEvent.allowed(server, ApocCompanion.id("lower_body"))) body.lower(server);
            e.setCancellationResult(InteractionResult.SUCCESS);
            e.setCanceled(true);
            return;
        }
    }

    @SubscribeEvent
    static void extracting(SortieEvent.Extract event) {
        var p = event.player();
        for (var passenger : p.getPassengers()) if (passenger instanceof Fallen body && body.accessibleBy(p))
            EXTRACTING.put(p, new Crossing(body, p.server.getTickCount()));
    }

    @SubscribeEvent
    static void arrived(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        var trip = EXTRACTING.remove(p);
        if (trip != null && p.server.getTickCount() == trip.tick() && ArkQuery.get().aboard(p.level())) deliver(p, trip.body());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        EXTRACTING.remove(p);
        for (var passenger : p.getPassengers()) if (passenger instanceof Fallen body) body.lower(p);
    }

    @SubscribeEvent
    static void copy(PlayerEvent.Clone event) {
        CompoundTag from = event.getOriginal().getPersistentData();
        if (from.contains(PENDING)) event.getEntity().getPersistentData().put(PENDING, from.getList(PENDING, Tag.TAG_COMPOUND).copy());
    }

    /** Retry on board, including after the owner makes space in an open warehouse. */
    @SubscribeEvent
    static void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        if (!EXTRACTING.isEmpty()) EXTRACTING.remove(p);
        if (p.tickCount % 40 == 0 && p.getPersistentData().contains(PENDING) && ArkQuery.get().aboard(p.level())) deposit(p);
    }

    static void deliver(ServerPlayer owner, Fallen body) {
        if (!ArkQuery.get().aboard(owner.level()) || !body.accessibleBy(owner) || body.expired()) return;
        returnKit(owner, body);
        if (body.contract() != null) Merits.carriedHome(owner, body.getName(), body.contract());
    }

    /** At a confirmed arrival; the only operation that transfers the contents and consumes the remains. */
    public static void returnKit(ServerPlayer owner, Fallen body) {
        if (!body.accessibleBy(owner) || body.expired()) return;
        body.settle();
        List<ItemStack> items = new ArrayList<>();
        // Unpack the live carriers before detaching them. A filled bag cannot enter ordinary warehouse slots.
        Gear gear = Gear.of(body);
        for (Carrier.Kind kind : Carrier.Kind.values()) {
            var inv = gear.carrier(kind);
            if (inv == null) continue;
            for (int i = 0; i < inv.getSlots(); i++) {
                var stack = inv.extractItem(i, Integer.MAX_VALUE, false);
                if (!stack.isEmpty()) items.add(stack);
            }
        }
        gear.flush();
        items.addAll(Rescues.takeAll(body));
        var data = owner.getPersistentData();
        var queued = data.getList(PENDING, Tag.TAG_COMPOUND);
        for (ItemStack stack : items) queued.add(stack.save(owner.registryAccess()));
        data.put(PENDING, queued);
        body.discard();
        int left = deposit(owner);
        owner.displayClientMessage(Component.translatable(left == 0 ? "apoc_companion.reserve.returned"
                : "apoc_companion.reserve.queued", left), false);
    }

    public static int deposit(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        ListTag queue = data.getList(PENDING, Tag.TAG_COMPOUND);
        if (queue.isEmpty()) {
            data.remove(PENDING);
            return 0;
        }
        var store = RecoveryStore.warehouse(player);
        if (store == null) return queue.size();
        ListTag pending = new ListTag();
        for (Tag entry : queue) {
            var parsed = ItemStack.parse(player.registryAccess(), entry);
            if (parsed.isEmpty()) {
                pending.add(entry);
                continue;
            }
            var stack = parsed.get();
            ItemStack left = RecoveryStore.insert(store, stack);
            if (left.isEmpty()) continue;
            boolean valid = false;
            for (int i = 0; i < store.getSlots(); i++) if (store.isItemValid(i, left)) { valid = true; break; }
            if (!valid) player.getInventory().add(left);
            if (!left.isEmpty()) pending.add(left.save(player.registryAccess()));
        }
        if (pending.isEmpty()) data.remove(PENDING);
        else data.put(PENDING, pending);
        return pending.size();
    }
}
