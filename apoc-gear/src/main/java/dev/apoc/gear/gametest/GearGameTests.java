package dev.apoc.gear.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.FilterItem;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearConfig;
import dev.apoc.gear.GearSlot;
import dev.apoc.gear.Locks;
import dev.apoc.gear.Pattern;
import dev.apoc.gear.Wearing;
import dev.apoc.gear.ground.GroundBackpackEntity;
import dev.apoc.gear.ground.GroundBackpackMenu;
import dev.apoc.gear.ground.GroundBackpacks;
import dev.apoc.gear.loadout.CarrierDump;
import dev.apoc.gear.loadout.LoadoutMenu;
import dev.apoc.gear.loadout.LoadoutPackets;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.StackCopySlot;

/**
 * apoc-gear (decision 80): locked rows take nothing and give up what gets in; a rig holds its own and carries it where
 * it goes; a full one is only worn; the rig is to hand as the player's item handler, the backpack not; death drops what
 * is worn; the inventory screen's shift-clicks and sorting.
 */
@GameTestHolder(ApocGear.MODID)
@PrefixGameTestTemplate(false)
public final class GearGameTests {
    private static final String EMPTY = "gametest/empty";
    private static final String BATCH = "apoc_gear";

    private GearGameTests() {}

    private static ServerPlayer player(GameTestHelper h) {
        UUID id = UUID.randomUUID();
        MinecraftServer server = h.getLevel().getServer();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "gt-" + id.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        Vec3 at = h.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.moveTo(at.x, at.y, at.z, 0, 0);
        player.setGameMode(GameType.SURVIVAL);
        return player;
    }

    private static void leave(ServerPlayer player) {
        player.closeContainer();
        if (player.server.getPlayerList().getPlayer(player.getUUID()) == player) player.server.getPlayerList().remove(player);
    }

    /** Runs {@code test} with {@code rows} rows open, and puts the config back. */
    private static void withRows(int rows, Runnable test) {
        int was = GearConfig.openRows(rows);
        try {
            test.run();
        } finally {
            GearConfig.openRows(was);
        }
    }

    private static ItemStack rig() {
        return ApocGear.D3CRM_RIG.toStack();
    }

    /** A backpack of {@code slots}: there is none of our own yet, so a rig made one. */
    private static ItemStack backpack(int slots) {
        ItemStack stack = ApocGear.TYPE56_RIG.toStack();
        stack.set(ApocGear.CARRIER.get(), new Carrier(Carrier.Kind.BACKPACK, slots));
        return stack;
    }

