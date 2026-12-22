package dev.apoc.raid.supply;

import dev.apoc.lib.service.CompanionQuery;
import dev.apoc.lib.service.GunRounds;
import dev.apoc.lib.service.SquadView;
import dev.apoc.raid.Worn;
import dev.apoc.raid.loot.LootByValue;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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

    /** What {@code who} has on them to shoot with, in hand, in the inventory, the rig or the backpack: one for each kind of ammunition. */
    static List<ItemStack> guns(LivingEntity who) {
        List<ItemStack> all = new ArrayList<>(List.of(who.getMainHandItem(), who.getOffhandItem()));
        if (who instanceof Player player) all.addAll(player.getInventory().items);
        else add(all, who.getCapability(Capabilities.ItemHandler.ENTITY));
        add(all, Worn.query().carried(who));
        List<ItemStack> guns = new ArrayList<>(), fed = new ArrayList<>();
        for (ItemStack gun : all) {
            ItemStack round = round(gun);
            if (round.isEmpty() || fed.stream().anyMatch(other -> ItemStack.isSameItemSameComponents(other, round))) continue;
            guns.add(gun);
            fed.add(round);
            if (guns.size() == GUNS) break;
        }
        return guns;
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
     * Ammunition for {@code gun} worth {@code share}: some of it special, {@code magazines} full ones first if it takes them, with
     * special rounds in them as long as there are enough, and the rest loose.
     */
    static List<ItemStack> buy(ItemStack gun, double share, int magazines, SupplyKit.Ammo of, RandomSource random) {
        ItemStack round = round(gun), special = special(round, of.rounds(), random), magazine = LootByValue.magazine(gun, round);
        double each = LootByValue.worth(round), eachSpecial = LootByValue.worth(special);
        double forSpecial = special.isEmpty() ? 0 : share * of.special(), rest = share - forSpecial;
        List<ItemStack> all = new ArrayList<>();
        if (!magazine.isEmpty()) {
            int holds = LootByValue.holds(magazine);
            // Never for less than what is in it.
            double full = Math.max(LootByValue.worth(magazine), holds * each), shell = full - holds * each;
            for (int i = 0; i < magazines; i++) {
                if (forSpecial >= holds * eachSpecial && holds * eachSpecial > 0 && rest >= shell) {
                    all.add(LootByValue.magazine(gun, special));
                    forSpecial -= holds * eachSpecial;
                    rest -= shell;
                } else if (rest >= full) {
                    all.add(magazine.copy());
                    rest -= full;
                } else {
                    break;
                }
            }
        }
        if (forSpecial > 0) all.addAll(SupplyKit.split(special, (int) Math.round(forSpecial / eachSpecial)));
        all.addAll(SupplyKit.split(round, (int) Math.round(rest / each)));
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
