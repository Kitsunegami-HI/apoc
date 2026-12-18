package dev.apoc.companion.gametest;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.CompanionMenu;
import dev.apoc.companion.brain.WeaponClass;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.GearSync;
import dev.apoc.mobs.bandit.gun.Firearm;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Her pack in her equipment screen ({@link CompanionMenu}): the slots of the rig and the backpack she wears, which her
 * owner fills and empties by hand and by shift-click; what goes in is what she carries ({@link Carried}) and reloads
 * from; her backpack taken off her takes what is in it along; while he has her screen open his client is sent what is in
 * them.
 */
@GameTestHolder(ApocCompanion.MODID)
@PrefixGameTestTemplate(false)
public final class PackGameTests {
    private static final String EMPTY = "gametest/empty";

    private PackGameTests() {}

    private static ServerPlayer player(GameTestHelper h) {
        return Squaddies.player(h, 1.5, 1.5, 0);
    }

    private static void leave(ServerPlayer player) {
        player.closeContainer();
        Squaddies.leave(player);
    }

    /** Hers, with a crossbow (empty) in hand and an eight-slot rig and a nine-slot daypack on, all empty. */
    private static CompanionEntity her(GameTestHelper h, ServerPlayer owner) {
        CompanionEntity her = h.spawn(ApocCompanion.COMPANION.get(), new Vec3(2.5, 1, 2.5));
        her.setOwnerUUID(owner.getUUID());
        her.setItemSlot(EquipmentSlot.MAINHAND, TestWeapons.of(WeaponClass.RIFLE));
        Gear.of(her).set(GearSlot.RIG, ApocGear.D3CRM_RIG.toStack());
        Gear.of(her).set(GearSlot.BACKPACK, ApocGear.DAYPACK.toStack());
        return her;
    }

    /** As using her opens it (see {@code CompanionGameTests.open}). */
    private static CompanionMenu open(ServerPlayer player, CompanionEntity her) {
        CompanionMenu menu = new CompanionMenu(1, player.getInventory(), her);
        player.containerMenu = menu;
        return menu;
    }

    private static int active(CompanionMenu menu, int from, int to) {
        int n = 0;
        for (int i = from; i < to; i++) if (menu.getSlot(i).isActive()) n++;
        return n;
    }

    /**
     * Her rig's and backpack's slots are there as many as each has; rounds shift-clicked from his inventory go into her rig,
     * what overflows it into her backpack; a stack put down by hand goes where it is put; shift-clicked back, it is his
     * again. She carries what is in them, and her crossbow loads from the rounds put there.
     */
    @GameTest(template = EMPTY)
    public static void herPackFillsAndEmptiesThroughHerScreen(GameTestHelper h) {
        ServerPlayer owner = player(h);
        CompanionEntity her = her(h, owner);
        try {
            CompanionMenu menu = open(owner, her);
            h.assertTrue(active(menu, CompanionMenu.RIG, CompanionMenu.PACK) == 8 && active(menu, CompanionMenu.PACK, CompanionMenu.HER) == 9,
                    "her pack's slots in use: rig " + active(menu, CompanionMenu.RIG, CompanionMenu.PACK) + ", backpack " + active(menu, CompanionMenu.PACK, CompanionMenu.HER));
            // Rounds, shift-clicked from his inventory: into her rig.
            owner.getInventory().setItem(9, new ItemStack(Items.ARROW, 32));
            menu.quickMoveStack(owner, CompanionMenu.HER);
            CarrierInventory rig = Gear.of(her).carrier(Carrier.Kind.RIG), pack = Gear.of(her).carrier(Carrier.Kind.BACKPACK);
            h.assertTrue(rig.getStackInSlot(0).is(Items.ARROW) && rig.getStackInSlot(0).getCount() == 32, "the arrows are not in her rig: " + rig.getStackInSlot(0));
            h.assertTrue(owner.getInventory().countItem(Items.ARROW) == 0, "the arrows are still his");
            // Nine stacks of bread: seven fill her rig's other pockets, two go into her backpack.
            for (int i = 0; i < 9; i++) owner.getInventory().setItem(10 + i, new ItemStack(Items.BREAD, 64));
            for (int i = 0; i < 9; i++) menu.quickMoveStack(owner, CompanionMenu.HER + 1 + i);
            int inRig = 0, inPack = 0;
            for (int i = 0; i < rig.getSlots(); i++) if (rig.getStackInSlot(i).is(Items.BREAD)) inRig++;
            for (int i = 0; i < pack.getSlots(); i++) if (pack.getStackInSlot(i).is(Items.BREAD)) inPack++;
            h.assertTrue(inRig == 7 && inPack == 2, "bread in her rig " + inRig + ", in her backpack " + inPack);
            // By hand: picked up, put down in her backpack's last slot.
            owner.getInventory().setItem(20, new ItemStack(Items.ARROW, 5));
            menu.clicked(CompanionMenu.HER + 11, 0, ClickType.PICKUP, owner);
            menu.clicked(CompanionMenu.PACK + 8, 0, ClickType.PICKUP, owner);
            h.assertTrue(pack.getStackInSlot(8).is(Items.ARROW) && pack.getStackInSlot(8).getCount() == 5 && menu.getCarried().isEmpty(),
                    "put by hand, the arrows are not in her backpack's last slot: " + pack.getStackInSlot(8));
            h.assertTrue(Carried.count(her, new ItemStack(Items.ARROW)) == 37, "she carries " + Carried.count(her, new ItemStack(Items.ARROW)) + " arrows, not 37");
            // Shift-clicked back out of her backpack.
            menu.quickMoveStack(owner, CompanionMenu.PACK + 8);
            h.assertTrue(pack.getStackInSlot(8).isEmpty() && owner.getInventory().countItem(Items.ARROW) == 5, "the arrows did not come back to him");
            menu.quickMoveStack(owner, CompanionMenu.PACK);
            h.assertTrue(pack.getStackInSlot(0).isEmpty() && owner.getInventory().countItem(Items.BREAD) == 64, "the bread did not come back to him");
            // What she carries is what her gun loads from.
            Firearm gun = her.firearm();
            h.assertTrue(gun != null && !gun.loaded(her) && gun.hasRounds(her, Carried.of(her)), "her crossbow has no rounds to load");
            int went = gun.load(her, Carried.of(her));
            Carried.flush(her);
            h.assertTrue(went == 1 && CrossbowItem.isCharged(her.getMainHandItem()), "her crossbow did not load from her rig: " + went);
            h.assertTrue(rig.getStackInSlot(0).getCount() == 31 && Carried.count(her, new ItemStack(Items.ARROW)) == 31,
                    "loading did not take the round from her rig: " + rig.getStackInSlot(0));
            h.assertTrue(menu.getSlot(CompanionMenu.RIG).getItem().getCount() == 31, "her screen does not show what is left in her rig");
            h.succeed();
        } finally {
            leave(owner);
        }
    }