    private static ItemStack full(ItemStack carrier, Item inside) {
        carrier.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(inside, 3))));
        return carrier;
    }

    private static int count(Inventory inventory, Item item) {
        return inventory.countItem(item);
    }

    private static List<ItemStack> dropped(GameTestHelper h, ServerPlayer near, java.util.function.Predicate<ItemStack> which) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(near.blockPosition()).inflate(2), e -> which.test(e.getItem()))
                .stream().map(ItemEntity::getItem).toList();
    }

    private static int droppedCount(GameTestHelper h, ServerPlayer near, Item item) {
        return dropped(h, near, s -> s.is(item)).stream().mapToInt(ItemStack::getCount).sum();
    }

    // --- locked rows

    /** With one row open, what is picked up fills the hotbar and that row, and stops: the rest is locked. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void lockedRowsTakeNothing(GameTestHelper h) {
        withRows(1, () -> {
            ServerPlayer player = player(h);
            try {
                for (int i = 0; i < 30; i++) player.getInventory().add(new ItemStack(Items.STONE, 64));
                h.assertTrue(count(player.getInventory(), Items.STONE) == 18 * 64, "it took " + count(player.getInventory(), Items.STONE));
                for (int i = 18; i < 36; i++) h.assertTrue(player.getInventory().getItem(i).isEmpty(), "locked slot " + i + " took " + player.getInventory().getItem(i));
                Slot locked = new Slot(player.getInventory(), 20, 0, 0), open = new Slot(player.getInventory(), 12, 0, 0);
                h.assertTrue(!locked.isActive() && !locked.mayPlace(new ItemStack(Items.DIRT)), "a locked slot is in use");
                h.assertTrue(open.isActive() && open.mayPlace(new ItemStack(Items.DIRT)), "an open slot is not in use");
            } finally {
                leave(player);
            }
        });
        h.succeed();
    }

    /** What gets into a locked slot some other way goes to an open one, or the backpack, or the ground. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void lockedRowsGiveUpWhatGetsIn(GameTestHelper h) {
        withRows(1, () -> {
            ServerPlayer player = player(h);
            try {
                Inventory inventory = player.getInventory();
                inventory.setItem(20, new ItemStack(Items.APPLE, 5));
                Wearing.tidy(player);
                h.assertTrue(inventory.getItem(20).isEmpty() && count(inventory, Items.APPLE) == 5, "the apples are at " + inventory.getItem(20));
                for (int i = 0; i < 18; i++) inventory.setItem(i, new ItemStack(Items.STONE, 64));
                Gear.of(player).set(GearSlot.BACKPACK, backpack(9));
                inventory.setItem(21, new ItemStack(Items.BREAD, 4));
                inventory.setItem(22, new ItemStack(Items.CARROT, 2));
                Wearing.tidy(player);
                CarrierInventory pack = Gear.of(player).carrier(Carrier.Kind.BACKPACK);
                h.assertTrue(pack != null && pack.getStackInSlot(0).is(Items.BREAD) && pack.getStackInSlot(1).is(Items.CARROT), "the backpack holds " + (pack == null ? null : pack.getStackInSlot(0)));
                Gear.of(player).take(GearSlot.BACKPACK);
                inventory.setItem(23, new ItemStack(Items.FLINT, 7));
                Wearing.tidy(player);
                h.assertTrue(inventory.getItem(23).isEmpty() && droppedCount(h, player, Items.FLINT) == 7, droppedCount(h, player, Items.FLINT) + " of 7 flint dropped");
            } finally {
                leave(player);
            }
        });
        h.succeed();
    }

    /** In creative mode nothing is locked; with every row open, nothing either. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void creativeLocksNothing(GameTestHelper h) {
        withRows(0, () -> {
            ServerPlayer player = player(h);
            try {
                h.assertTrue(Locks.locked(player, 9) && Locks.locked(player, 35) && !Locks.locked(player, 8), "rows 0: the hotbar is locked, or the rows are not");
                player.setGameMode(GameType.CREATIVE);
                h.assertTrue(!Locks.locked(player, 20), "creative mode locks");
            } finally {
                leave(player);
            }
        });
        withRows(3, () -> {
            ServerPlayer player = player(h);
            h.assertTrue(!Locks.any(player), "with every row open, something is locked");
            leave(player);
        });
        h.succeed();
    }

    // --- carriers

    /** What is put in a rig is on its stack: taken off and put on someone else, it holds the same. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aRigCarriesItsOwn(GameTestHelper h) {
        ServerPlayer one = player(h), other = player(h);
        try {
            Gear.of(one).set(GearSlot.RIG, rig());
            CarrierInventory inside = Gear.of(one).carrier(Carrier.Kind.RIG);
            h.assertTrue(inside != null && inside.getSlots() == 8, "the rig has " + (inside == null ? 0 : inside.getSlots()) + " slots");
            inside.insertItem(3, new ItemStack(Items.ARROW, 20), false);
            ItemStack off = Gear.of(one).take(GearSlot.RIG);
            h.assertTrue(CarrierInventory.contents(off).getStackInSlot(3).is(Items.ARROW) && Carrier.full(off), "taken off, it holds " + CarrierInventory.contents(off));
            Gear.of(other).set(GearSlot.RIG, off);
            h.assertTrue(Gear.of(other).carrier(Carrier.Kind.RIG).getStackInSlot(3).getCount() == 20, "on another, it holds what it did");
            h.assertTrue(Gear.of(one).carrier(Carrier.Kind.RIG) == null, "the first still has a rig");
        } finally {
            leave(one);
            leave(other);
        }
        h.succeed();
    }

    /** A full carrier goes in no ordinary slot, a rig's or another's included; empty, it goes where anything does. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aFullCarrierIsOnlyWorn(GameTestHelper h) {
        ItemStack full = full(rig(), Items.ARROW), empty = rig();
        Slot chest = new Slot(new SimpleContainer(1), 0, 0, 0);
        h.assertTrue(!chest.mayPlace(full) && chest.mayPlace(empty), "a chest takes a full rig, or not an empty one");
        h.assertTrue(!full.canFitInsideContainerItems() && empty.canFitInsideContainerItems(), "a shulker box takes a full rig, or not an empty one");
        CarrierInventory pack = new CarrierInventory(backpack(9), () -> {});
        h.assertTrue(!pack.isItemValid(0, full) && pack.isItemValid(0, empty) && !pack.isItemValid(0, new ItemStack(Items.SHULKER_BOX)),
                "a backpack takes a full rig or a shulker box, or not an empty rig");
        ServerPlayer player = player(h);
        try {
            player.getInventory().setItem(5, full.copy());
            Wearing.tidy(player);
            h.assertTrue(player.getInventory().getItem(5).isEmpty() && Carrier.full(Gear.of(player).get(GearSlot.RIG)), "a full rig in the inventory was not put on");
            player.getInventory().setItem(6, full.copy());
            Wearing.tidy(player);
            h.assertTrue(player.getInventory().getItem(6).isEmpty() && dropped(h, player, Carrier::full).size() == 1, "a second full rig did not drop");
        } finally {
            leave(player);
        }
        withRows(1, () -> {
            ServerPlayer another = player(h);
            try {
                another.getInventory().setItem(20, full.copy());
                Wearing.tidy(another);
                h.assertTrue(another.getInventory().getItem(20).isEmpty() && Carrier.full(Gear.of(another).get(GearSlot.RIG)), "a full rig in a locked slot was not put on");
            } finally {
                leave(another);
            }
        });
        h.succeed();
    }

    /** A full carrier on the ground is put on as it is picked up, if its slot is free; else it is left there. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aFullCarrierPickedUpIsPutOn(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            ItemEntity lying = new ItemEntity(h.getLevel(), player.getX(), player.getY(), player.getZ(), full(rig(), Items.ARROW));
            h.getLevel().addFreshEntity(lying);
            lying.playerTouch(player);
            h.assertTrue(lying.isRemoved() && Carrier.full(Gear.of(player).get(GearSlot.RIG)), "it was not put on");
            h.assertTrue(player.getInventory().isEmpty(), "it went into the inventory");
            ItemEntity second = new ItemEntity(h.getLevel(), player.getX(), player.getY(), player.getZ(), full(rig(), Items.FLINT));
            h.getLevel().addFreshEntity(second);
            second.playerTouch(player);
            h.assertTrue(!second.isRemoved() && player.getInventory().isEmpty(), "with a rig on, a second was picked up");
            second.discard();
        } finally {
            leave(player);
        }
        h.succeed();
    }

    /** The rig is to hand: the player's item handler reaches into it, after vanilla's; the backpack it does not reach. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theRigIsToHand(GameTestHelper h) {
        withRows(1, () -> {
            ServerPlayer player = player(h);
            try {
                IItemHandler bare = player.getCapability(Capabilities.ItemHandler.ENTITY);
                h.assertTrue(bare != null && bare.getSlots() == 41 + 12, "it has " + (bare == null ? 0 : bare.getSlots()) + " slots");
                h.assertTrue(bare.insertItem(20, new ItemStack(Items.STONE), true).getCount() == 1, "it puts things in a locked slot");
                h.assertTrue(bare.insertItem(41, new ItemStack(Items.STONE), true).getCount() == 1, "without a rig it puts things in the rig");
                Gear gear = Gear.of(player);
                gear.set(GearSlot.RIG, rig());
                gear.set(GearSlot.BACKPACK, full(backpack(9), Items.GOLD_INGOT));
                gear.carrier(Carrier.Kind.RIG).insertItem(0, new ItemStack(Items.ARROW, 16), false);
                IItemHandler reach = bare;
                h.assertTrue(reach.insertItem(41 + 8, new ItemStack(Items.STONE), true).getCount() == 1, "it puts things past the rig's 8");
                ItemStack taken = reach.extractItem(41, 6, false);
                h.assertTrue(taken.getCount() == 6 && gear.carrier(Carrier.Kind.RIG).getStackInSlot(0).getCount() == 10, "it took " + taken + " from the rig");
                h.assertTrue(CarrierInventory.contents(gear.get(GearSlot.RIG)).getStackInSlot(0).getCount() == 10, "the rig's stack was not written");
                for (int i = 0; i < reach.getSlots(); i++) h.assertTrue(!reach.getStackInSlot(i).is(Items.GOLD_INGOT), "it reaches into the backpack");
                // What another mod changes in place (TaCZ's ammunition boxes) is written back within a second.
                reach.getStackInSlot(41).shrink(4);
                h.assertTrue(CarrierInventory.contents(gear.get(GearSlot.RIG)).getStackInSlot(0).getCount() == 10, "written before a second");
                Wearing.tidy(player);
                h.assertTrue(CarrierInventory.contents(gear.get(GearSlot.RIG)).getStackInSlot(0).getCount() == 6, "a change in place was not written back");
                // Kept by a mod after the rig is taken off, it reaches nothing of it.
                ItemStack off = gear.take(GearSlot.RIG);
                h.assertTrue(reach.extractItem(41, 64, false).isEmpty() && CarrierInventory.contents(off).getStackInSlot(0).getCount() == 6, "the old handler took from the rig taken off");
            } finally {
                leave(player);
            }
        });
        h.succeed();
    }

    /** Death drops what is worn, with what is in it; nothing of it is left on the player. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void deathDropsWhatIsWorn(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            Gear.of(player).set(GearSlot.RIG, full(rig(), Items.ARROW));
            player.die(h.getLevel().damageSources().generic());
            h.assertTrue(Gear.of(player).get(GearSlot.RIG).isEmpty(), "the dead still wear the rig");
            List<ItemStack> rigs = dropped(h, player, s -> s.is(ApocGear.D3CRM_RIG.get()));
            h.assertTrue(rigs.size() == 1 && CarrierInventory.contents(rigs.getFirst()).getStackInSlot(0).getCount() == 3, "the rig dropped as " + rigs);
        } finally {
            leave(player);
        }
        h.succeed();
    }

    // --- the inventory screen

    /** Its slots: the rig's as many as it has, the backpack's after the open rows, the locked rows' not in use. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theScreenShowsWhatThereIs(GameTestHelper h) {
        withRows(1, () -> {
            ServerPlayer player = player(h);
            try {
                LoadoutMenu.open(player);
                h.assertTrue(player.containerMenu instanceof LoadoutMenu, "it did not open");
                LoadoutMenu menu = (LoadoutMenu) player.containerMenu;
                h.assertTrue(active(menu, LoadoutMenu.RIG, LoadoutMenu.SECURE) == 0 && active(menu, LoadoutMenu.PACK, LoadoutMenu.RIG) == 0, "with nothing worn it shows slots");
                h.assertTrue(active(menu, LoadoutMenu.MAIN, LoadoutMenu.PACK) == 9, active(menu, LoadoutMenu.MAIN, LoadoutMenu.PACK) + " inventory slots in use, of one row");
                h.assertTrue(active(menu, LoadoutMenu.SECURE, LoadoutMenu.HOTBAR) == 0, "without apoc-raid it shows a secure box");
                Gear.of(player).set(GearSlot.RIG, ApocGear.TYPE56_RIG.toStack());
                Gear.of(player).set(GearSlot.BACKPACK, backpack(18));
                h.assertTrue(active(menu, LoadoutMenu.RIG, LoadoutMenu.SECURE) == 4 && active(menu, LoadoutMenu.PACK, LoadoutMenu.RIG) == 18, "rig and backpack slots in use: "
                        + active(menu, LoadoutMenu.RIG, LoadoutMenu.SECURE) + ", " + active(menu, LoadoutMenu.PACK, LoadoutMenu.RIG));
                h.assertTrue(menu.getSlot(LoadoutMenu.PACK).y == menu.getSlot(LoadoutMenu.MAIN + 9).y, "the backpack's slots do not follow the open row");
            } finally {
                leave(player);
            }
        });
        h.succeed();
    }

    private static int active(LoadoutMenu menu, int from, int to) {
        int n = 0;
        for (int i = from; i < to; i++) if (menu.getSlot(i).isActive()) n++;
        return n;
    }

    /** Shift-click: a rig in the hotbar is put on; a thing in the hotbar goes into the backpack, past the open rows. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void shiftClicks(GameTestHelper h) {
        withRows(0, () -> {
            ServerPlayer player = player(h);
            try {
                player.getInventory().setItem(0, rig());
                Gear.of(player).set(GearSlot.BACKPACK, backpack(9));
                player.getInventory().setItem(1, new ItemStack(Items.BREAD, 10));
                LoadoutMenu.open(player);
                LoadoutMenu menu = (LoadoutMenu) player.containerMenu;
                menu.clicked(LoadoutMenu.HOTBAR, 0, ClickType.QUICK_MOVE, player);
                h.assertTrue(Gear.of(player).get(GearSlot.RIG).is(ApocGear.D3CRM_RIG.get()) && player.getInventory().getItem(0).isEmpty(), "the rig was not put on");
                menu.clicked(LoadoutMenu.HOTBAR + 1, 0, ClickType.QUICK_MOVE, player);
                h.assertTrue(Gear.of(player).carrier(Carrier.Kind.BACKPACK).getStackInSlot(0).is(Items.BREAD), "the bread did not go into the backpack");
                menu.clicked(LoadoutMenu.PACK, 0, ClickType.QUICK_MOVE, player);
                h.assertTrue(player.getInventory().getItem(0).is(Items.BREAD), "back from the backpack it is at " + player.getInventory().getItem(0));
                menu.clicked(LoadoutMenu.GEAR + GearSlot.RIG.ordinal(), 0, ClickType.QUICK_MOVE, player);
                h.assertTrue(Gear.of(player).carrier(Carrier.Kind.BACKPACK).getStackInSlot(0).is(ApocGear.D3CRM_RIG.get()), "the empty rig did not go into the backpack");
            } finally {
                leave(player);
            }
        });
        h.succeed();
    }

    /** A full rig taken off on the cursor goes nowhere but back on, or onto the ground. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aFullRigOnTheCursor(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            Gear.of(player).set(GearSlot.RIG, full(rig(), Items.ARROW));
            LoadoutMenu.open(player);
            LoadoutMenu menu = (LoadoutMenu) player.containerMenu;
            menu.clicked(LoadoutMenu.GEAR + GearSlot.RIG.ordinal(), 0, ClickType.PICKUP, player);
            h.assertTrue(Carrier.full(menu.getCarried()), "it is not on the cursor");
            menu.clicked(LoadoutMenu.HOTBAR, 0, ClickType.PICKUP, player);
            menu.clicked(LoadoutMenu.MAIN, 0, ClickType.PICKUP, player);
            h.assertTrue(player.getInventory().getItem(0).isEmpty() && player.getInventory().getItem(9).isEmpty(), "it went into the inventory");
            menu.clicked(LoadoutMenu.GEAR + GearSlot.RIG.ordinal(), 0, ClickType.PICKUP, player);
            h.assertTrue(menu.getCarried().isEmpty() && Carrier.full(Gear.of(player).get(GearSlot.RIG)), "it did not go back on");
        } finally {
            leave(player);
        }
        h.succeed();
    }

    /** Sorting joins what stacks and lays the backpack out from its first slot; the rig on its own. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void sorting(GameTestHelper h) {
        withRows(1, () -> {
            ServerPlayer player = player(h);
            try {
                Inventory inventory = player.getInventory();
                inventory.setItem(15, new ItemStack(Items.STONE, 10));
                inventory.setItem(12, new ItemStack(Items.APPLE, 3));
                Gear.of(player).set(GearSlot.BACKPACK, backpack(9));
                Gear.of(player).carrier(Carrier.Kind.BACKPACK).insertItem(4, new ItemStack(Items.STONE, 20), false);
                Gear.of(player).set(GearSlot.RIG, rig());
                Gear.of(player).carrier(Carrier.Kind.RIG).insertItem(5, new ItemStack(Items.ARROW, 5), false);
                LoadoutMenu.open(player);
                menuSort(player);
                h.assertTrue(inventory.getItem(9).is(Items.APPLE) && inventory.getItem(10).is(Items.STONE) && inventory.getItem(10).getCount() == 30,
                        "the backpack starts " + inventory.getItem(9) + ", " + inventory.getItem(10));
                h.assertTrue(Gear.of(player).carrier(Carrier.Kind.BACKPACK).getStackInSlot(4).isEmpty() && inventory.getItem(15).isEmpty(), "what was there is still there");
                h.assertTrue(Gear.of(player).carrier(Carrier.Kind.RIG).getStackInSlot(0).is(Items.ARROW), "the rig was not sorted on its own");
            } finally {
                leave(player);
            }
        });
        h.succeed();
    }

    /** As the sort button's packet does. */
    private static void menuSort(ServerPlayer player) {
        LoadoutPackets.sort(player);
    }

    /** The backpack worn, shift-clicked off, goes to the inventory or hotbar, never into its own slots. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aBackpackIsNotPutInItself(GameTestHelper h) {
        withRows(0, () -> {
            ServerPlayer player = player(h);
            try {
                Gear.of(player).set(GearSlot.BACKPACK, backpack(9));
                LoadoutMenu.open(player);
                LoadoutMenu menu = (LoadoutMenu) player.containerMenu;
                menu.clicked(LoadoutMenu.GEAR + GearSlot.BACKPACK.ordinal(), 0, ClickType.QUICK_MOVE, player);
                h.assertTrue(Gear.of(player).get(GearSlot.BACKPACK).isEmpty() && Carrier.is(player.getInventory().getItem(0), Carrier.Kind.BACKPACK),
                        "the backpack went to " + player.getInventory().getItem(0));
            } finally {
                leave(player);
            }
        });
        h.succeed();
    }

    /** The 2x2 grid crafts; what a shift-click makes goes into the backpack and the hotbar, none of it dropped. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void crafting(GameTestHelper h) {
        withRows(1, () -> {
            ServerPlayer player = player(h);
            try {
                player.getInventory().setItem(9, new ItemStack(Items.OAK_PLANKS, 63));
                for (int i = 10; i < 18; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
                LoadoutMenu.open(player);
                LoadoutMenu menu = (LoadoutMenu) player.containerMenu;
                h.assertTrue(menu.getSlot(LoadoutMenu.RESULT) instanceof net.minecraft.world.inventory.ResultSlot, "slot 0 is not the result: vanilla sends the result as 0");
                menu.getSlot(LoadoutMenu.CRAFT).set(new ItemStack(Items.OAK_LOG));
                h.assertTrue(menu.getSlot(LoadoutMenu.RESULT).getItem().is(Items.OAK_PLANKS), "a log made " + menu.getSlot(LoadoutMenu.RESULT).getItem());
                menu.clicked(LoadoutMenu.RESULT, 0, ClickType.QUICK_MOVE, player);
                h.assertTrue(count(player.getInventory(), Items.OAK_PLANKS) == 67 && droppedCount(h, player, Items.OAK_PLANKS) == 0,
                        count(player.getInventory(), Items.OAK_PLANKS) + " planks kept, " + droppedCount(h, player, Items.OAK_PLANKS) + " dropped");
            } finally {
                leave(player);
            }
        });
        h.succeed();
    }

    /** Sorting keeps what only the inventory takes (a shulker box) in the inventory's slots, dropping nothing. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void sortingDropsNothing(GameTestHelper h) {
        withRows(1, () -> {
            ServerPlayer player = player(h);
            try {
                player.getInventory().setItem(9, new ItemStack(Items.SHULKER_BOX));
                Gear.of(player).set(GearSlot.BACKPACK, backpack(9));
                for (int i = 0; i < 9; i++) Gear.of(player).carrier(Carrier.Kind.BACKPACK).setStackInSlot(i, new ItemStack(Items.IRON_SWORD));
                LoadoutMenu.open(player);
                menuSort(player);
                h.assertTrue(count(player.getInventory(), Items.SHULKER_BOX) == 1 && dropped(h, player, s -> true).isEmpty(), "sorting dropped " + dropped(h, player, s -> true));
            } finally {
                leave(player);
            }
        });
        h.succeed();
    }

    /** A full rig dropped for someone else is not put on. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void aFullCarrierForSomeoneElse(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            ItemEntity lying = new ItemEntity(h.getLevel(), player.getX(), player.getY(), player.getZ(), full(rig(), Items.ARROW));
            lying.setTarget(UUID.randomUUID());
            h.getLevel().addFreshEntity(lying);
            lying.playerTouch(player);
            h.assertTrue(!lying.isRemoved() && Gear.of(player).get(GearSlot.RIG).isEmpty(), "it was put on");
            lying.discard();
        } finally {
            leave(player);
        }
        h.succeed();
    }

    /** A hopper does not take up a full carrier; an empty one it does. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void hoppersLeaveFullCarriers(GameTestHelper h) {
        SimpleContainer box = new SimpleContainer(5);
        ItemEntity full = new ItemEntity(h.getLevel(), 0, 0, 0, full(rig(), Items.ARROW)), empty = new ItemEntity(h.getLevel(), 0, 0, 0, rig());
        h.assertTrue(!net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(box, full) && box.isEmpty(), "a hopper took a full rig");
        h.assertTrue(net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(box, empty) && !box.isEmpty(), "a hopper did not take an empty rig");
        h.succeed();
    }

    // --- what is picked up or given goes on into the rig and the backpack

    private static ItemEntity lying(GameTestHelper h, ServerPlayer near, ItemStack stack) {
        ItemEntity entity = new ItemEntity(h.getLevel(), near.getX(), near.getY(), near.getZ(), stack);
        h.getLevel().addFreshEntity(entity);
        return entity;
    }

    /**
     * With the hotbar and the open row full, what is picked up tops up stacks of it first, the inventory's, then the rig's,
     * then the backpack's; then it takes the rig's empty slots, then the backpack's; never a locked slot. What fits nowhere
     * stays on the ground, and a full rig goes into no carrier.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void pickedUpIntoTheRigThenTheBackpack(GameTestHelper h) {
        withRows(1, () -> {
            ServerPlayer player = player(h);
            try {
                Inventory inventory = player.getInventory();
                for (int i = 0; i < 18; i++) inventory.setItem(i, new ItemStack(Items.STONE, 64));
                inventory.setItem(12, new ItemStack(Items.ARROW, 60));
                Gear gear = Gear.of(player);
                gear.set(GearSlot.RIG, ApocGear.TYPE56_RIG.toStack());
                gear.set(GearSlot.BACKPACK, backpack(9));
                CarrierInventory rig = gear.carrier(Carrier.Kind.RIG), pack = gear.carrier(Carrier.Kind.BACKPACK);
                rig.setStackInSlot(2, new ItemStack(Items.ARROW, 50));
                pack.setStackInSlot(5, new ItemStack(Items.ARROW, 10));
                ItemEntity arrows = lying(h, player, new ItemStack(Items.ARROW, 20));
                arrows.playerTouch(player);
                h.assertTrue(arrows.isRemoved() && inventory.getItem(12).getCount() == 64 && rig.getStackInSlot(2).getCount() == 64
                        && pack.getStackInSlot(5).getCount() == 12, "20 arrows went " + inventory.getItem(12) + ", " + rig.getStackInSlot(2) + ", " + pack.getStackInSlot(5));
                h.assertTrue(CarrierInventory.contents(gear.get(GearSlot.RIG)).getStackInSlot(2).getCount() == 64, "the rig's stack was not written");
                for (Item item : List.of(Items.BREAD, Items.APPLE, Items.CARROT, Items.FLINT)) lying(h, player, new ItemStack(item, 30)).playerTouch(player);
                h.assertTrue(rig.getStackInSlot(0).is(Items.BREAD) && rig.getStackInSlot(1).is(Items.APPLE) && rig.getStackInSlot(3).is(Items.CARROT)
                        && pack.getStackInSlot(0).is(Items.FLINT), "the rig holds " + rig.getStackInSlot(0) + ", " + rig.getStackInSlot(1) + ", " + rig.getStackInSlot(3)
                        + "; the backpack " + pack.getStackInSlot(0));
                ItemStack worn = new ItemStack(Items.IRON_SWORD);
                worn.setDamageValue(40);
                ItemEntity sword = lying(h, player, worn);
                sword.playerTouch(player);
                h.assertTrue(sword.isRemoved() && pack.getStackInSlot(1).is(Items.IRON_SWORD) && pack.getStackInSlot(1).getDamageValue() == 40, "the worn sword went to " + pack.getStackInSlot(1));
                for (int i = 18; i < 36; i++) h.assertTrue(inventory.getItem(i).isEmpty(), "locked slot " + i + " took " + inventory.getItem(i));
                // A full rig is put on or left lying, never put in the backpack; given, it is not taken.
                ItemStack fullRig = full(rig(), Items.GLOWSTONE_DUST);
                ItemEntity lyingRig = lying(h, player, fullRig.copy());
                lyingRig.playerTouch(player);
                ItemStack given = fullRig.copy();
                h.assertTrue(!lyingRig.isRemoved() && !inventory.add(given) && given.getCount() == 1, "a full rig was taken up");
                for (int i = 0; i < pack.getSlots(); i++) h.assertTrue(!Carrier.full(pack.getStackInSlot(i)), "a full rig went into the backpack");
                lyingRig.discard();
                // With every slot full, what is left lies where it was.
                for (int i = 2; i < 9; i++) if (i != 5) pack.setStackInSlot(i, new ItemStack(Items.STONE, 64));
                ItemEntity flint = lying(h, player, new ItemStack(Items.FLINT, 50));
                flint.playerTouch(player);
                h.assertTrue(!flint.isRemoved() && flint.getItem().getCount() == 16 && pack.getStackInSlot(0).getCount() == 64, "with the backpack full, "
                        + flint.getItem().getCount() + " flint of 50 left lying, not 16");
                flint.discard();
            } finally {
                leave(player);
            }
        });
        h.succeed();
    }

    /**
     * Given (as {@code /give} and purchases do) or put back as a menu closes (what was on the cursor): into the rig and the
     * backpack the same way, a stack there topped up before an empty slot of the inventory is taken; none of it dropped
     * while there is room.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void givenAndPutBackIntoTheRig(GameTestHelper h) {
        withRows(1, () -> {
            ServerPlayer player = player(h);
            try {
                Inventory inventory = player.getInventory();
                for (int i = 0; i < 18; i++) inventory.setItem(i, new ItemStack(Items.STONE, 64));
                inventory.setItem(3, new ItemStack(Items.ARROW, 60));
                inventory.setItem(5, ItemStack.EMPTY);
                Gear gear = Gear.of(player);
                gear.set(GearSlot.RIG, ApocGear.TYPE56_RIG.toStack());
                CarrierInventory rig = gear.carrier(Carrier.Kind.RIG);
                rig.setStackInSlot(0, new ItemStack(Items.ARROW, 50));
                inventory.placeItemBackInInventory(new ItemStack(Items.ARROW, 20));
                h.assertTrue(inventory.getItem(3).getCount() == 64 && rig.getStackInSlot(0).getCount() == 64 && inventory.getItem(5).getCount() == 2,
                        "put back, 20 arrows went " + inventory.getItem(3) + ", " + rig.getStackInSlot(0) + ", " + inventory.getItem(5));
                LoadoutMenu.open(player);
                player.containerMenu.setCarried(new ItemStack(Items.BREAD, 10));
                player.closeContainer();
                h.assertTrue(rig.getStackInSlot(1).is(Items.BREAD) && rig.getStackInSlot(1).getCount() == 10 && droppedCount(h, player, Items.BREAD) == 0,
                        "what was on the cursor went to " + rig.getStackInSlot(1) + ", " + droppedCount(h, player, Items.BREAD) + " dropped");
                ItemStack flint = new ItemStack(Items.FLINT, 5);
                h.assertTrue(inventory.add(flint) && flint.isEmpty() && rig.getStackInSlot(2).is(Items.FLINT), "given flint went to " + rig.getStackInSlot(2));
                ItemStack worn = new ItemStack(Items.IRON_PICKAXE);
                worn.setDamageValue(5);
                h.assertTrue(inventory.add(worn) && rig.getStackInSlot(3).is(Items.IRON_PICKAXE), "a worn pickaxe given went to " + rig.getStackInSlot(3));
                ItemStack gold = new ItemStack(Items.GOLD_INGOT, 3);
                h.assertTrue(!inventory.add(gold) && gold.getCount() == 3, "with the rig full, gold was taken");
                inventory.placeItemBackInInventory(gold);
                h.assertTrue(droppedCount(h, player, Items.GOLD_INGOT) == 3, "with the rig full, put back gold did not drop");
            } finally {
                leave(player);
            }
        });
        h.succeed();
    }

    /** The lib's carrier slots, for other mods' menus, are the inventory screen's: as many in use as worn, holding what it holds. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theLibsCarrierSlotsAreTheScreens(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            dev.apoc.lib.service.GearQuery query = dev.apoc.lib.service.GearQuery.get();
            Gear.of(player).set(GearSlot.RIG, rig());
            List<Slot> rig = new java.util.ArrayList<>(), pack = new java.util.ArrayList<>();
            for (int i = 0; i < Carrier.MAX_RIG; i++) rig.add(query.carrierSlot(player, dev.apoc.lib.service.GearQuery.RIG, i, 0, 0));
            for (int i = 0; i < Carrier.MAX_BACKPACK; i++) pack.add(query.carrierSlot(player, dev.apoc.lib.service.GearQuery.BACKPACK, i, 0, 0));
            h.assertTrue(rig.stream().filter(Slot::isActive).count() == 8 && pack.stream().noneMatch(Slot::isActive), "in use: "
                    + rig.stream().filter(Slot::isActive).count() + " of the rig's, " + pack.stream().filter(Slot::isActive).count() + " of the backpack's");
            h.assertTrue(rig.getFirst() instanceof dev.apoc.gear.loadout.CarrierSlot, "not the inventory screen's slot: " + rig.getFirst());
            rig.get(3).set(new ItemStack(Items.ARROW, 9));
            h.assertTrue(CarrierInventory.contents(Gear.of(player).get(GearSlot.RIG)).getStackInSlot(3).getCount() == 9, "put in through it, not in the rig");
            h.assertTrue(!rig.get(4).mayPlace(full(rig(), Items.ARROW)) && rig.get(4).mayPlace(new ItemStack(Items.BREAD)), "it takes a full rig, or not bread");
            Gear.of(player).set(GearSlot.BACKPACK, backpack(18));
            h.assertTrue(pack.stream().filter(Slot::isActive).count() == 18, "a backpack put on after is not shown");
        } finally {
            leave(player);
        }
        h.succeed();
    }

    // --- face and eyes

    /**
     * A gas mask covers the eyes: goggles do not go with it, either way round; shooting glasses do (they go under). What
     * was on first stays on, by the screen, by putting back on (GearQuery) and by using the item alike.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void whatGoesWithAGasMask(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            Gear gear = Gear.of(player);
            ItemStack mask = ApocGear.GAS_MASK.toStack(), goggles = ApocGear.TACTICAL_GOGGLES.toStack(), glasses = ApocGear.SHOOTING_GLASSES.toStack();
            gear.set(GearSlot.EYES, goggles.copy());
            h.assertTrue(!GearSlot.FACE.mayWear(player, mask), "a gas mask went over goggles");
            h.assertTrue(!dev.apoc.lib.service.GearQuery.get().putOn(player, dev.apoc.lib.service.GearQuery.FACE, mask.copy()).isEmpty()
                    && gear.get(GearSlot.FACE).isEmpty(), "putting back on put a gas mask over goggles");
            gear.set(GearSlot.EYES, glasses.copy());
            h.assertTrue(GearSlot.FACE.mayWear(player, mask), "a gas mask did not go over shooting glasses");
            gear.set(GearSlot.EYES, ItemStack.EMPTY);
            gear.set(GearSlot.FACE, mask.copy());
            h.assertTrue(!GearSlot.EYES.mayWear(player, goggles) && GearSlot.EYES.mayWear(player, glasses), "under a gas mask: goggles "
                    + GearSlot.EYES.mayWear(player, goggles) + ", glasses " + GearSlot.EYES.mayWear(player, glasses));
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, goggles.copy());
            player.getMainHandItem().use(h.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(gear.get(GearSlot.EYES).isEmpty() && player.getMainHandItem().is(ApocGear.TACTICAL_GOGGLES.get()), "goggles were put on under a gas mask");
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, glasses.copy());
            player.getMainHandItem().use(h.getLevel(), player, net.minecraft.world.InteractionHand.MAIN_HAND);
            h.assertTrue(gear.get(GearSlot.EYES).is(ApocGear.SHOOTING_GLASSES.get()) && player.getMainHandItem().isEmpty(), "glasses were not put on under a gas mask");
            // Goggles on, then a gas mask put on some other way: the goggles come off, into the inventory.
            gear.set(GearSlot.EYES, goggles.copy());
            Wearing.tidy(player);
            h.assertTrue(gear.get(GearSlot.EYES).isEmpty() && count(player.getInventory(), ApocGear.TACTICAL_GOGGLES.get()) == 1, "covered goggles stayed on");
        } finally {
            leave(player);
        }
        h.succeed();
    }

    /**
     * The masks that take filters have them as their durability. A filter fits by being used while one is worn, or
     * right-clicked onto one in an inventory, and only to one whose filter is not whole; it is used up.
     */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void filters(GameTestHelper h) {
        int[] filter = {150, 200, 300, 200, 450};
        List<ItemStack> masks = List.of(ApocGear.HALF_RESPIRATOR.toStack(), ApocGear.TACTICAL_RESPIRATOR.toStack(), ApocGear.GAS_MASK.toStack(),
                ApocGear.GP5_GAS_MASK.toStack(), ApocGear.M50_GAS_MASK.toStack());
        for (int i = 0; i < filter.length; i++) {
            ItemStack mask = masks.get(i);
            h.assertTrue(mask.getMaxDamage() == filter[i] && mask.is(FilterItem.TAKES_FILTERS) && mask.getMaxStackSize() == 1,
                    mask + ": a filter of " + mask.getMaxDamage() + ", stacks to " + mask.getMaxStackSize());
        }
        h.assertTrue(!ApocGear.FACE_CLOTH.toStack().is(FilterItem.TAKES_FILTERS) && !ApocGear.FACE_CLOTH.toStack().isDamageableItem(), "a cloth takes filters");
        ServerPlayer player = player(h);
        try {
            InteractionHand hand = InteractionHand.MAIN_HAND;
            Gear gear = Gear.of(player);
            ItemStack worn = ApocGear.GAS_MASK.toStack();
            worn.setDamageValue(120);
            gear.set(GearSlot.FACE, worn);
            player.setItemInHand(hand, new ItemStack(ApocGear.FILTER.get(), 3));
            ItemStack filters = player.getItemInHand(hand);
            filters.use(h.getLevel(), player, hand);
            h.assertTrue(player.isUsingItem() && player.getTicksUsingItem() == 0 && player.getUseItemRemainingTicks() == FilterItem.USE_TICKS,
                    "not being fitted: " + player.getUseItemRemainingTicks());
            filters.finishUsingItem(h.getLevel(), player);
            player.stopUsingItem();
            h.assertTrue(gear.get(GearSlot.FACE).getDamageValue() == 0 && filters.getCount() == 2, "fitted: the mask at "
                    + gear.get(GearSlot.FACE).getDamageValue() + ", filters left " + filters.getCount());
            filters.finishUsingItem(h.getLevel(), player);
            h.assertTrue(filters.getCount() == 2, "fitted to a whole one");
            gear.set(GearSlot.FACE, ApocGear.FACE_CLOTH.toStack());
            filters.use(h.getLevel(), player, hand);
            h.assertFalse(player.isUsingItem(), "fitted to a cloth");
            gear.set(GearSlot.FACE, ItemStack.EMPTY);
            filters.use(h.getLevel(), player, hand);
            h.assertFalse(player.isUsingItem(), "fitted to no mask");

            player.setItemInHand(hand, ItemStack.EMPTY);
            ItemStack spare = ApocGear.M50_GAS_MASK.toStack();
            spare.setDamageValue(400);
            player.getInventory().setItem(0, spare);
            LoadoutMenu.open(player);
            LoadoutMenu menu = (LoadoutMenu) player.containerMenu;
            menu.setCarried(filters);
            menu.clicked(LoadoutMenu.HOTBAR, 1, ClickType.PICKUP, player);
            h.assertTrue(player.getInventory().getItem(0).is(ApocGear.M50_GAS_MASK.get()) && player.getInventory().getItem(0).getDamageValue() == 0
                    && menu.getCarried().getCount() == 1, "right-clicked on: " + player.getInventory().getItem(0) + " at "
                    + player.getInventory().getItem(0).getDamageValue() + ", carrying " + menu.getCarried());
            // Onto a whole one it is an ordinary click: nothing is fitted, nothing used up.
            menu.clicked(LoadoutMenu.HOTBAR, 1, ClickType.PICKUP, player);
            int left = count(player.getInventory(), ApocGear.FILTER.get()) + (menu.getCarried().is(ApocGear.FILTER.get()) ? menu.getCarried().getCount() : 0);
            h.assertTrue(left == 1, "right-clicked onto a whole one: " + left + " left");

            // In a slot that gives out a copy of what is in it each time it is asked.
            ItemStack[] inside = {ApocGear.GP5_GAS_MASK.toStack()};
            inside[0].setDamageValue(150);
            Slot copies = new StackCopySlot(0, 0, 0) {
                @Override
                protected ItemStack getStackCopy() {
                    return inside[0].copy();
                }

                @Override
                protected void setStackCopy(ItemStack stack) {
                    inside[0] = stack.copy();
                }
            };
            ItemStack more = new ItemStack(ApocGear.FILTER.get(), 2);
            h.assertTrue(more.overrideStackedOnOther(copies, ClickAction.SECONDARY, player) && inside[0].getDamageValue() == 0 && more.getCount() == 1,
                    "in a slot of copies: the mask at " + inside[0].getDamageValue() + ", filters left " + more.getCount());
        } finally {
            leave(player);
        }
        h.succeed();
    }

    /** A pattern is a name on the stack: the piece is named for it, the same item otherwise. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void patterns(GameTestHelper h) {
        ItemStack skull = Pattern.in(ApocGear.FACE_CLOTH.toStack(), "skull"), plain = ApocGear.FACE_CLOTH.toStack();
        h.assertTrue("skull".equals(Pattern.of(skull)) && Pattern.of(plain) == null, "patterns: " + Pattern.of(skull) + ", " + Pattern.of(plain));
        h.assertTrue(skull.getHoverName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                && t.getKey().equals("item.apoc_gear.face_cloth.pattern.skull"), "named " + skull.getHoverName());
        h.assertTrue(plain.getHoverName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                && t.getKey().equals("item.apoc_gear.face_cloth"), "plain, named " + plain.getHoverName());
        h.assertTrue(!ItemStack.isSameItemSameComponents(skull, plain) && skull.is(ApocGear.FACE_CLOTH.get()), "a pattern is not the same item, or stacks with the plain");
        h.succeed();
    }

    /** The backpacks hold one row and three. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void theBackpacks(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            Gear gear = Gear.of(player);
            gear.set(GearSlot.BACKPACK, ApocGear.DAYPACK.toStack());
            h.assertTrue(gear.slots(Carrier.Kind.BACKPACK) == 9, "the daypack has " + gear.slots(Carrier.Kind.BACKPACK));
            gear.set(GearSlot.BACKPACK, ApocGear.HIKING_PACK.toStack());
            h.assertTrue(gear.slots(Carrier.Kind.BACKPACK) == 27, "the hiking pack has " + gear.slots(Carrier.Kind.BACKPACK));
            h.assertTrue(!GearSlot.RIG.accepts(ApocGear.DAYPACK.toStack()) && !GearSlot.BACKPACK.accepts(ApocGear.D3CRM_RIG.toStack()), "a backpack is a rig, or a rig a backpack");
        } finally {
            leave(player);
        }
        h.succeed();
    }

    /** Every registered chest rig and backpack has its planned slot count and kind, and activates full slots on Smersh/Raid. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void allRigsHaveExpectedSlots(GameTestHelper h) {
        int[] rigSlots = {4, 4, 4, 4, 6, 6, 6, 8, 8, 8, 10, 10, 12, 12};
        int[] packSlots = {6, 6, 9, 9, 12, 12, 15, 15, 18, 18, 24, 27, 27, 36};
        h.assertTrue(ApocGear.CARRIERS.size() == rigSlots.length + packSlots.length,
                "unexpected carrier count " + ApocGear.CARRIERS.size());
        for (int i = 0; i < rigSlots.length; i++) {
            ItemStack stack = ApocGear.CARRIERS.get(i).toStack();
            Carrier carrier = Carrier.of(stack);
            h.assertTrue(carrier != null && carrier.kind() == Carrier.Kind.RIG && carrier.slots() == rigSlots[i],
                    stack + " had " + carrier);
            h.assertTrue(stack.getMaxStackSize() == 1, stack + " stacks");
        }
        for (int i = 0; i < packSlots.length; i++) {
            ItemStack stack = ApocGear.CARRIERS.get(rigSlots.length + i).toStack();
            Carrier carrier = Carrier.of(stack);
            h.assertTrue(carrier != null && carrier.kind() == Carrier.Kind.BACKPACK && carrier.slots() == packSlots[i],
                    stack + " had " + carrier);
            h.assertTrue(stack.getMaxStackSize() == 1, stack + " stacks");
        }
        h.assertTrue(ApocGear.allCarrierStacks().size() == ApocGear.CARRIERS.size() + 8,
                "unexpected patterned carrier count " + ApocGear.allCarrierStacks().size());
        ItemStack yellowRandoseru = Pattern.in(ApocGear.RANDOSERU_PACK.toStack(), "yellow_cover");
        h.assertTrue(Carrier.of(yellowRandoseru).slots() == 15 && "yellow_cover".equals(Pattern.of(yellowRandoseru)),
                "patterned randoseru lost slots or pattern");
        ServerPlayer player = player(h);
        try {
            Gear.of(player).set(GearSlot.RIG, ApocGear.SMERSH_RIG.toStack());
            Gear.of(player).set(GearSlot.BACKPACK, ApocGear.RAID_PACK.toStack());
            LoadoutMenu.open(player);
            LoadoutMenu menu = (LoadoutMenu) player.containerMenu;
            for (int i = 0; i < Carrier.MAX_RIG; i++) {
                h.assertTrue(menu.getSlot(LoadoutMenu.RIG + i).isActive(), "rig slot " + i + " inactive on Smersh");
            }
            for (int i = 0; i < Carrier.MAX_BACKPACK; i++) {
                h.assertTrue(menu.getSlot(LoadoutMenu.PACK + i).isActive(), "backpack slot " + i + " inactive on Raid pack");
            }
        } finally {
            leave(player);
        }
        h.succeed();
    }

    /** Standard chestplates select {@code _over}, bare chests select {@code ""}, and optional armour tags resolve cleanly. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void rigFitSelectsExpectedTier(GameTestHelper h) {
        h.assertTrue(ApocGear.rigFit(ItemStack.EMPTY).isEmpty(), "empty chest did not select bare fit");
        h.assertTrue("_over".equals(ApocGear.rigFit(new ItemStack(Items.IRON_CHESTPLATE))), "iron chestplate did not select _over");
        h.assertTrue("_over".equals(ApocGear.rigFit(new ItemStack(Items.NETHERITE_CHESTPLATE))), "netherite chestplate did not select _over");
        h.succeed();
    }

    /** Every wearable respects FACE/EYES slot tags, visor/goggle compatibility rules, and pattern identity/naming. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void allWearablesAndPatternsFollowSlotRules(GameTestHelper h) {
        h.assertTrue(ApocGear.WEARABLES.size() == 16, "unexpected wearable count " + ApocGear.WEARABLES.size());
        ServerPlayer player = player(h);
        try {
            Gear gear = Gear.of(player);
            var eyeCoveringMasks = List.of(
                    ApocGear.HOCKEY_MASK, ApocGear.GAS_MASK, ApocGear.GP5_GAS_MASK, ApocGear.M50_GAS_MASK);
            var openFaceMasks = List.of(
                    ApocGear.FACE_CLOTH, ApocGear.BALACLAVA, ApocGear.SHEMAGH, ApocGear.NEOPRENE_MASK,
                    ApocGear.HALF_RESPIRATOR, ApocGear.TACTICAL_RESPIRATOR);
            var heavyGoggles = List.of(ApocGear.TACTICAL_GOGGLES, ApocGear.WELDING_GOGGLES);
            var thinGlasses = List.of(
                    ApocGear.SHOOTING_GLASSES, ApocGear.BALLISTIC_SUNGLASSES, ApocGear.AVIATOR_GLASSES, ApocGear.ROUND_GLASSES);

            for (var mask : eyeCoveringMasks) {
                h.assertTrue(GearSlot.FACE.accepts(mask.toStack()) && !GearSlot.EYES.accepts(mask.toStack()), mask + " wrong slot");
                gear.set(GearSlot.FACE, mask.toStack());
                for (var goggle : heavyGoggles) {
                    h.assertTrue(!GearSlot.EYES.mayWear(player, goggle.toStack()), mask + " allowed " + goggle);
                }
                for (var glass : thinGlasses) {
                    h.assertTrue(GearSlot.EYES.mayWear(player, glass.toStack()), mask + " blocked " + glass);
                }
            }
            for (var mask : openFaceMasks) {
                h.assertTrue(GearSlot.FACE.accepts(mask.toStack()) && !GearSlot.EYES.accepts(mask.toStack()), mask + " wrong slot");
                gear.set(GearSlot.FACE, mask.toStack());
                for (var goggle : heavyGoggles) {
                    h.assertTrue(GearSlot.EYES.mayWear(player, goggle.toStack()), mask + " blocked " + goggle);
                }
                for (var glass : thinGlasses) {
                    h.assertTrue(GearSlot.EYES.mayWear(player, glass.toStack()), mask + " blocked " + glass);
                }
            }

            // Check pattern keys and non-stacking against plain stacks.
            int patternedCount = 0;
            for (var entry : ApocGear.WEARABLE_PATTERNS.entrySet()) {
                ItemStack plain = entry.getKey().toStack();
                for (String p : entry.getValue()) {
                    patternedCount++;
                    ItemStack variant = Pattern.in(entry.getKey().toStack(), p);
                    h.assertTrue(p.equals(Pattern.of(variant)), "pattern missing on " + variant);
                    h.assertTrue(!ItemStack.isSameItemSameComponents(plain, variant), p + " merged with plain");
                    h.assertTrue(variant.getHoverName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t
                                    && t.getKey().equals(plain.getItem().getDescriptionId() + ".pattern." + p),
                            "wrong translation key on " + variant.getHoverName());
                }
            }
            h.assertTrue(patternedCount == 13, "unexpected patterned variant count " + patternedCount);
        } finally {
            leave(player);
        }
        h.succeed();
    }

    private static void dropAndFlush(GameTestHelper h, ServerPlayer player, ItemStack stack) {
        player.drop(stack, false);
        while (h.getLevel().getServer().pollTask()) {}
    }

    /** Dropped backpacks (empty or full) spawn as 3D GroundBackpackEntity; dropped chest rigs stay ItemEntity. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void droppedBackpacksBecomeGroundEntities(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            ItemStack emptyPack = Pattern.in(ApocGear.RANDOSERU_PACK.toStack(), "pink");
            ItemStack fullPack = full(Pattern.in(ApocGear.TRIZIP_PACK.toStack(), "camo"), Items.DIAMOND);
            ItemStack directItemPack = ApocGear.VESHMESHOK_PACK.toStack();
            ItemStack fullRig = full(rig(), Items.ARROW);

            dropAndFlush(h, player, emptyPack);
            dropAndFlush(h, player, fullPack);
            h.getLevel().addFreshEntity(new ItemEntity(h.getLevel(), player.getX(), player.getY(), player.getZ(), directItemPack));
            while (h.getLevel().getServer().pollTask()) {}
            dropAndFlush(h, player, fullRig);

            List<GroundBackpackEntity> groundPacks = h.getLevel().getEntitiesOfClass(
                    GroundBackpackEntity.class, new AABB(player.blockPosition()).inflate(4));
            h.assertTrue(groundPacks.size() == 3, "expected 3 ground backpack entities, got " + groundPacks.size());
            boolean sawPinkEmpty = false, sawCamoFull = false, sawVeshmeshok = false;
            for (GroundBackpackEntity gp : groundPacks) {
                ItemStack s = gp.getBackpack();
                if (s.is(ApocGear.RANDOSERU_PACK.get()) && "pink".equals(Pattern.of(s)) && !Carrier.full(s)) sawPinkEmpty = true;
                if (s.is(ApocGear.TRIZIP_PACK.get()) && "camo".equals(Pattern.of(s)) && Carrier.full(s)
                        && CarrierInventory.contents(s).getStackInSlot(0).is(Items.DIAMOND)) sawCamoFull = true;
                if (s.is(ApocGear.VESHMESHOK_PACK.get())) sawVeshmeshok = true;
                gp.discard();
            }
            h.assertTrue(sawPinkEmpty && sawCamoFull && sawVeshmeshok, "ground backpack entities lost pattern or contents");

            List<ItemStack> rigDrops = dropped(h, player, s -> s.is(ApocGear.D3CRM_RIG.get()));
            List<ItemStack> packItemDrops = dropped(h, player, s -> Carrier.is(s, Carrier.Kind.BACKPACK));
            h.assertTrue(rigDrops.size() == 1 && packItemDrops.isEmpty(),
                    "expected 1 rig ItemEntity and 0 backpack ItemEntities, got rigs=" + rigDrops.size() + " packs=" + packItemDrops.size());
        } finally {
            leave(player);
        }
        h.succeed();
    }

    /**
     * A backpack on the ground is gone with what is in it once its time is up; clients are sent the backpack without what
     * is in it, and only that something is.
     */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 40)
    public static void groundBackpackGoesInTimeAndKeepsItsInsideToItself(GameTestHelper h) {
        ServerPlayer player = player(h);
        GroundBackpackEntity gp;
        try {
            dropAndFlush(h, player, full(ApocGear.TRIZIP_PACK.toStack(), Items.DIAMOND));
            gp = h.getLevel().getEntitiesOfClass(GroundBackpackEntity.class, new AABB(player.blockPosition()).inflate(4)).getFirst();
        } finally {
            leave(player);
        }
        h.assertTrue(Carrier.full(gp.getBackpack()) && gp.holdsThings(), "the ground backpack lost what is in it");
        List<SynchedEntityData.DataValue<?>> sent = gp.getEntityData().getNonDefaultValues();
        boolean sentStack = false, sentFull = false;
        for (SynchedEntityData.DataValue<?> value : sent == null ? List.<SynchedEntityData.DataValue<?>>of() : sent) {
            if (value.value() instanceof ItemStack stack) {
                sentStack = true;
                h.assertTrue(stack.is(ApocGear.TRIZIP_PACK.get()) && !stack.has(DataComponents.CONTAINER),
                        "clients should be sent the backpack without what is in it, got " + stack.getComponents());
            }
            if (Boolean.TRUE.equals(value.value())) sentFull = true;
        }
        h.assertTrue(sentStack && sentFull, "clients should be sent which backpack it is and that something is in it");

        GroundBackpackEntity pack = gp;
        pack.setAge(GearConfig.backpackTicks() - 3);
        h.runAfterDelay(6, () -> {
            h.assertTrue(pack.isRemoved(), "a ground backpack whose time is up should be gone");
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, pack.getBoundingBox().inflate(4)).isEmpty(),
                    "a ground backpack whose time is up leaves nothing");
            h.succeed();
        });
    }

    /** A backpack lying still on the ground is looked at only now and then, but still falls once its ground goes. */
    @GameTest(template = EMPTY, batch = BATCH, timeoutTicks = 60)
    public static void stillGroundBackpackFallsWhenItsGroundGoes(GameTestHelper h) {
        BlockPos under = new BlockPos(1, 3, 1);
        h.setBlock(under, Blocks.STONE);
        GroundBackpackEntity pack = new GroundBackpackEntity(GroundBackpacks.TYPE.get(), h.getLevel());
        Vec3 at = h.absoluteVec(new Vec3(1.5, 4.3, 1.5));
        pack.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        pack.setBackpack(ApocGear.DAYPACK.toStack());
        h.getLevel().addFreshEntity(pack);
        double rest = h.absoluteVec(new Vec3(0, 4.0, 0)).y;
        h.runAfterDelay(15, () -> {
            h.assertTrue(pack.onGround() && Math.abs(pack.getY() - rest) < 0.05, "it should lie on the block, y=" + pack.getY());
            h.setBlock(under, Blocks.AIR);
        });
        h.runAfterDelay(35, () -> {
            h.assertTrue(pack.getY() < rest - 0.5, "it should have fallen once its ground went, y=" + pack.getY());
            pack.discard();
            h.succeed();
        });
    }

    /** {@code /give} puts a backpack in the inventory; the copy it drops only to be seen does not lie on the ground as a second one. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void givenBackpackIsNotAlsoOnTheGround(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            MinecraftServer server = h.getLevel().getServer();
            server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4).withSuppressedOutput(),
                    "give @s apoc_gear:daypack");
            while (server.pollTask()) {}
            h.assertTrue(player.getInventory().countItem(ApocGear.DAYPACK.get()) == 1, "/give did not put the daypack in the inventory");
            List<GroundBackpackEntity> ground = h.getLevel().getEntitiesOfClass(GroundBackpackEntity.class, new AABB(player.blockPosition()).inflate(4));
            ground.forEach(GroundBackpackEntity::discard);
            h.assertTrue(ground.isEmpty(), "/give left a second daypack on the ground");
        } finally {
            leave(player);
        }
        h.succeed();
    }

    /** Right-click opens GroundBackpackMenu (empty stays 3D); Shift+right-click equips, refuses full if wearing, stows empty. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void groundBackpackOpenAndPickupRules(GameTestHelper h) {
        withRows(1, () -> {
            ServerPlayer player = player(h);
            try {
                dropAndFlush(h, player, full(ApocGear.PLUSH_BEAR_PACK.toStack(), Items.EMERALD));
                GroundBackpackEntity gp = h.getLevel().getEntitiesOfClass(
                        GroundBackpackEntity.class, new AABB(player.blockPosition()).inflate(4)).getFirst();

                // Normal right-click opens live menu; removing last item leaves empty pack intact on ground.
                player.setShiftKeyDown(false);
                InteractionResult opened = gp.interact(player, InteractionHand.MAIN_HAND);
                h.assertTrue(opened.consumesAction() && player.containerMenu instanceof GroundBackpackMenu, "right-click did not open ground backpack");
                GroundBackpackMenu menu = (GroundBackpackMenu) player.containerMenu;
                h.assertTrue(menu.groundSize() == 9 && menu.getSlot(0).getItem().is(Items.EMERALD), "ground menu missing emerald");
                menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
                h.assertTrue(player.getInventory().countItem(Items.EMERALD) == 3, "quick-move did not take emerald");
                h.assertTrue(!gp.isRemoved() && !Carrier.full(gp.getBackpack()), "emptied ground backpack disappeared");
                player.closeContainer();

                // Refill ground pack and verify Shift+right-click equips when back slot is free.
                gp.inventory().insertItem(0, new ItemStack(Items.GOLD_INGOT, 2), false);
                player.setShiftKeyDown(true);
                InteractionResult equipped = gp.interact(player, InteractionHand.MAIN_HAND);
                h.assertTrue(equipped.consumesAction() && gp.isRemoved(), "shift+right-click failed to equip");
                h.assertTrue(Gear.of(player).get(GearSlot.BACKPACK).is(ApocGear.PLUSH_BEAR_PACK.get())
                        && Carrier.full(Gear.of(player).get(GearSlot.BACKPACK)), "equipped pack missing contents");

                // While already wearing a backpack, Shift+right-click on a FULL ground pack must refuse pickup.
                dropAndFlush(h, player, full(ApocGear.RANDOSERU_PACK.toStack(), Items.IRON_INGOT));
                GroundBackpackEntity secondFull = h.getLevel().getEntitiesOfClass(
                        GroundBackpackEntity.class, new AABB(player.blockPosition()).inflate(4)).getFirst();
                InteractionResult refused = secondFull.interact(player, InteractionHand.MAIN_HAND);
                h.assertTrue(refused == InteractionResult.FAIL && !secondFull.isRemoved(), "full ground pack was picked up while wearing a pack");
                h.assertTrue(Gear.of(player).get(GearSlot.BACKPACK).is(ApocGear.PLUSH_BEAR_PACK.get()), "worn backpack was replaced");

                // Once emptied, Shift+right-click while wearing a backpack stows the empty pack into inventory/worn pack.
                secondFull.inventory().extractItem(0, 64, false);
                InteractionResult stowed = secondFull.interact(player, InteractionHand.MAIN_HAND);
                h.assertTrue(stowed.consumesAction() && secondFull.isRemoved(), "empty ground pack was not stowed");
                h.assertTrue(player.getInventory().countItem(ApocGear.RANDOSERU_PACK.get()) == 1, "empty randoseru not in inventory");
            } finally {
                leave(player);
            }
        });
        h.succeed();
    }

    /** Worn full backpack & rig dump atomically into containers with enough space, and refuse untouched when short by 1 slot. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void wornBackpackAndRigDumpIntoContainerAtomically(GameTestHelper h) {
        ServerPlayer player = player(h);
        try {
            Gear gear = Gear.of(player);
            ItemStack packStack = Pattern.in(ApocGear.RANDOSERU_PACK.toStack(), "yellow_cover");
            gear.set(GearSlot.BACKPACK, packStack);
            gear.carrier(Carrier.Kind.BACKPACK).setStackInSlot(0, new ItemStack(Items.ARROW, 10));
            gear.carrier(Carrier.Kind.BACKPACK).setStackInSlot(1, new ItemStack(Items.APPLE, 4));
            gear.set(GearSlot.RIG, ApocGear.D3CRM_RIG.toStack());
            gear.carrier(Carrier.Kind.RIG).setStackInSlot(0, new ItemStack(Items.ARROW, 20));
            gear.carrier(Carrier.Kind.RIG).setStackInSlot(1, new ItemStack(Items.BREAD, 5));

            // 0) A container no longer valid (broken, gone) takes nothing, as a click into it would not.
            SimpleContainer gone = new SimpleContainer(27) {
                @Override
                public boolean stillValid(Player p) {
                    return false;
                }
            };
            player.openMenu(new SimpleMenuProvider((id, inv, p) -> ChestMenu.threeRows(id, inv, gone),
                    net.minecraft.network.chat.Component.literal("gone")));
            h.assertTrue(!CarrierDump.dumpWorn(player, Carrier.Kind.BACKPACK) && gone.isEmpty() && Carrier.full(gear.get(GearSlot.BACKPACK)),
                    "dumped into a container no longer valid");
            player.closeContainer();

            // 1) Container missing 1 slot of space (needs 3 slots for emptied pack + arrows + apples, only 2 free) -> atomic refuse.
            SimpleContainer tight = new SimpleContainer(27);
            for (int i = 0; i < 25; i++) tight.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
            player.openMenu(new SimpleMenuProvider((id, inv, p) -> ChestMenu.threeRows(id, inv, tight),
                    net.minecraft.network.chat.Component.literal("tight")));
            h.assertTrue(!CarrierDump.dumpWorn(player, Carrier.Kind.BACKPACK), "dumped into container without enough space");
            h.assertTrue(Carrier.full(gear.get(GearSlot.BACKPACK)) && tight.getItem(25).isEmpty() && tight.getItem(26).isEmpty(),
                    "failed dump mutated chest or backpack");
            player.closeContainer();

            // 2) Spacious 54-slot container with existing partial arrow stack -> dumps both worn backpack & worn rig cleanly.
            SimpleContainer chest = new SimpleContainer(54);
            chest.setItem(0, new ItemStack(Items.ARROW, 5));
            player.openMenu(new SimpleMenuProvider((id, inv, p) -> ChestMenu.sixRows(id, inv, chest),
                    net.minecraft.network.chat.Component.literal("stash")));
            h.assertTrue(CarrierDump.dumpWorn(player, Carrier.Kind.BACKPACK), "backpack dump failed");
            h.assertTrue(gear.get(GearSlot.BACKPACK).isEmpty(), "worn backpack was not removed");
            h.assertTrue(CarrierDump.dumpWorn(player, Carrier.Kind.RIG), "rig dump failed");
            h.assertTrue(gear.get(GearSlot.RIG).isEmpty(), "worn rig was not removed");

            int arrows = 0, apples = 0, bread = 0, emptyPacks = 0, emptyRigs = 0;
            for (int i = 0; i < chest.getContainerSize(); i++) {
                ItemStack s = chest.getItem(i);
                if (s.is(Items.ARROW)) arrows += s.getCount();
                else if (s.is(Items.APPLE)) apples += s.getCount();
                else if (s.is(Items.BREAD)) bread += s.getCount();
                else if (s.is(ApocGear.RANDOSERU_PACK.get()) && !Carrier.full(s) && "yellow_cover".equals(Pattern.of(s))) emptyPacks++;
                else if (s.is(ApocGear.D3CRM_RIG.get()) && !Carrier.full(s)) emptyRigs++;
            }
            h.assertTrue(arrows == 35 && apples == 4 && bread == 5 && emptyPacks == 1 && emptyRigs == 1,
                    "unexpected chest contents: arrows=" + arrows + " apples=" + apples + " bread=" + bread + " packs=" + emptyPacks + " rigs=" + emptyRigs);
        } finally {
            leave(player);
        }
        h.succeed();
    }

    /** PlayerActionEvent vetoes dump_carrier, open_ground_backpack, and pickup_backpack cleanly. */
    @GameTest(template = EMPTY, batch = BATCH)
    public static void playerActionEventVetoesCarrierActions(GameTestHelper h) {
        ServerPlayer player = player(h);
        Consumer<PlayerActionEvent> veto = e -> {
            if (e.player() == player && (e.action().equals(CarrierDump.ACTION)
                    || e.action().equals(GroundBackpackEntity.OPEN_ACTION)
                    || e.action().equals(GroundBackpackEntity.PICKUP_ACTION))) {
                e.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(veto);
        try {
            Gear.of(player).set(GearSlot.RIG, full(rig(), Items.ARROW));
            SimpleContainer chest = new SimpleContainer(27);
            player.openMenu(new SimpleMenuProvider((id, inv, p) -> ChestMenu.threeRows(id, inv, chest),
                    net.minecraft.network.chat.Component.literal("chest")));
            h.assertTrue(!CarrierDump.dumpWorn(player, Carrier.Kind.RIG), "vetoed dump_carrier still ran");
            player.closeContainer();

            dropAndFlush(h, player, full(ApocGear.DAYPACK.toStack(), Items.BREAD));
            GroundBackpackEntity gp = h.getLevel().getEntitiesOfClass(
                    GroundBackpackEntity.class, new AABB(player.blockPosition()).inflate(4)).getFirst();
            player.setShiftKeyDown(false);
            h.assertTrue(gp.interact(player, InteractionHand.MAIN_HAND) == InteractionResult.FAIL
                    && !(player.containerMenu instanceof GroundBackpackMenu), "vetoed open_ground_backpack still opened");
            player.setShiftKeyDown(true);
            h.assertTrue(gp.interact(player, InteractionHand.MAIN_HAND) == InteractionResult.FAIL
                    && !gp.isRemoved(), "vetoed pickup_backpack still picked up");
            gp.discard();
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
            leave(player);
        }
        h.succeed();
    }
}
