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
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.round.Rounds;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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

    private Loads() {}

    /** Ammunition of a special round. */
    public static ItemStack ammunition(ResourceLocation ammo, ResourceLocation round, int count) {
        ItemStack stack = AmmoItemBuilder.create().setId(ammo).setCount(count).build();
        stack.set(ApocGuns.ROUND, round);
        stack.set(DataComponents.ITEM_NAME, Component.translatable("item.apoc_guns.round", RoundTypes.name(Optional.of(round)),
                TimelessAPI.getCommonAmmoIndex(ammo).map(index -> Component.translatable(index.getPojo().getName())).orElseGet(() -> Component.literal(ammo.toString()))));
        return stack;
    }

    /** Ammunition of a special round, of every calibre it is made in. */
    public static List<ItemStack> allOf(ResourceLocation round) {
        return TimelessAPI.getAllCommonAmmoIndex().stream().map(Map.Entry::getKey).sorted()
                .filter(ammo -> RoundTypes.get(round).stream().anyMatch(type -> type.madeIn(ammo))).map(ammo -> ammunition(ammo, round, 1)).toList();
    }

    /** The special round a gun fires next, if it is one. While a shot goes off, the one that is being fired. */
    public static Optional<ResourceLocation> next(ItemStack gun) {
        Rounds loaded = gun.get(ApocGuns.LOADED);
        return loaded == null ? Optional.empty() : loaded.next();
    }

    /** What is in a gun with special rounds in it, as far as can be told from its stack; null for others. */
    public static Rounds in(ItemStack gun) {
        Rounds loaded = gun.get(ApocGuns.LOADED);
        GunData data = loaded == null ? null : data(gun);
        return data == null ? null : loaded.counted(count(gun, data), chambered(gun, data), Rounds.NONE);
    }

    /** Makes what is known of the rounds in {@code gun} agree with how many TaCZ says there are. */
    public static void settle(ItemStack gun) {
        Rounds known = gun.get(ApocGuns.LOADED);
        Loading loading = LOADING.get(gun);
        GunData data = known == null && loading == null ? null : data(gun);
        if (data == null) return;
        if (data.getReloadData().getType() == FeedType.INVENTORY) {
            gun.remove(ApocGuns.LOADED);
            return;
        }
        Rounds before = known == null ? loading.before : known;
        int count = count(gun, data);
        if (loading != null && count > before.size()) LOADING.remove(gun);
        // They go in under the one that was in the chamber before: if there was none, one of them may be in it now.
        set(gun, loading == null ? before.counted(count, chambered(gun, data), Rounds.NONE) : before.counted(count, loading.chambered, loading.taken));
    }

    /** A reload begins: whatever was taken for one broken off is lost, as TaCZ has it. */
    static void begin(ItemStack gun) {
        LOADING.remove(gun);
    }

    /** {@code take} takes ammunition for {@code gun} out of {@code from}; returns what it does. */
    public static int take(IItemHandler from, ItemStack gun, IntSupplier take) {
        int slots = from.getSlots();
        Rounds[] were = new Rounds[slots];
        boolean special = gun.has(ApocGuns.LOADED) || LOADING.containsKey(gun);
        for (int i = 0; i < slots; i++) {
            ItemStack stack = from.getStackInSlot(i);
            special |= stack.has(ApocGuns.ROUND);
            were[i] = ammunition(stack);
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
        return stack.getItem() instanceof IAmmo ? Rounds.of(Optional.ofNullable(stack.get(ApocGuns.ROUND)), stack.getCount()) : Rounds.NONE;
    }

    /**
     * {@code amount} rounds, or all if it is -1, come out of the magazine, and the one in the chamber if {@code barrel}:
     * the special ones here, to {@code whose}, and the others by {@code rest}, which is told how many. Returns how many did.
     */
    public static int unload(LivingEntity whose, ItemStack gun, boolean barrel, int amount, IntUnaryOperator rest) {
        settle(gun);
        Rounds loaded = gun.get(ApocGuns.LOADED);
        GunData data = data(gun);
        if (loaded == null || data == null || amount < -1 || whose.level().isClientSide()) return rest.applyAsInt(amount);
        IGun item = (IGun) gun.getItem();
        int chambered = chambered(gun, data), magazine = count(gun, data) - chambered;
        int out = amount == -1 ? magazine : Math.min(amount, magazine);
        Rounds fromMagazine = loaded.part(chambered, out);
        Rounds fromChamber = loaded.part(0, barrel ? chambered : 0);
        Rounds left = loaded.part(fromChamber.size(), chambered - fromChamber.size()).then(loaded.after(chambered + out));
        int given = 0;
        if (returnsAmmo(whose, gun, data)) {
            for (Rounds.Run run : fromChamber.then(fromMagazine).runs()) run.round().ifPresent(round -> give(whose, data.getAmmoId(), round, run.count()));
            given = fromMagazine.special() + fromChamber.special();
            item.setCurrentAmmoCount(gun, magazine - fromMagazine.special());
            if (fromChamber.special() > 0) item.setBulletInBarrel(gun, false);
        }
        int others = rest.applyAsInt(amount == -1 || given == 0 ? amount : out - fromMagazine.special());
        set(gun, left);
        settle(gun);
        return given + others;
    }

    /** Whether rounds taken out of it go back to them, as TaCZ has it. */
    private static boolean returnsAmmo(LivingEntity whose, ItemStack gun, GunData data) {
        return IGunOperator.fromLivingEntity(whose).needCheckAmmo() && !data.getReloadData().isInfinite() && data.getReloadData().getType() != FeedType.FUEL
                && !((IGun) gun.getItem()).useDummyAmmo(gun) && TimelessAPI.getCommonAmmoIndex(data.getAmmoId()).isPresent();
    }

    private static void give(LivingEntity whose, ResourceLocation ammo, ResourceLocation round, int count) {
        int most = TimelessAPI.getCommonAmmoIndex(ammo).map(CommonAmmoIndex::getStackSize).orElse(1);
        for (int left = count; left > 0; left -= most) {
            ItemStack stack = ammunition(ammo, round, Math.min(left, most));
            if (whose instanceof Player player) ItemHandlerHelper.giveItemToPlayer(player, stack);
            else whose.spawnAtLocation(stack);
        }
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
