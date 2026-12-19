package dev.apoc.guns.tacz;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IAmmoBox;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.resource.index.CommonAmmoIndex;
import com.tacz.guns.resource.index.CommonGunIndex;
import com.tacz.guns.resource.pojo.data.gun.Bolt;
import com.tacz.guns.resource.pojo.data.gun.FeedType;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.util.AttachmentDataUtils;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.magazine.Magazine;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.round.Rounds;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * Which rounds are in a gun. TaCZ counts them and no more: this keeps what they are beside the count
 * ({@link ApocGuns#LOADED}), and makes it agree with the count again ({@link #settle}) before and after each shot, and every
 * tick while the gun is held.
 */
public final class Loads {
    /** A gun into which special rounds go: what was in it, with or without one in its chamber, and what has been taken out of the inventory for it since. */
    private record Loading(Rounds before, int chambered, Rounds taken) {}

    /** By the gun's own stack. The rounds are in the gun the same tick, or with some guns' scripts a little later. */
    private static final Map<ItemStack, Loading> LOADING = new WeakHashMap<>();
    /** A gun whose magazine has been changed: how many rounds it had in it, which it says until TaCZ puts the new ones there. */
    private static final Map<ItemStack, Integer> CHANGED = new WeakHashMap<>();

    private Loads() {}

    /** Ammunition of {@code round}. */
    public static ItemStack ammunition(ResourceLocation ammo, Round round, int count) {
        ItemStack stack = AmmoItemBuilder.create().setId(ammo).setCount(count).build();
        mark(stack, ammo, round);
        return stack;
    }

    /** Makes {@code stack}, ammunition of {@code ammo}, {@code round}, as {@link #ammunition} makes it: so that the two stack. */
    public static void mark(ItemStack stack, ResourceLocation ammo, Round round) {
        round.special().ifPresent(special -> {
            stack.set(ApocGuns.ROUND, special);
            stack.set(DataComponents.ITEM_NAME, Component.translatable("item.apoc_guns.round", RoundTypes.name(round.special()), name(ammo)));
        });
        round.madeBy().ifPresent(who -> stack.set(ApocGuns.MADE_BY, who));
    }

    /** What a kind of ammunition is called. */
    public static Component name(ResourceLocation ammo) {
        return TimelessAPI.getCommonAmmoIndex(ammo).<Component>map(index -> Component.translatable(index.getPojo().getName())).orElseGet(() -> Component.literal(ammo.toString()));
    }

    /** Ammunition of a special round, of every calibre it is made in. */
    public static List<ItemStack> allOf(ResourceLocation round) {
        return TimelessAPI.getAllCommonAmmoIndex().stream().map(Map.Entry::getKey).sorted()
                .filter(ammo -> RoundTypes.get(round).stream().anyMatch(type -> type.madeIn(ammo))).map(ammo -> ammunition(ammo, Round.of(round), 1)).toList();
    }

    /** The special round a gun fires next, if it is one. While a shot goes off, the one that is being fired. */
    public static Optional<ResourceLocation> next(ItemStack gun) {
        Rounds loaded = gun.get(ApocGuns.LOADED);
        return loaded == null ? Optional.empty() : loaded.next();
    }

    /**
     * The special round {@code shooter}'s next shot out of {@code gun} is, if it is one, asked before the shot: the one first in
     * it ({@link #next}); or, for a gun fed out of the inventory, which takes its round only as it fires, the one it will take,
     * as TaCZ looks for it: the first of the gun's ammunition there that can be taken out, slot by slot (out of an ammo box,
     * an ordinary one). None if it will take none, as in creative mode.
     */
    public static Optional<ResourceLocation> nextShot(LivingEntity shooter, ItemStack gun) {
        GunData data = data(gun);
        if (data == null || data.getReloadData().getType() != FeedType.INVENTORY) return next(gun);
        IItemHandler from = shooter.getCapability(Capabilities.ItemHandler.ENTITY);
        if (from == null || !returnsAmmo(shooter, gun, data)) return Optional.empty();
        for (int i = 0; i < from.getSlots(); i++) {
            ItemStack stack = from.getStackInSlot(i);
            if (stack.getItem() instanceof IAmmo ammo && ammo.isAmmoOfGun(gun, stack) && !from.extractItem(i, 1, true).isEmpty()) return Round.of(stack).special();
            if (stack.getItem() instanceof IAmmoBox box && box.isAmmoBoxOfGun(gun, stack) && box.getAmmoCount(stack) > 0) return Optional.empty();
        }
        return Optional.empty();
    }

    /** What is in a gun with special rounds in it, as far as can be told from its stack; null for others. */
    public static Rounds in(ItemStack gun) {
        Rounds loaded = gun.get(ApocGuns.LOADED);
        GunData data = loaded == null ? null : data(gun);
        return data == null ? null : loaded.counted(count(gun, data), chambered(gun, data), Rounds.NONE);
    }

    /** The special round in a gun that is fired next, if it is one, as far as can be told from its stack. */
    public static Optional<ResourceLocation> nextIn(ItemStack gun) {
        Rounds loaded = in(gun);
        return loaded == null ? Optional.empty() : loaded.next();
    }

    /** How many rounds there are in a gun's magazine, whatever sort it has. */
    public static int inMagazine(ItemStack gun) {
        GunData data = data(gun);
        return data == null ? 0 : count(gun, data) - chambered(gun, data);
    }

    /** How many there are in its chamber: one, or none. */
    public static int inChamber(ItemStack gun) {
        GunData data = data(gun);
        return data == null ? 0 : chambered(gun, data);
    }

    /** How many its magazine holds. */
    public static int holds(ItemStack gun) {
        GunData data = data(gun);
        return data == null ? 0 : AttachmentDataUtils.getAmmoCountWithAttachment(gun, data);
    }

    /**
     * Makes what is known of the rounds in {@code gun} agree with how many TaCZ says there are; and the magazine it says it
     * has, with the one it is taken to have ({@link Magazines#settle}).
     */
    public static void settle(ItemStack gun) {
        Magazines.settle(gun);
        Rounds known = gun.get(ApocGuns.LOADED);
        Loading loading = LOADING.get(gun);
        GunData data = known == null && loading == null ? null : data(gun);
        if (data == null) return;
        if (data.getReloadData().getType() == FeedType.INVENTORY) {
            gun.remove(ApocGuns.LOADED);
            return;
        }
        Integer had = CHANGED.get(gun);
        if (had != null && had == count(gun, data) - chambered(gun, data)) return;
        CHANGED.remove(gun);
        Rounds before = known == null ? loading.before : known;
        int count = count(gun, data);
        if (loading != null && count > before.size()) LOADING.remove(gun);
        // They go in under the one that was in the chamber before: if there was none, one of them may be in it now.
        set(gun, loading == null ? before.counted(count, chambered(gun, data), Rounds.NONE) : before.counted(count, loading.chambered, loading.taken));
    }

    /**
     * Makes every round in {@code gun}, as many as TaCZ says there are, one of {@code round}: what another mod loaded it with
     * ({@link Fills}). A gun fed out of the inventory has none of its own, and is left as it is.
     */
    public static void fill(ItemStack gun, Round round) {
        GunData data = data(gun);
        if (data == null || data.getReloadData().getType() == FeedType.INVENTORY) return;
        LOADING.remove(gun);
        CHANGED.remove(gun);
        set(gun, Rounds.of(round, count(gun, data)));
    }

    /**
     * One not a player has just loaded {@code gun} out of what she carries ({@link Fills#loaded}), its count up by what went
     * in and nothing chambered since. What TaCZ's search took for it is noted already ({@link #take}); {@code byHand} went in
     * on top of what was in it, under the one in its chamber, the first of them first, as into a magazine. What is known of
     * the rounds in it agrees with its count from now on, as a player's does every tick: nothing else settles hers before
     * she fires, and a copy of it (put in her rig, saved) would not have what was only noted beside it.
     */
    public static void loaded(ItemStack gun, Rounds byHand) {
        GunData data = data(gun);
        if (data == null || data.getReloadData().getType() == FeedType.INVENTORY) return;
        if (byHand.size() > 0) {
            int count = count(gun, data), chambered = chambered(gun, data), was = Math.max(0, count - byHand.size());
            LOADING.remove(gun);
            CHANGED.remove(gun);
            Rounds before = gun.getOrDefault(ApocGuns.LOADED, Rounds.ordinary(was)).counted(was, chambered, Rounds.NONE);
            set(gun, before.counted(count, chambered, byHand));
        }
        settle(gun);
    }

    /** A reload begins: whatever was taken for one broken off is lost, as TaCZ has it. */
    static void begin(ItemStack gun) {
        LOADING.remove(gun);
    }

    /** {@code gun} has another magazine in it, with {@code rounds}, where its own had {@code had} of them. */
    static void changed(ItemStack gun, int had, Rounds rounds) {
        int chambered = chambered(gun, data(gun));
        set(gun, gun.getOrDefault(ApocGuns.LOADED, Rounds.ordinary(chambered)).part(0, chambered).then(rounds));
        LOADING.remove(gun);
        CHANGED.put(gun, had);
    }

    /** What is in {@code gun}'s magazine. */
    static Rounds magazine(ItemStack gun) {
        GunData data = data(gun);
        int count = count(gun, data), chambered = chambered(gun, data);
        return gun.getOrDefault(ApocGuns.LOADED, Rounds.ordinary(count)).counted(count, chambered, Rounds.NONE).after(chambered);
    }

    /** {@code take} takes ammunition for {@code gun} out of {@code from}; returns what it does. */
    public static int take(IItemHandler from, ItemStack gun, IntSupplier take) {
        Magazine.Family family = Magazines.family(gun);
        if (family != null) {
            settle(gun);
            return Magazines.change(from, gun, family);
        }
        int slots = from.getSlots();
        Rounds[] were = new Rounds[slots];
        boolean special = gun.has(ApocGuns.LOADED) || LOADING.containsKey(gun);
        for (int i = 0; i < slots; i++) {
            ItemStack stack = from.getStackInSlot(i);
            were[i] = ammunition(stack);
            special |= !were[i].ordinary();
        }
        if (!special) return take.getAsInt();
        settle(gun);
        int total = take.getAsInt();
        Rounds taken = Rounds.NONE;
        for (int i = 0; i < slots; i++) {
            taken = taken.then(were[i].after(ammunition(from.getStackInSlot(i)).size()));
        }
        GunData data = data(gun);
        if (data == null) return total;
        if (data.getReloadData().getType() == FeedType.INVENTORY) {
            // It has no magazine: this is the round that is being fired.
            set(gun, taken);
            return total;
        }
        Loading loading = LOADING.get(gun);
        Rounds all = loading == null ? taken : loading.taken.then(taken);
        if (!all.ordinary()) LOADING.put(gun, new Loading(gun.getOrDefault(ApocGuns.LOADED, Rounds.ordinary(count(gun, data))), chambered(gun, data), all));
        return total;
    }

    /** The ammunition a stack is, or has in it, as an ammo box does. */
    private static Rounds ammunition(ItemStack stack) {
        if (stack.getItem() instanceof IAmmoBox box) return Rounds.ordinary(box.getAmmoCount(stack));
        return stack.getItem() instanceof IAmmo ? Rounds.of(Round.of(stack), stack.getCount()) : Rounds.NONE;
    }

    /**
     * {@code amount} rounds, or all if it is -1, come out of the magazine, and the one in the chamber if {@code barrel}:
     * the special ones here, to {@code whose}, and the others by {@code rest}, which is told how many. Returns how many did.
     */
    public static int unload(LivingEntity whose, ItemStack gun, boolean barrel, int amount, IntUnaryOperator rest) {
        settle(gun);
        GunData data = data(gun);
        Rounds loaded = data == null ? null : gun.getOrDefault(ApocGuns.LOADED, Rounds.ordinary(count(gun, data)));
        if (data == null || amount < -1 || whose.level().isClientSide()) return rest.applyAsInt(amount);
        IGun item = (IGun) gun.getItem();
        int chambered = chambered(gun, data), magazine = count(gun, data) - chambered;
        Magazine.Family family = Magazines.family(gun);
        if (family != null && returnsAmmo(whose, gun, data)) {
            // Out comes the magazine, with all that is in it.
            ItemStack taken = Magazines.taken(gun, family);
            item.setCurrentAmmoCount(gun, 0);
            gun.set(ApocGuns.INSERTED, Optional.empty());
            give(whose, taken);
            Rounds chamber = loaded.part(0, chambered);
            if (barrel && chambered > 0) {
                give(whose, ammunition(data.getAmmoId(), chamber.runs().getFirst().round(), 1));
                item.setBulletInBarrel(gun, false);
                chamber = Rounds.NONE;
            }
            set(gun, chamber);
            return magazine + chambered - chamber.size();
        }
        if (gun.get(ApocGuns.LOADED) == null) return rest.applyAsInt(amount);
        int out = amount == -1 ? magazine : Math.min(amount, magazine);
        Rounds fromMagazine = loaded.part(chambered, out);
        Rounds fromChamber = loaded.part(0, barrel ? chambered : 0);
        Rounds left = loaded.part(fromChamber.size(), chambered - fromChamber.size()).then(loaded.after(chambered + out));
        int given = 0;
        if (returnsAmmo(whose, gun, data)) {
            for (Rounds.Run run : fromChamber.then(fromMagazine).runs()) {
                if (!run.round().equals(Round.ORDINARY)) give(whose, data.getAmmoId(), run.round(), run.count());
            }
            given = fromMagazine.special() + fromChamber.special();
            item.setCurrentAmmoCount(gun, magazine - fromMagazine.special());
            if (fromChamber.special() > 0) item.setBulletInBarrel(gun, false);
        }
        int others = rest.applyAsInt(amount == -1 || given == 0 ? amount : out - fromMagazine.special());
        set(gun, left);
        settle(gun);
        return given + others;
    }

    /** Whether {@code gun} has any rounds in it. One that is fed out of its holder's inventory has none. */
    public static boolean holdsRounds(ItemStack gun) {
        GunData data = data(gun);
        return data != null && data.getReloadData().getType() != FeedType.INVENTORY && count(gun, data) > 0;
    }

    /** The round that {@code gun} fires next comes out of it, to {@code whose}. */
    public static void eject(LivingEntity whose, ItemStack gun) {
        eject(whose, gun, stack -> give(whose, stack));
    }

    /** The round that {@code gun} fires next comes out of it; if it goes back to {@code whose} (as TaCZ has it), {@code to} takes it. */
    public static void eject(LivingEntity whose, ItemStack gun, Consumer<ItemStack> to) {
        if (!holdsRounds(gun)) return;
        settle(gun);
        GunData data = data(gun);
        IGun item = (IGun) gun.getItem();
        Round round = gun.getOrDefault(ApocGuns.LOADED, Rounds.ordinary(1)).runs().getFirst().round();
        if (chambered(gun, data) > 0) item.setBulletInBarrel(gun, false);
        else item.setCurrentAmmoCount(gun, item.getCurrentAmmoCount(gun) - 1);
        settle(gun);
        if (returnsAmmo(whose, gun, data)) to.accept(ammunition(data.getAmmoId(), round, 1));
    }

    /** Whether rounds taken out of it go back to them, as TaCZ has it; for a gun fed out of the inventory, whether it takes them out of it. */
    private static boolean returnsAmmo(LivingEntity whose, ItemStack gun, GunData data) {
        return IGunOperator.fromLivingEntity(whose).needCheckAmmo() && !data.getReloadData().isInfinite() && data.getReloadData().getType() != FeedType.FUEL
                && !((IGun) gun.getItem()).useDummyAmmo(gun) && TimelessAPI.getCommonAmmoIndex(data.getAmmoId()).isPresent();
    }

    private static void give(LivingEntity whose, ResourceLocation ammo, Round round, int count) {
        int most = TimelessAPI.getCommonAmmoIndex(ammo).map(CommonAmmoIndex::getStackSize).orElse(1);
        for (int left = count; left > 0; left -= most) give(whose, ammunition(ammo, round, Math.min(left, most)));
    }

    private static void give(LivingEntity whose, ItemStack stack) {
        if (whose instanceof Player player) ItemHandlerHelper.giveItemToPlayer(player, stack);
        else whose.spawnAtLocation(stack);
    }

    private static void set(ItemStack gun, Rounds loaded) {
        if (loaded.ordinary()) gun.remove(ApocGuns.LOADED);
        else if (!loaded.equals(gun.get(ApocGuns.LOADED))) gun.set(ApocGuns.LOADED, loaded);
    }

    /** The ammunition a gun takes; null if it is none, or of a pack that is gone. */
    public static ResourceLocation ammo(ItemStack gun) {
        GunData data = data(gun);
        return data == null ? null : data.getAmmoId();
    }

    /** What its gun pack says of a gun; null if it is none, or of a pack that is gone. */
    static GunData data(ItemStack stack) {
        IGun gun = IGun.getIGunOrNull(stack);
        return gun == null ? null : TimelessAPI.getCommonGunIndex(gun.getGunId(stack)).map(CommonGunIndex::getGunData).orElse(null);
    }

    private static int chambered(ItemStack gun, GunData data) {
        return data.getBolt() != Bolt.OPEN_BOLT && ((IGun) gun.getItem()).hasBulletInBarrel(gun) ? 1 : 0;
    }

    private static int count(ItemStack gun, GunData data) {
        return Math.max(0, ((IGun) gun.getItem()).getCurrentAmmoCount(gun)) + chambered(gun, data);
    }
}
