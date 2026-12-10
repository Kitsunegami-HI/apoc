package dev.apoc.raid.gametest;

import dev.apoc.raid.ApocRaid;
import dev.apoc.raid.RaidConfig;
import dev.apoc.raid.corpse.CorpseEntity;
import dev.apoc.raid.corpse.Corpses;
import dev.apoc.raid.secure.SecureBox;
import dev.apoc.raid.secure.SecureBoxMenu;
import dev.apoc.raid.sortie.Intel;
import dev.apoc.raid.sortie.Sortie;
import dev.apoc.raid.sortie.SortieSummary;
import dev.apoc.raid.sortie.Sorties;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The secure box (#157): what is in it stays with the player through death, logging out and changing dimension, all of it
 * and only once; things go in and out at any time; nothing that holds things goes in.
 */
@GameTestHolder(ApocRaid.MODID)
@PrefixGameTestTemplate(false)
public final class SecureBoxGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String BATCH = "apoc_raid_secure_box";
    /** The menu's slots after the box's: the inventory's three rows, then the hotbar. */
    private static final int INVENTORY = SecureBox.MAX_SLOTS;
    private static final int HOTBAR = INVENTORY + 27;

    private SecureBoxGameTests() {}

    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer player = RaidTestPlayers.at(h, 1.5, 1, 1.5);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static ItemStack inBox(ServerPlayer player, int slot) {
        return SecureBox.of(player).getStackInSlot(slot);
    }

    private static void put(ServerPlayer player, int slot, Item item, int count) {
        SecureBox.of(player).setStackInSlot(slot, new ItemStack(item, count));
    }

    private static boolean holds(ItemStack stack, Item item, int count) {
        return stack.is(item) && stack.getCount() == count;
    }

    /** Opens the box as the button does, and returns its menu. */
    private static SecureBoxMenu open(GameTestHelper h, ServerPlayer player) {
        SecureBoxMenu.open(player);
        h.assertTrue(player.containerMenu instanceof SecureBoxMenu, "the secure box did not open");
        return (SecureBoxMenu) player.containerMenu;
    }

    /** How many of {@code item} lie on the ground about the test. */
    private static int dropped(GameTestHelper h, Item item) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, h.getBounds().inflate(4), e -> e.getItem().is(item)).stream()
                .mapToInt(e -> e.getItem().getCount()).sum();
    }

    private static ServerPlayer respawn(ServerPlayer dead) {
        return dead.server.getPlayerList().respawn(dead, false, Entity.RemovalReason.KILLED);
    }

    /** Dying on a sortie: the inventory goes into the corpse, the box stays with the player, and so each time they die. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void deathLeavesTheBoxAlone(GameTestHelper h) {
        ServerPlayer first = player(h);
        ServerPlayer second = first, third = first;
        try {
            Sorties.start(first, first.blockPosition());
            put(first, 0, Items.NETHER_STAR, 3);
            put(first, 3, Items.TRIPWIRE_HOOK, 1);
            first.getInventory().setItem(0, new ItemStack(Items.STONE, 5));
            // Dying with it open, two of the stars on the cursor: those are no longer in the box.
            SecureBoxMenu menu = open(h, first);
            menu.clicked(0, 1, ClickType.PICKUP, first);
            h.assertTrue(holds(menu.getCarried(), Items.NETHER_STAR, 2) && holds(inBox(first, 0), Items.NETHER_STAR, 1), "half the stars on the cursor");
            first.kill();
            h.assertFalse(menu.stillValid(first), "the dead may go on using their box");
            List<? extends CorpseEntity> corpses = h.getLevel().getEntities(Corpses.TYPE.get(), c -> c.owner().equals(Optional.of(first.getUUID())));
            h.assertTrue(corpses.size() == 1, "corpses: " + corpses);
            List<ItemStack> corpse = Corpses.items(corpses.getFirst());
            h.assertTrue(corpse.size() == 1 && holds(corpse.getFirst(), Items.STONE, 5), "the corpse took " + corpse);

            second = respawn(first);
            h.assertTrue(holds(inBox(second, 0), Items.NETHER_STAR, 1) && holds(inBox(second, 3), Items.TRIPWIRE_HOOK, 1), "the box came back with "
                    + inBox(second, 0) + ", " + inBox(second, 3));
            h.assertTrue(second.getInventory().isEmpty(), "the inventory came back too");
            h.assertTrue(first.containerMenu == first.inventoryMenu, "the dead player's menu is still open");
            h.assertTrue(dropped(h, Items.NETHER_STAR) == 2 && dropped(h, Items.TRIPWIRE_HOOK) == 0, "dropped "
                    + dropped(h, Items.NETHER_STAR) + " stars, " + dropped(h, Items.TRIPWIRE_HOOK) + " hooks");

            // With keepInventory there is no corpse, and the box is no different.
            GameRules.BooleanValue keep = h.getLevel().getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
            boolean was = keep.get();
            try {
                keep.set(true, null);
                second.kill();
                third = respawn(second);
            } finally {
                keep.set(was, null);
            }
            h.assertTrue(holds(inBox(third, 0), Items.NETHER_STAR, 1) && holds(inBox(third, 3), Items.TRIPWIRE_HOOK, 1), "the box after the second death: "
                    + inBox(third, 0) + ", " + inBox(third, 3));
        } finally {
            for (ServerPlayer p : List.of(first, second, third)) RaidTestPlayers.leave(p);
        }
        h.succeed();
    }

    /** A lost connection, alive with the box open and then lying dead: the box is as it was, and nothing is there twice. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void loggingOutLeavesTheBoxAlone(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            put(player, 1, Items.NETHER_STAR, 3);
            player.getInventory().setItem(0, new ItemStack(Items.STONE, 5));
            SecureBoxMenu menu = open(h, player);
            menu.clicked(1, 1, ClickType.PICKUP, player);
            h.assertTrue(holds(menu.getCarried(), Items.NETHER_STAR, 2), "half the stars on the cursor: " + menu.getCarried());
            ServerPlayer before = player;
            player = RaidTestPlayers.relog(player);
            h.assertTrue(player != before && holds(inBox(player, 1), Items.NETHER_STAR, 1), "logged in again with " + inBox(player, 1));
            h.assertTrue(holds(player.getInventory().getItem(0), Items.STONE, 5), "the inventory: " + player.getInventory().getItem(0));
            h.assertTrue(player.getInventory().countItem(Items.NETHER_STAR) == 0 && dropped(h, Items.NETHER_STAR) == 2,
                    "what was on the cursor is dropped, as from any menu");

            player.kill();
            player = RaidTestPlayers.relog(player);
            h.assertTrue(player.isDeadOrDying() && holds(inBox(player, 1), Items.NETHER_STAR, 1), "logged in dead with " + inBox(player, 1));
            player = respawn(player);
            h.assertTrue(holds(inBox(player, 1), Items.NETHER_STAR, 1), "then respawned with " + inBox(player, 1));
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Into another dimension and back with the box open, and home from the End, which makes a new player of them. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void changingDimensionLeavesTheBoxAlone(GameTestHelper h) {
        ServerPlayer player = player(h);
        ServerPlayer back = player;
        try {
            put(player, 2, Items.NETHER_STAR, 3);
            open(h, player);
            player.teleportTo(player.server.getLevel(Level.NETHER), 0.5, 100, 0.5, 0, 0);
            h.assertTrue(player.level().dimension() == Level.NETHER && holds(inBox(player, 2), Items.NETHER_STAR, 3), "in the nether: " + inBox(player, 2));
            Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
            player.teleportTo(h.getLevel(), at.x, at.y, at.z, 0, 0);
            h.assertTrue(holds(inBox(player, 2), Items.NETHER_STAR, 3), "back: " + inBox(player, 2));
            open(h, player);
            back = player.server.getPlayerList().respawn(player, true, Entity.RemovalReason.CHANGED_DIMENSION);
            h.assertTrue(back != player && holds(inBox(back, 2), Items.NETHER_STAR, 3), "home from the End: " + inBox(back, 2));
            h.assertTrue(player.containerMenu == player.inventoryMenu, "the player who went through has a menu open still");
            h.assertTrue(back.getInventory().countItem(Items.NETHER_STAR) == 0 && dropped(h, Items.NETHER_STAR) == 0, "there are stars outside the box");
        } finally {
            RaidTestPlayers.leave(player);
            RaidTestPlayers.leave(back);
        }
        h.succeed();
    }

    /** Things go in and out by hand and by shift-click, on a sortie as off one; what was on the cursor goes back first. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void thingsGoInAndOutAtAnyTime(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            for (boolean out : new boolean[] {false, true}) {
                if (out) Sorties.start(player, player.blockPosition());
                h.assertTrue(Sorties.current(player).active() == out, "on a sortie: " + !out);
                player.getInventory().clearContent();
                player.getInventory().setItem(0, new ItemStack(Items.TRIPWIRE_HOOK, 1));
                player.inventoryMenu.setCarried(new ItemStack(Items.STONE, 7));
                SecureBoxMenu menu = open(h, player);
                h.assertTrue(player.inventoryMenu.getCarried().isEmpty() && player.getInventory().countItem(Items.STONE) == 7, "what was on the cursor is gone");
                menu.clicked(HOTBAR, 0, ClickType.PICKUP, player);
                menu.clicked(2, 0, ClickType.PICKUP, player);
                h.assertTrue(menu.getCarried().isEmpty() && holds(inBox(player, 2), Items.TRIPWIRE_HOOK, 1), "put in by hand: " + inBox(player, 2));
                menu.clicked(2, 0, ClickType.QUICK_MOVE, player);
                h.assertTrue(inBox(player, 2).isEmpty() && player.getInventory().countItem(Items.TRIPWIRE_HOOK) == 1, "taken out by shift-click");
                int stone = player.getInventory().findSlotMatchingItem(new ItemStack(Items.STONE));
                menu.clicked(stone < 9 ? HOTBAR + stone : INVENTORY + stone - 9, 0, ClickType.QUICK_MOVE, player);
                h.assertTrue(holds(inBox(player, 0), Items.STONE, 7) && player.getInventory().countItem(Items.STONE) == 0, "put in by shift-click");
                menu.clicked(0, 0, ClickType.PICKUP, player);
                menu.clicked(INVENTORY, 0, ClickType.PICKUP, player);
                h.assertTrue(inBox(player, 0).isEmpty() && holds(player.getInventory().getItem(9), Items.STONE, 7), "taken out by hand");
                player.closeContainer();
            }
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** What holds things goes in by no way there is: not by hand, shift-click, number key or drag. A plain chest does. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void nothingThatHoldsThingsGoesIn(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            ItemStack filled = new ItemStack(Items.CHEST);
            filled.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(NonNullList.of(ItemStack.EMPTY, new ItemStack(Items.STONE))));
            for (ItemStack bag : List.of(new ItemStack(Items.SHULKER_BOX), new ItemStack(Items.RED_SHULKER_BOX), new ItemStack(Items.BUNDLE), filled)) {
                player.getInventory().clearContent();
                player.getInventory().setItem(0, bag.copy());
                SecureBoxMenu menu = open(h, player);
                menu.clicked(HOTBAR, 0, ClickType.QUICK_MOVE, player);
                menu.clicked(0, 0, ClickType.SWAP, player);
                h.assertTrue(boxEmpty(player), bag + " went in by shift-click or number key");
                int at = player.getInventory().findSlotMatchingItem(bag);
                menu.clicked(at < 9 ? HOTBAR + at : INVENTORY + at - 9, 0, ClickType.PICKUP, player);
                h.assertTrue(ItemStack.matches(menu.getCarried(), bag), "on the cursor: " + menu.getCarried());
                menu.clicked(0, 0, ClickType.PICKUP, player);
                menu.clicked(0, 1, ClickType.PICKUP, player);
                drag(menu, player, 0, 0, 1);
                h.assertTrue(boxEmpty(player) && ItemStack.matches(menu.getCarried(), bag), bag + " went in by hand or drag");
                player.closeContainer();
            }
            player.getInventory().clearContent();
            player.getInventory().setItem(0, new ItemStack(Items.CHEST, 2));
            open(h, player).clicked(HOTBAR, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(inBox(player, 0), Items.CHEST, 2), "a plain chest did not go in");
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** With fewer slots configured, the others keep what they hold but nothing goes in or out of them; with none, no box opens. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theConfigSaysHowManySlots(GameTestHelper h) {
        ServerPlayer player = player(h);
        int was = RaidConfig.SECURE_SLOTS.get();
        try {
            h.assertTrue(RaidConfig.secureSlots() == 4, "four slots by default, not " + RaidConfig.secureSlots());
            put(player, 3, Items.NETHER_STAR, 3);
            RaidConfig.SECURE_SLOTS.set(2);
            player.getInventory().setItem(0, new ItemStack(Items.NETHER_STAR, 1));
            SecureBoxMenu menu = open(h, player);
            h.assertTrue(menu.slots.get(1).isActive() && !menu.slots.get(2).isActive(), "two slots in use");
            menu.clicked(3, 0, ClickType.PICKUP, player);
            menu.clicked(3, 0, ClickType.QUICK_MOVE, player);
            menu.clicked(3, 0, ClickType.SWAP, player);
            menu.clicked(HOTBAR, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(inBox(player, 0), Items.NETHER_STAR, 1) && holds(inBox(player, 3), Items.NETHER_STAR, 3), "the slot out of use holds "
                    + inBox(player, 3) + ", the first " + inBox(player, 0));
            menu.clicked(0, 0, ClickType.PICKUP, player);
            menu.clicked(3, 0, ClickType.PICKUP, player);
            menu.clicked(0, 0, ClickType.PICKUP_ALL, player);
            h.assertTrue(holds(menu.getCarried(), Items.NETHER_STAR, 1) && holds(inBox(player, 3), Items.NETHER_STAR, 3), "on the cursor: " + menu.getCarried());

            RaidConfig.SECURE_SLOTS.set(0);
            h.assertFalse(menu.stillValid(player), "the box stays open with no slots");
            player.closeContainer();
            SecureBoxMenu.open(player);
            h.assertTrue(player.containerMenu == player.inventoryMenu, "a box opened with no slots");
            RaidConfig.SECURE_SLOTS.set(4);
            open(h, player).clicked(3, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(player.getInventory().countItem(Items.NETHER_STAR) == 4, "given back: " + player.getInventory().countItem(Items.NETHER_STAR));
        } finally {
            RaidConfig.SECURE_SLOTS.set(was);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Another mod can refuse opening it, as any action of raid's (apoc-medical does for the downed). */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void openingItCanBeRefused(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            SortieTestHooks.refuse = SecureBoxMenu.OPEN;
            SecureBoxMenu.open(player);
            h.assertTrue(player.containerMenu == player.inventoryMenu, "it opened though refused");
            SortieTestHooks.refuse = null;
            open(h, player);
        } finally {
            SortieTestHooks.refuse = null;
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Intel in the box is settled on extracting, as in the inventory: this sortie's, and what outlasted one that ended in
     * death. Giving the sortie up voids it there too.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void extractingSettlesTheIntelInTheBox(GameTestHelper h) {
        ServerPlayer dead = player(h);
        ServerPlayer player = dead;
        try {
            Sorties.start(dead, dead.blockPosition());
            put(dead, 1, Intel.FIELD_NOTES.get(), 2);
            dead.closeContainer();
            h.assertTrue(Intel.stampedWith(inBox(dead, 1), Sorties.current(dead).id()), "intel in the box is not stamped");
            dead.kill();
            player = respawn(dead);

            Sortie sortie = Sorties.start(player, player.blockPosition());
            put(player, 0, Intel.FIELD_NOTES.get(), 1);
            put(player, 2, Items.NETHER_STAR, 3);
            player.closeContainer();
            int xp = player.totalExperience;
            SortieSummary summary = Sorties.extract(player, Sorties.BY_COMMAND).orElseThrow();
            h.assertTrue(summary.sortie().equals(sortie.id()) && summary.intel().stacks().size() == 1 && holds(summary.intel().stacks().getFirst(),
                    Intel.FIELD_NOTES.get(), 3), "settled " + summary.intel());
            h.assertTrue(player.totalExperience - xp == 90, "three field notes gave " + (player.totalExperience - xp) + " experience, not 3 x 30");
            h.assertTrue(inBox(player, 0).isEmpty() && inBox(player, 1).isEmpty() && holds(inBox(player, 2), Items.NETHER_STAR, 3), "left in the box: "
                    + inBox(player, 0) + ", " + inBox(player, 1) + ", " + inBox(player, 2));

            Sorties.start(player, player.blockPosition());
            put(player, 0, Intel.FIELD_NOTES.get(), 1);
            player.closeContainer();
            summary = Sorties.abandon(player).orElseThrow();
            h.assertTrue(summary.intel().stacks().size() == 1 && Intel.stamp(inBox(player, 0)).map(Intel.Stamp::voided).orElse(false),
                    "giving up voided " + summary.intel() + ", in the box: " + inBox(player, 0).getComponents());
            Sorties.start(player, player.blockPosition());
            player.closeContainer();
            summary = Sorties.extract(player, Sorties.BY_COMMAND).orElseThrow();
            h.assertTrue(summary.intel().stacks().isEmpty() && holds(inBox(player, 0), Intel.FIELD_NOTES.get(), 1), "void intel was settled");
        } finally {
            RaidTestPlayers.leave(dead);
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    /** Thousands of clicks of every kind, anywhere, bundles among the things: after each, all there was is there, once. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void noClicksLoseOrCopyAnything(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            put(player, 0, Items.NETHER_STAR, 10);
            put(player, 1, Items.STONE, 60);
            put(player, SecureBox.MAX_SLOTS - 1, Items.STONE, 20);
            List<ItemStack> kit = List.of(new ItemStack(Items.STONE, 64), new ItemStack(Items.STONE, 30), new ItemStack(Items.TRIPWIRE_HOOK, 5),
                    new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.BUNDLE), new ItemStack(Items.SHULKER_BOX),
                    new ItemStack(Items.ENDER_PEARL, 16));
            for (int i = 0; i < kit.size(); i++) player.getInventory().setItem(i * 4, kit.get(i).copy());
            SecureBoxMenu menu = open(h, player);
            Map<String, Integer> all = everything(player);
            RandomSource random = RandomSource.create(157);
            for (int n = 0; n < 5000; n++) {
                int slot = random.nextInt(menu.slots.size());
                // More often than chance would have it, the box's own.
                if (random.nextInt(3) == 0) slot = random.nextInt(SecureBox.MAX_SLOTS);
                String did;
                switch (random.nextInt(6)) {
                    case 0, 1 -> {
                        int button = random.nextInt(2);
                        menu.clicked(slot, button, ClickType.PICKUP, player);
                        did = "button " + button;
                    }
                    case 2 -> {
                        menu.clicked(slot, 0, ClickType.QUICK_MOVE, player);
                        did = "shift-click";
                    }
                    case 3 -> {
                        int key = random.nextInt(10);
                        menu.clicked(slot, key == 9 ? 40 : key, ClickType.SWAP, player);
                        did = "key " + key;
                    }
                    case 4 -> {
                        menu.clicked(slot, 0, ClickType.PICKUP_ALL, player);
                        did = "double click";
                    }
                    default -> {
                        drag(menu, player, random.nextInt(2), slot, random.nextInt(menu.slots.size()), random.nextInt(SecureBox.MAX_SLOTS));
                        did = "drag";
                    }
                }
                Map<String, Integer> now = everything(player);
                h.assertTrue(now.equals(all), "click " + n + " (" + did + " on " + slot + ") made of " + all + ": " + now);
                for (int i = 0; i < SecureBox.MAX_SLOTS; i++) h.assertFalse(SecureBox.holdsThings(inBox(player, i)), "click " + n + " put in " + inBox(player, i));
                h.assertTrue(holds(inBox(player, SecureBox.MAX_SLOTS - 1), Items.STONE, 20), "click " + n + " reached a slot out of use");
            }
            player.closeContainer();
            h.assertTrue(everything(player).equals(all), "closing it made of " + all + ": " + everything(player));
        } finally {
            RaidTestPlayers.leave(player);
        }
        h.succeed();
    }

    private static boolean boxEmpty(ServerPlayer player) {
        for (int i = 0; i < SecureBox.MAX_SLOTS; i++) if (!inBox(player, i).isEmpty()) return false;
        return true;
    }

    /** Drags what is on the cursor over {@code slots}: with the left button (0) shared out, with the right (1) one each. */
    private static void drag(AbstractContainerMenu menu, ServerPlayer player, int button, int... slots) {
        menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(0, button), ClickType.QUICK_CRAFT, player);
        for (int slot : slots) menu.clicked(slot, AbstractContainerMenu.getQuickcraftMask(1, button), ClickType.QUICK_CRAFT, player);
        menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(2, button), ClickType.QUICK_CRAFT, player);
    }

    /** How many of each item the player has: in the box, the inventory and on the cursor, in bundles there too. */
    private static Map<String, Integer> everything(ServerPlayer player) {
        Map<String, Integer> all = new TreeMap<>();
        for (int i = 0; i < SecureBox.MAX_SLOTS; i++) count(all, inBox(player, i));
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) count(all, player.getInventory().getItem(i));
        count(all, player.containerMenu.getCarried());
        return all;
    }

    private static void count(Map<String, Integer> all, ItemStack stack) {
        if (stack.isEmpty()) return;
        all.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath(), stack.getCount(), Integer::sum);
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) bundle.items().forEach(s -> count(all, s));
    }
}
