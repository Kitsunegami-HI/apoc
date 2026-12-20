package dev.apoc.raid.gametest;

import dev.apoc.lib.service.CarriedSlots;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.search.SearchMenu;
import dev.apoc.raid.secure.SecureBox;
import dev.apoc.raid.secure.SecureBoxMenu;
import java.util.Collections;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * The rig and the backpack a player wears, in raid's own menus (lib 1.37.0 {@code GearQuery.carrierSlot}; apoc-gear is
 * stood in for): the search screen and the secure box show as many of their slots as there are, right of the inventory;
 * things go into them and out by hand and by dragging; a shift-click out of what is searched, or out of the box, goes as a
 * pickup does: stacks of it topped up first, then the inventory's empty slots, the rig's, the backpack's.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class CarriedSlotsGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String BATCH = "apoc_raid_carried";

    private CarriedSlotsGameTests() {}

    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    /** A bag of one row holding {@code stacks}, all of it {@code player}'s own (so seen without searching), open for them. */
    private static SearchMenu open(ServerPlayer player, ItemStack... stacks) {
        TestSearchable bag = new TestSearchable();
        bag.search().fill(Collections.nCopies(9, ItemStack.EMPTY), 1);
        for (int i = 0; i < stacks.length; i++) bag.search().place(i, stacks[i].copy(), player.getUUID());
        SearchMenu.open(player, bag, Component.literal("bag"));
        return (SearchMenu) player.containerMenu;
    }

    private static int active(AbstractContainerMenu menu, int from, int to) {
        int n = 0;
        for (int i = from; i < to; i++) if (menu.getSlot(i).isActive()) n++;
        return n;
    }

    /** Every slot of the inventory, the hotbar's too, full of stone but {@code but}. */
    private static void fillPockets(ServerPlayer player, int... but) {
        for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        for (int i : but) player.getInventory().setItem(i, ItemStack.EMPTY);
    }

    private static boolean holds(ItemStack stack, Item item, int count) {
        return stack.is(item) && stack.getCount() == count;
    }

    /**
     * As many of the rig's and the backpack's slots are in use as they have, beside the inventory, the same on both sides;
     * with nothing worn none are, and the screen is as wide as before; without apoc-gear the same.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theSearchScreenShowsWhatIsWorn(GameTestHelper h) {
        ServerPlayer bare = player(h);
        try {
            SearchMenu menu = open(bare);
            CarriedSlots carried = menu.carried();
            h.assertTrue(menu.slots.size() == 9 + 36 + GearQuery.MAX_RIG + GearQuery.MAX_BACKPACK, "without apoc-gear the menu has " + menu.slots.size() + " slots");
            h.assertTrue(active(menu, carried.rig, carried.end) == 0 && carried.width == 0 && carried.menuWidth(SearchMenu.WIDTH) == SearchMenu.WIDTH,
                    "without apoc-gear it shows carriers");
        } finally {
            RaidTestPlayers.leave(bare);
        }
        StandInGear stand = StandInGear.install();
        ServerPlayer player = player(h), unclad = player(h);
        try {
            stand.carrying(player, 8, 18);
            SearchMenu menu = open(player);
            CarriedSlots carried = menu.carried();
            h.assertTrue(carried.rig == 9 + 36 && carried.pack == carried.rig + GearQuery.MAX_RIG && carried.end == menu.slots.size(), "the carriers' slots are not after the inventory's");
            h.assertTrue(active(menu, carried.rig, carried.pack) == 8 && active(menu, carried.pack, carried.end) == 18, "slots in use: "
                    + active(menu, carried.rig, carried.pack) + " of the rig's 8, " + active(menu, carried.pack, carried.end) + " of the backpack's 18");
            int x = SearchMenu.WIDTH + CarriedSlots.COLUMN_GAP + 1;
            h.assertTrue(menu.getSlot(carried.rig).x == x && menu.getSlot(carried.rig + 4).x == x && menu.getSlot(carried.rig + 4).y == menu.getSlot(carried.rig).y + 18,
                    "the rig is not four to a row right of the inventory");
            h.assertTrue(menu.getSlot(carried.pack).x == x && menu.getSlot(carried.pack + 9).y == menu.getSlot(carried.pack).y + 18
                    && menu.getSlot(carried.pack).y > menu.getSlot(carried.rig + 4).y + 18, "the backpack is not nine to a row under the rig");
            h.assertTrue(carried.rigLabelY == 0 && carried.packLabelY > 0 && carried.menuWidth(SearchMenu.WIDTH) == x - 1 + 9 * 18, "the column is laid out as "
                    + carried.rigLabelY + ", " + carried.packLabelY + ", " + carried.menuWidth(SearchMenu.WIDTH) + " wide");
            // The client makes the menu from its type alone: the same slots.
            AbstractContainerMenu client = SearchMenu.TYPES.getFirst().get().create(99, player.getInventory());
            h.assertTrue(client.slots.size() == menu.slots.size() && active(client, carried.rig, carried.end) == 26, "the client's menu has "
                    + client.slots.size() + " slots, " + active(client, carried.rig, carried.end) + " of the carriers' in use");
            player.closeContainer();

            stand.carrying(player, 4, 0);
            menu = open(player);
            carried = menu.carried();
            h.assertTrue(active(menu, carried.rig, carried.pack) == 4 && active(menu, carried.pack, carried.end) == 0 && carried.packLabelY == -1
                    && carried.width == 4 * 18, "with a rig of 4 and no backpack the column is " + carried.width + " wide");
            menu = open(unclad);
            h.assertTrue(active(menu, menu.carried().rig, menu.carried().end) == 0 && menu.carried().width == 0, "with nothing worn it shows carriers");
        } finally {
            StandInGear.remove();
            RaidTestPlayers.leave(player);
            RaidTestPlayers.leave(unclad);
        }
        h.succeed();
    }

    /**
     * Shift-click out of what is searched: stacks of it are topped up first, the inventory's, then the rig's, then the
     * backpack's; then the inventory's empty slots, the rig's, the backpack's. In the player's slots it moves nothing.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void shiftClickFillsTheRigThenTheBackpack(GameTestHelper h) {
        StandInGear stand = StandInGear.install();
        ServerPlayer player = player(h);
        try {
            stand.carrying(player, 4, 9);
            fillPockets(player);
            player.getInventory().setItem(20, new ItemStack(Items.ARROW, 60));
            ItemStackHandler rig = stand.inside(player, GearQuery.RIG), pack = stand.inside(player, GearQuery.BACKPACK);
            rig.setStackInSlot(1, new ItemStack(Items.ARROW, 50));
            pack.setStackInSlot(3, new ItemStack(Items.ARROW, 10));
            SearchMenu menu = open(player, new ItemStack(Items.ARROW, 20), new ItemStack(Items.BREAD, 64), new ItemStack(Items.BREAD, 64),
                    new ItemStack(Items.APPLE, 30), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.FLINT, 5));
            menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(player.getInventory().getItem(20), Items.ARROW, 64) && holds(rig.getStackInSlot(1), Items.ARROW, 64)
                    && holds(pack.getStackInSlot(3), Items.ARROW, 12) && menu.getSlot(0).getItem().isEmpty(), "the arrows went "
                    + player.getInventory().getItem(20) + ", " + rig.getStackInSlot(1) + ", " + pack.getStackInSlot(3));
            menu.clicked(1, 0, ClickType.QUICK_MOVE, player);
            menu.clicked(2, 0, ClickType.QUICK_MOVE, player);
            menu.clicked(3, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(rig.getStackInSlot(0), Items.BREAD, 64) && holds(rig.getStackInSlot(2), Items.BREAD, 64) && holds(rig.getStackInSlot(3), Items.APPLE, 30),
                    "the rig holds " + rig.getStackInSlot(0) + ", " + rig.getStackInSlot(2) + ", " + rig.getStackInSlot(3));
            menu.clicked(4, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(pack.getStackInSlot(0).is(Items.IRON_SWORD) && menu.getSlot(4).getItem().isEmpty(), "with the rig full the sword went to " + pack.getStackInSlot(0));
            // An empty slot of the inventory comes before the rig's and the backpack's.
            player.getInventory().setItem(30, ItemStack.EMPTY);
            menu.clicked(5, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(player.getInventory().getItem(30), Items.FLINT, 5), "the flint went to " + player.getInventory().getItem(30) + " not the empty inventory slot");
            // In the player's own slots, shift-click moves nothing.
            ItemStack sword = pack.getStackInSlot(0).copy();
            menu.clicked(menu.carried().pack, 0, ClickType.QUICK_MOVE, player);
            menu.clicked(menu.carried().rig, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(ItemStack.matches(pack.getStackInSlot(0), sword) && holds(rig.getStackInSlot(0), Items.BREAD, 64), "a shift-click in the player's slots moved something");
            for (int i = 0; i < 9; i++) h.assertTrue(menu.getSlot(i).getItem().isEmpty(), "slot " + i + " of the bag took " + menu.getSlot(i).getItem());
        } finally {
            StandInGear.remove();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Taken out of what is searched onto the cursor, a thing goes into the backpack by a click or a drag, and back out of it. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void dragIntoTheBackpack(GameTestHelper h) {
        StandInGear stand = StandInGear.install();
        ServerPlayer player = player(h);
        try {
            stand.carrying(player, 4, 9);
            ItemStackHandler pack = stand.inside(player, GearQuery.BACKPACK), rig = stand.inside(player, GearQuery.RIG);
            SearchMenu menu = open(player, new ItemStack(Items.GOLD_INGOT, 10), new ItemStack(Items.BREAD, 3));
            int first = menu.carried().pack;
            menu.clicked(0, 0, ClickType.PICKUP, player);
            h.assertTrue(holds(menu.getCarried(), Items.GOLD_INGOT, 10), "on the cursor: " + menu.getCarried());
            drag(menu, player, 0, first, first + 1);
            h.assertTrue(holds(pack.getStackInSlot(0), Items.GOLD_INGOT, 5) && holds(pack.getStackInSlot(1), Items.GOLD_INGOT, 5) && menu.getCarried().isEmpty(),
                    "dragged over two backpack slots: " + pack.getStackInSlot(0) + ", " + pack.getStackInSlot(1));
            menu.clicked(1, 0, ClickType.PICKUP, player);
            menu.clicked(menu.carried().rig + 2, 0, ClickType.PICKUP, player);
            h.assertTrue(holds(rig.getStackInSlot(2), Items.BREAD, 3) && menu.getCarried().isEmpty(), "clicked into the rig: " + rig.getStackInSlot(2));
            menu.clicked(first, 0, ClickType.PICKUP, player);
            menu.clicked(9, 0, ClickType.PICKUP, player);
            h.assertTrue(pack.getStackInSlot(0).isEmpty() && holds(player.getInventory().getItem(9), Items.GOLD_INGOT, 5), "taken out of the backpack: "
                    + player.getInventory().getItem(9));
            // Nothing goes back into what is searched, from the backpack either.
            menu.clicked(first + 1, 0, ClickType.PICKUP, player);
            menu.clicked(0, 0, ClickType.PICKUP, player);
            h.assertTrue(menu.getSlot(0).getItem().isEmpty() && holds(menu.getCarried(), Items.GOLD_INGOT, 5), "the bag took gold from the backpack");
            menu.clicked(first + 1, 0, ClickType.PICKUP, player);
            // What holds things goes into neither.
            menu.setCarried(new ItemStack(Items.SHULKER_BOX));
            menu.clicked(first + 2, 0, ClickType.PICKUP, player);
            h.assertTrue(pack.getStackInSlot(2).isEmpty() && menu.getCarried().is(Items.SHULKER_BOX), "a shulker box went into the backpack");
            menu.setCarried(ItemStack.EMPTY);
        } finally {
            StandInGear.remove();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * The secure box shows them too: a shift-click out of the box goes into the inventory, then the rig, then the
     * backpack; one out of the rig or the backpack goes into the box.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theSecureBoxShowsThemToo(GameTestHelper h) {
        StandInGear stand = StandInGear.install();
        ServerPlayer player = player(h);
        try {
            stand.carrying(player, 4, 9);
            ItemStackHandler rig = stand.inside(player, GearQuery.RIG), pack = stand.inside(player, GearQuery.BACKPACK);
            fillPockets(player);
            for (int i = 0; i < 4; i++) rig.setStackInSlot(i, new ItemStack(Items.STONE, 64));
            SecureBox.of(player).setStackInSlot(0, new ItemStack(Items.NETHER_STAR, 3));
            SecureBox.of(player).setStackInSlot(1, new ItemStack(Items.EMERALD, 2));
            SecureBoxMenu.open(player);
            h.assertTrue(player.containerMenu instanceof SecureBoxMenu, "the secure box did not open");
            SecureBoxMenu menu = (SecureBoxMenu) player.containerMenu;
            CarriedSlots carried = menu.carried();
            h.assertTrue(carried.rig == SecureBox.MAX_SLOTS + 36 && active(menu, carried.rig, carried.pack) == 4 && active(menu, carried.pack, carried.end) == 9,
                    "the box shows " + active(menu, carried.rig, carried.pack) + " rig and " + active(menu, carried.pack, carried.end) + " backpack slots");
            menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(SecureBox.of(player).getStackInSlot(0).isEmpty() && holds(pack.getStackInSlot(0), Items.NETHER_STAR, 3), "out of the box, with the rest full: "
                    + pack.getStackInSlot(0));
            rig.setStackInSlot(3, ItemStack.EMPTY);
            menu.clicked(1, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(rig.getStackInSlot(3), Items.EMERALD, 2) && pack.getStackInSlot(1).isEmpty(), "the rig did not come before the backpack: " + rig.getStackInSlot(3));
            menu.clicked(carried.pack, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(SecureBox.of(player).getStackInSlot(0), Items.NETHER_STAR, 3) && pack.getStackInSlot(0).isEmpty(), "out of the backpack into the box: "
                    + SecureBox.of(player).getStackInSlot(0));
            menu.clicked(carried.rig + 3, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(SecureBox.of(player).getStackInSlot(1), Items.EMERALD, 2) && rig.getStackInSlot(3).isEmpty(), "out of the rig into the box: "
                    + SecureBox.of(player).getStackInSlot(1));
        } finally {
            StandInGear.remove();
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Drags what is on the cursor over {@code slots}: with the left button (0) shared out, with the right (1) one each. */
    private static void drag(AbstractContainerMenu menu, ServerPlayer player, int button, int... slots) {
        menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(0, button), ClickType.QUICK_CRAFT, player);
        for (int slot : slots) menu.clicked(slot, AbstractContainerMenu.getQuickcraftMask(1, button), ClickType.QUICK_CRAFT, player);
        menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(2, button), ClickType.QUICK_CRAFT, player);
    }
}
