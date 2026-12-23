package dev.apoc.raid.supply;

import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.GunRounds;
import dev.apoc.lib.service.SquadView;
import dev.apoc.raid.Worn;
import dev.apoc.raid.compat.guns.MagazineLoot;
import dev.apoc.raid.loot.LootByValue;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

/** Whom an ark supply pod is for, what they shoot with, and the ammunition for that. */
final class SupplyAmmo {
    /** As many of one's guns are thought of, the one in hand first. */
    static final int GUNS = 3;

    private SupplyAmmo() {}

    /** {@code player}'s squad that is outside with them, in the same world: the players, and their companions on duty. */
    static List<LivingEntity> squad(ServerPlayer player) {
        List<ServerPlayer> outside = Supplies.outside(player.server);
        List<LivingEntity> all = new ArrayList<>();
        for (ServerPlayer one : SquadView.get().onlineSquad(player)) {
            if (one != player && (one.level() != player.level() || !outside.contains(one))) continue;
            all.add(one);
            for (UUID companion : CompanionQuery.get().onDutyOf(one.getUUID())) {
                if (player.serverLevel().getEntity(companion) instanceof LivingEntity her && her.isAlive()) all.add(her);
            }
        }
        return all;
    }

    /** Everything {@code who} has on them to shoot with: in hand first, then in the inventory, the rig and the backpack. */
    static List<ItemStack> carried(LivingEntity who) {
        List<ItemStack> all = new ArrayList<>(List.of(who.getMainHandItem(), who.getOffhandItem()));
        if (who instanceof Player player) all.addAll(player.getInventory().items);
        else add(all, who.getCapability(Capabilities.ItemHandler.ENTITY));
        add(all, Worn.query().carried(who));
        all.removeIf(stack -> round(stack).isEmpty());
        return all;
    }

    /** What the ark buys ammunition for: of what {@code who} {@linkplain #carried carries}, one gun for each kind of ammunition. */
    static List<ItemStack> guns(LivingEntity who) {
        List<ItemStack> guns = new ArrayList<>(), fed = new ArrayList<>();
        for (ItemStack gun : carried(who)) {
            ItemStack round = round(gun);
            if (fed.stream().anyMatch(other -> ItemStack.isSameItemSameComponents(other, round))) continue;
            guns.add(gun);
            fed.add(round);
            if (guns.size() == GUNS) break;
        }
        return guns;
    }

    /**
     * Whether one of {@code guns} takes {@code ammo}, bought for a gun that fires {@code round} ordinarily: a round of its
     * calibre, or a magazine of its own kind, whatever is in it.
     */
    static boolean takes(List<ItemStack> guns, ItemStack ammo, ItemStack round) {
        for (ItemStack gun : guns) {
            if (!ItemStack.isSameItemSameComponents(round, round(gun))) continue;
            if (LootByValue.holds(ammo) == 0) return true;
            ItemStack magazine = LootByValue.magazine(gun, round);
            if (magazine.isEmpty() || !magazine.is(ammo.getItem())) continue;
            // apoc-guns uses one item for different magazine families. Ignore the loaded round variant.
            DataComponentType<?> which = BuiltInRegistries.DATA_COMPONENT_TYPE.get(MagazineLoot.MAGAZINE);
            if (which == null || Objects.equals(magazine.get(which), ammo.get(which))) return true;
        }
        return false;
    }

    private static void add(List<ItemStack> all, IItemHandler from) {
        for (int i = 0; from != null && i < from.getSlots(); i++) all.add(from.getStackInSlot(i));
    }

    /** One ordinary round of what {@code gun} fires; empty if it fires nothing we know. */
    static ItemStack round(ItemStack gun) {
        if (gun.isEmpty()) return ItemStack.EMPTY;
        if (gun.getItem() instanceof ProjectileWeaponItem) return new ItemStack(Items.ARROW);
        return LootByValue.round(gun);
    }

    /**
     * What one gun's money goes on.
     *
     * @param magazines  full ones, {@code special} of them with special rounds in them
     * @param forSpecial what is left for loose special rounds, and {@code forRest} for ordinary ones
     */
    record Share(int magazines, int special, double forSpecial, double forRest) {
        /**
         * How {@code money} is shared out. First come as many full magazines of ordinary rounds as half of it buys: so a
         * better kit, with twice the money or more, never has fewer. Then, with up to {@code special} of the money, those are
         * filled with special rounds instead; then there are more magazines, if there may be; the rest is loose.
         *
         * @param most        as many magazines as there may be; 0 if the gun takes none
         * @param magazine    what a full magazine costs, whatever is in it; never less than ordinary rounds for it do
         * @param each        what an ordinary round costs
         * @param eachSpecial what a special one costs; 0 if there is none
         */
        static Share of(double money, double special, int most, int holds, double magazine, double each, double eachSpecial) {
            double full = Math.max(magazine, holds * each), dearer = holds * (eachSpecial - each);
            double forSpecial = eachSpecial > 0 ? money * special : 0;
            int magazines = most > 0 ? (int) Math.min(most, money / 2 / full) : 0, filled = 0;
            double left = money - magazines * full;
            while (filled < magazines && forSpecial > 0 && forSpecial >= holds * eachSpecial && left >= dearer) {
                filled++;
                forSpecial -= holds * eachSpecial;
                left -= dearer;
            }
            while (magazines < most) {
                if (forSpecial > 0 && forSpecial >= holds * eachSpecial && left >= full + dearer) {
                    filled++;
                    forSpecial -= holds * eachSpecial;
                    left -= full + dearer;
                } else if (left - forSpecial >= full) {
                    left -= full;
                } else {
                    break;
                }
                magazines++;
            }
            forSpecial = Math.min(forSpecial, left);
            return new Share(magazines, filled, forSpecial, left - forSpecial);
        }
    }

    /** Ammunition for {@code gun} worth {@code money}, in {@code magazines} full ones at most if it takes them, and loose ({@link Share}). */
    static List<ItemStack> buy(ItemStack gun, double money, int magazines, SupplyKit.Ammo of, RandomSource random) {
        ItemStack round = round(gun), special = special(round, of.rounds(), random), magazine = LootByValue.magazine(gun, round);
        double each = LootByValue.worth(round), eachSpecial = special.isEmpty() ? 0 : LootByValue.worth(special);
        Share share = Share.of(money, of.special(), magazine.isEmpty() ? 0 : magazines, LootByValue.holds(magazine), LootByValue.worth(magazine), each, eachSpecial);
        List<ItemStack> all = new ArrayList<>();
        for (int i = 0; i < share.magazines(); i++) all.add(i < share.special() ? LootByValue.magazine(gun, special) : magazine.copy());
        if (share.forSpecial() > 0) all.addAll(SupplyKit.split(special, (int) Math.round(share.forSpecial() / eachSpecial)));
        all.addAll(SupplyKit.split(round, (int) Math.round(share.forRest() / each)));
        return all;
    }

    /** {@code round} as one of the special {@code rounds} that is made in its calibre, any of those; empty if none is. */
    private static ItemStack special(ItemStack round, List<ResourceLocation> rounds, RandomSource random) {
        List<ItemStack> made = new ArrayList<>();
        for (ResourceLocation one : rounds) {
            ItemStack marked = round.copy();
            GunRounds.get().mark(marked, one);
            if (!ItemStack.isSameItemSameComponents(marked, round)) made.add(marked);
        }
        return made.isEmpty() ? ItemStack.EMPTY : made.get(random.nextInt(made.size()));
    }
}
