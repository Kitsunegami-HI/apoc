package dev.apoc.guns.tacz;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.gun.AbstractGunItem;
import com.tacz.guns.entity.shooter.ShooterDataHolder;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.FeedType;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.magazine.Capacities;
import dev.apoc.guns.magazine.FeedData;
import dev.apoc.guns.magazine.Magazine;
import dev.apoc.guns.magazine.MagazineItem;
import dev.apoc.guns.round.Rounds;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Guns that take magazines ({@link Capacities}). A gun remembers the size of the one in it ({@link ApocGuns#INSERTED}), or
 * that it has none; one that says nothing of it, as TaCZ made it, has one that holds what is in it. So has one that says a
 * size which does not hold what is in it, or which its family has not (as a gun may say that takes its calibre's
 * ammunition now), as a magazine of another family becomes one of this
 * ({@link Capacities#sizeFor(Magazine.Family, Magazine.Size, int)}). Either says that size from then on ({@link #settle}).
 * Reloading, it is changed for the fullest in the inventory, if that has more in it.
 */
public final class Magazines {
    /** Worked out of the guns that were there then: TaCZ makes new ones of them all each time it loads them. */
    private record Known(Object guns, FeedData.Payload data, Capacities capacities) {}

    private static volatile Known known = new Known(null, null, Capacities.NONE);

    private Magazines() {}

    public static Capacities capacities() {
        try {
            return workedOut();
        } catch (ConcurrentModificationException e) {
            return known.capacities; // a client asks, while the server of its single player world is loading them
        }
    }

    private static Capacities workedOut() {
        Iterator<Map.Entry<ResourceLocation, CommonGunIndex>> guns = TimelessAPI.getAllCommonGunIndex().iterator();
        Object first = guns.hasNext() ? guns.next().getValue() : null;
        FeedData.Payload data = FeedData.now();
        Known now = known;
        if (now.guns != first || now.data != data) {
            List<Capacities.Gun> all = new ArrayList<>();
            TimelessAPI.getAllCommonGunIndex().forEach(entry -> all.add(gun(entry.getKey(), entry.getValue())));
            known = now = new Known(first, data, new Capacities(all, data.guns(), data.sizes()));
        }
        return now.capacities;
    }

    private static Capacities.Gun gun(ResourceLocation id, CommonGunIndex index) {
        GunData data = index.getGunData();
        int[] extended = data.getExtendedMagAmmoAmount();
        return new Capacities.Gun(id, new Magazine.Family(data.getAmmoId(), index.getType()), data.getAmmoAmount(),
                extended == null ? List.of() : Arrays.stream(extended).boxed().toList(),
                data.getScriptParam() != null && data.getScriptParam().containsKey("loop"),
                data.getReloadData().getType() == FeedType.MAGAZINE && !data.getReloadData().isInfinite());
    }

    /** The family of magazines {@code gun} takes; null if it takes none, or is fed with something it only pretends to have. */
    public static Magazine.Family family(ItemStack gun) {
        IGun item = IGun.getIGunOrNull(gun);
        return item == null || item.useDummyAmmo(gun) ? null : capacities().of(item.getGunId(gun)).orElse(null);
    }

    /** Which magazine is in {@code gun}, of {@code family}; empty if none is. */
    private static Optional<Magazine> inserted(ItemStack gun, Magazine.Family family) {
        int count = ((IGun) gun.getItem()).getCurrentAmmoCount(gun);
        Optional<Magazine.Size> said = gun.get(ApocGuns.INSERTED);
        if (said != null && said.isPresent()) return said.map(size -> new Magazine(family, capacities().sizeFor(family, size, count)));
        if (said != null && count <= 0) return Optional.empty();
        return Optional.of(new Magazine(family, capacities().sizeFor(family, count)));
    }

    /**
     * A gun that says nothing of its magazine, or a size of it which does not hold what is in it or which its family has not,
     * says the one it is taken to have ({@link #inserted}) from now on. Else, as it is fired, it would be taken to have
     * smaller and smaller ones, by what is left in it, and the smallest would come out of it.
     */
    static void settle(ItemStack gun) {
        Optional<Magazine.Size> said = gun.get(ApocGuns.INSERTED);
        Magazine.Family family = said != null && said.isEmpty() ? null : family(gun);
        if (family == null) return;
        Magazine.Size size = inserted(gun, family).orElseThrow().size();
        if (said == null || size != said.get()) gun.set(ApocGuns.INSERTED, Optional.of(size));
    }

    /** The player wants the empty magazine out of the gun in their hand, which TaCZ thinks there is nothing in. */
    public record TakeOut() implements CustomPacketPayload {
        public static final Type<TakeOut> TYPE = new Type<>(ApocGuns.id("take_magazine"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TakeOut> STREAM_CODEC = StreamCodec.unit(new TakeOut());

        @Override
        public Type<TakeOut> type() {
            return TYPE;
        }

        public static void handle(ServerPlayer player) {
            ItemStack gun = player.getMainHandItem();
            ShooterDataHolder data = IGunOperator.fromLivingEntity(player).getDataHolder();
            if (!emptyIn(gun) || data.reloadStateType.isReloading() || !PlayerActionEvent.allowed(player, TYPE.id())) return;
            ((AbstractGunItem) gun.getItem()).unloadAmmo(data, gun, player);
        }
    }

    /** Whether {@code gun} has a magazine in it, and not a round, in that or its chamber. */
    public static boolean emptyIn(ItemStack gun) {
        Magazine.Family family = family(gun);
        return family != null && inserted(gun, family).isPresent() && Loads.inMagazine(gun) + Loads.inChamber(gun) == 0;
    }

    /** Whether {@code gun} takes magazines and has none in it. */
    public static boolean without(ItemStack gun) {
        Magazine.Family family = family(gun);
        return family != null && inserted(gun, family).isEmpty();
    }

    /** How many rounds {@code gun}'s magazine holds; -1 if it takes none. One without one is taken to have the smallest. */
    public static int holds(ItemStack gun) {
        Magazine.Family family = family(gun);
        return family == null ? -1 : capacities().holds(inserted(gun, family).orElse(new Magazine(family, Magazine.Size.STANDARD)));
    }

    /** Whether {@code shooter} has a better magazine for {@code gun} than what is in it. */
    public static boolean canReload(LivingEntity shooter, ItemStack gun, Magazine.Family family) {
        IItemHandler from = shooter.getCapability(Capabilities.ItemHandler.ENTITY);
        return from != null && best(from, gun, family) >= 0;
    }

    /**
     * The slot of the magazine {@code gun} would be reloaded with: the fullest, if it has more in it than the gun's; else -1.
     * One that has more than it should, by what the data says now, would lose them in a gun.
     */
    public static int best(IItemHandler from, ItemStack gun, Magazine.Family family) {
        int best = -1, most = Math.max(0, ((IGun) gun.getItem()).getCurrentAmmoCount(gun));
        for (int i = 0; i < from.getSlots(); i++) {
            ItemStack stack = from.getStackInSlot(i);
            if (!fits(stack, family)) continue;
            int rounds = MagazineItem.in(stack).size();
            if (rounds <= most || rounds > MagazineItem.holds(stack)) continue;
            best = i;
            most = rounds;
        }
        return best;
    }

    /**
     * How many magazines for {@code gun} {@code holder} has to hand with anything in them; -1 if it takes none. To hand is
     * where a reload looks: its item handler (the inventory; with apoc-gear, the chest rig too).
     */
    public static int spare(LivingEntity holder, ItemStack gun) {
        Magazine.Family family = family(gun);
        IItemHandler from = holder.getCapability(Capabilities.ItemHandler.ENTITY);
        if (family == null) return -1;
        if (from == null) return 0;
        int spare = 0;
        for (int i = 0; i < from.getSlots(); i++) {
            ItemStack stack = from.getStackInSlot(i);
            if (fits(stack, family) && MagazineItem.in(stack).size() > 0) spare++;
        }
        return spare;
    }

    private static boolean fits(ItemStack stack, Magazine.Family family) {
        Magazine which = MagazineItem.which(stack);
        return which != null && which.family().equals(family);
    }

    /**
     * Changes {@code gun}'s magazine for the best in {@code from}, where the old one takes its place. Returns how many more
     * rounds there are to be in the gun, which TaCZ puts there; 0 if there is no better one.
     */
    static int change(IItemHandler from, ItemStack gun, Magazine.Family family) {
        int slot = best(from, gun, family);
        if (slot < 0) return 0;
        ItemStack next = from.extractItem(slot, 1, false);
        if (!fits(next, family)) return 0;
        int had = Math.max(0, ((IGun) gun.getItem()).getCurrentAmmoCount(gun));
        ItemStack old = taken(gun, family);
        if (!old.isEmpty() && !from.insertItem(slot, old, true).isEmpty()) {
            from.insertItem(slot, next, false); // it does not go in there, of all places
            return 0;
        }
        from.insertItem(slot, old, false);
        Rounds rounds = MagazineItem.in(next);
        gun.set(ApocGuns.INSERTED, Optional.of(MagazineItem.which(next).size()));
        Loads.changed(gun, had, rounds);
        return rounds.size() - had;
    }

    /** The magazine in {@code gun}, with what is in it, as it would be out of it; empty if there is none. */
    static ItemStack taken(ItemStack gun, Magazine.Family family) {
        return inserted(gun, family).map(magazine -> MagazineItem.of(magazine, Loads.magazine(gun))).orElse(ItemStack.EMPTY);
    }
}