    /**
     * Her backpack taken off her in her screen takes what is in it along, and puts it back on with it; rounds put in her
     * pack with neither on go into her empty hand at most, and nowhere with her hand full.
     */
    @GameTest(template = EMPTY)
    public static void herBackpackTakesWhatIsInItAlong(GameTestHelper h) {
        ServerPlayer owner = player(h);
        CompanionEntity her = her(h, owner);
        try {
            CompanionMenu menu = open(owner, her);
            owner.getInventory().setItem(9, new ItemStack(Items.ARROW, 20));
            menu.clicked(CompanionMenu.HER, 0, ClickType.PICKUP, owner);
            menu.clicked(CompanionMenu.PACK + 3, 0, ClickType.PICKUP, owner);
            int backpack = CompanionMenu.GEAR + GearSlot.BACKPACK.ordinal();
            menu.clicked(backpack, 0, ClickType.PICKUP, owner);
            ItemStack taken = menu.getCarried();
            h.assertTrue(taken.is(ApocGear.DAYPACK.get()) && Gear.of(her).get(GearSlot.BACKPACK).isEmpty(), "her backpack did not come off: " + taken);
            ItemStack inside = CarrierInventory.contents(taken).copyOne();
            h.assertTrue(CarrierInventory.contents(taken).nonEmptyItems().iterator().hasNext()
                    && CarrierInventory.contents(taken).nonEmptyItems().iterator().next().getCount() == 20, "the backpack taken off is empty: " + inside);
            h.assertTrue(Carried.count(her, new ItemStack(Items.ARROW)) == 0, "she still carries the arrows without her backpack");
            h.assertTrue(active(menu, CompanionMenu.PACK, CompanionMenu.HER) == 0, "her backpack's slots are in use with none on");
            // Shift-click does not put a full backpack into his inventory (apoc-gear's rule: worn, or on the ground).
            menu.clicked(backpack, 0, ClickType.PICKUP, owner);
            h.assertTrue(menu.getCarried().isEmpty() && Carried.count(her, new ItemStack(Items.ARROW)) == 20, "put back on, the backpack does not have the arrows");
            menu.quickMoveStack(owner, backpack);
            h.assertTrue(Gear.of(her).get(GearSlot.BACKPACK).is(ApocGear.DAYPACK.get()), "shift-click put her full backpack into his inventory");
            h.succeed();
        } finally {
            leave(owner);
        }
    }

    /**
     * What is in her pack goes to her owner's client while he has her screen open (apoc-gear sends it to whoever has a
     * menu on someone's rig or backpack), and to no one else: not to him once it is closed, not to anyone without it.
     */
    @GameTest(template = EMPTY)
    public static void onlyHerOwnerWithHerScreenOpenSeesInside(GameTestHelper h) {
        ServerPlayer owner = player(h), other = player(h);
        CompanionEntity her = her(h, owner);
        try {
            h.assertFalse(GearSync.looksInside(owner, her), "he sees inside her pack with her screen shut");
            CompanionMenu menu = open(owner, her);
            h.assertTrue(GearSync.looksInside(owner, her), "with her screen open, he is not sent what is in her pack");
            h.assertFalse(GearSync.looksInside(other, her), "another is sent what is in her pack");
            h.assertFalse(menu.stillValid(other), "her screen is good for another than her owner");
            owner.closeContainer();
            h.assertFalse(GearSync.looksInside(owner, her), "her screen shut, he is still sent what is in her pack");
            h.succeed();
        } finally {
            leave(owner);
            leave(other);
        }
    }
}
