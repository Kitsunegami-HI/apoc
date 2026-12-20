package dev.apoc.ark.gametest;

import dev.apoc.ark.ApocArk;
import dev.apoc.ark.ArkConfig;
import dev.apoc.ark.ArkMilestones;
import dev.apoc.ark.block.ArkBlocks;
import dev.apoc.ark.protect.ArkBuilders;
import dev.apoc.ark.ship.ArkPoint;
import dev.apoc.ark.ship.ArkState;
import dev.apoc.ark.ship.ArkTravel;
import dev.apoc.ark.ship.Safehouses;
import dev.apoc.ark.warehouse.Delivery;
import dev.apoc.ark.warehouse.DeliveryMenu;
import dev.apoc.ark.warehouse.StorageMenu;
import dev.apoc.ark.warehouse.Warehouse;
import dev.apoc.ark.warehouse.WarehouseMenu;
import dev.apoc.lib.service.CarriedSlots;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.GearQuery;
import dev.apoc.lib.service.SafehouseQuery;
import dev.apoc.lib.service.Wallet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * The warehouse, its cabinet and the delivery machine (#184), in batch {@value ArkDimensionTests#SHIP}: the nether is
 * the ark, with the placeholder hull; the overworld is the surface, where each test stands. There is no apoc-facility
 * and no apoc-trade here: a test brings its own safehouses, wallet or config, and takes them away in the same tick, so
 * the batch's other tests never see them.
 */
@GameTestHolder(ApocArk.MODID)
@PrefixGameTestTemplate(false)
public final class WarehouseTests {
    private static final String ROOM = "gametest/room";
    private static final BlockPos AT = new BlockPos(3, 1, 4);
    /** The menus' slots after their own: the inventory's three rows, then the hotbar. */
    private static final int AFTER_WAREHOUSE = Warehouse.MAX_SLOTS + 27, AFTER_MACHINE = DeliveryMenu.SLOTS + 27;

    private WarehouseTests() {}

    /** A survival player in the test's room on the surface, by {@link #AT}. */
    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), p -> {});
        Vec3 at = h.absoluteVec(new Vec3(3.5, 1, 2.5));
        player.teleportTo(at.x, at.y, at.z);
        return player;
    }

    private static void use(ServerPlayer player, BlockPos pos) {
        player.gameMode.useItemOn(player, player.serverLevel(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
    }

    /** {@code player} uses a {@code block} put at {@link #AT}. */
    private static void use(GameTestHelper h, ServerPlayer player, Block block) {
        h.setBlock(AT, block);
        use(player, h.absolutePos(AT));
    }

    private static DeliveryMenu machine(GameTestHelper h, ServerPlayer player) {
        use(h, player, ArkBlocks.DELIVERY_MACHINE.get());
        h.assertTrue(player.containerMenu instanceof DeliveryMenu, "the delivery machine did not open");
        return (DeliveryMenu) player.containerMenu;
    }

    /** Gives {@code player} each of {@code stacks} in the hotbar and shift-clicks it into the machine; then sends. */
    private static Delivery.Outcome send(GameTestHelper h, ServerPlayer player, ItemStack... stacks) {
        DeliveryMenu menu = machine(h, player);
        for (int i = 0; i < stacks.length; i++) {
            player.getInventory().setItem(0, stacks[i]);
            menu.clicked(AFTER_MACHINE, 0, ClickType.QUICK_MOVE, player);
        }
        menu.clickMenuButton(player, DeliveryMenu.SEND);
        return menu.outcome();
    }

    private static int count(Warehouse warehouse, Item item) {
        int n = 0;
        for (int i = 0; i < warehouse.getSlots(); i++) {
            if (warehouse.getStackInSlot(i).is(item)) n += warehouse.getStackInSlot(i).getCount();
        }
        return n;
    }

    /** Fills every slot of {@code player}'s warehouse but the first {@code free} with cobblestone. */
    private static void fill(ServerPlayer player, int free) {
        for (int i = free; i < Warehouse.MAX_SLOTS; i++) Warehouse.of(player).setStackInSlot(i, new ItemStack(Items.COBBLESTONE, 64));
    }

    /** One safehouse, at {@code generator}, reaching 5 blocks; none if that is null. */
    private static SafehouseQuery safehouse(@Nullable BlockPos generator) {
        return new SafehouseQuery() {
            @Override
            public List<Safehouse> active(ServerLevel level) {
                return generator == null ? List.of() : List.of(new Safehouse(generator, 5));
            }

            @Override
            public boolean hit(ServerLevel level, BlockPos at, float damage, @Nullable Entity by) {
                return false;
            }
        };
    }

    /** A purse with {@code money} in it. */
    private static final class Purse implements Wallet {
        long money;

        Purse(long money) {
            this.money = money;
        }

        @Override
        public long balance(UUID player) {
            return money;
        }

        @Override
        public boolean withdraw(UUID player, long amount, ResourceLocation reason) {
            if (amount > money) return false;
            money -= amount;
            return true;
        }

        @Override
        public boolean deposit(UUID player, long amount, ResourceLocation reason) {
            money += amount;
            return true;
        }
    }

    // ---- The warehouse

    /** The hull's cabinet opens for anyone aboard; each finds their own things, and nobody else's. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void everyoneHasTheirOwnWarehouse(GameTestHelper h) {
        ArkState.Spot arrivals = ArkState.get(h.getLevel().getServer()).spot(ArkPoint.ARRIVALS).orElseThrow();
        ServerPlayer one = player(h), other = player(h);
        List<BlockPos> cabinets = new ArrayList<>();
        for (ServerPlayer player : List.of(one, other)) {
            h.assertFalse(ArkBuilders.isBuilder(player), "the test player is a builder");
            ArkTravel.bringAboard(player, arrivals, ApocArk.id("gametest"));
            player.teleportTo(arrivals.pos().getX() + 0.5, arrivals.pos().getY(), arrivals.pos().getZ() + 1.5);
        }
        for (BlockPos p : BlockPos.betweenClosed(arrivals.pos().offset(-4, 0, -4), arrivals.pos().offset(4, 3, 4))) {
            if (one.level().getBlockState(p).is(ArkBlocks.WAREHOUSE_CABINET.get())) cabinets.add(p.immutable());
        }
        h.assertTrue(cabinets.size() == 1, "the arrivals hall has cabinets at " + cabinets);
        use(one, cabinets.getFirst());
        h.assertTrue(one.containerMenu instanceof WarehouseMenu, "the cabinet aboard did not open for a non-builder");
        one.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 5));
        one.containerMenu.clicked(AFTER_WAREHOUSE, 0, ClickType.QUICK_MOVE, one);
        h.assertTrue(count(Warehouse.of(one), Items.DIAMOND) == 5 && !one.getInventory().contains(new ItemStack(Items.DIAMOND)),
                "the diamonds did not move into the warehouse");
        use(other, cabinets.getFirst());
        h.assertTrue(other.containerMenu instanceof WarehouseMenu && other.containerMenu.slots.subList(0, Warehouse.MAX_SLOTS).stream().noneMatch(s -> s.hasItem()),
                "another player finds something in their warehouse");
        one.closeContainer();
        use(one, cabinets.getFirst());
        one.containerMenu.clicked(0, 0, ClickType.QUICK_MOVE, one);
        h.assertTrue(count(Warehouse.of(one), Items.DIAMOND) == 0 && one.getInventory().countItem(Items.DIAMOND) == 5,
                "the diamonds did not come back out of the warehouse");
        TestPlayers.leave(one);
        TestPlayers.leave(other);
        h.succeed();
    }

    /** Death, changing dimension and being saved and loaded leave what is in the warehouse there, all of it and once. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theWarehouseOutlastsDeathTravelAndRestarts(GameTestHelper h) {
        ServerPlayer player = player(h);
        Warehouse.of(player).setStackInSlot(7, new ItemStack(Items.DIAMOND, 5));
        ArkTravel.bringAboard(player, ArkState.get(h.getLevel().getServer()).spot(ArkPoint.ARRIVALS).orElseThrow(), ApocArk.id("gametest"));
        h.assertTrue(count(Warehouse.of(player), Items.DIAMOND) == 5, "changing dimension left " + count(Warehouse.of(player), Items.DIAMOND) + " of 5");
        ServerPlayer back = player.server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
        h.assertTrue(back != player && count(Warehouse.of(back), Items.DIAMOND) == 5, "death left " + count(Warehouse.of(back), Items.DIAMOND) + " of 5");
        CompoundTag saved = back.saveWithoutId(new CompoundTag());
        saved.remove("UUID");
        TestPlayers.leave(back);
        ServerPlayer loaded = TestPlayers.join(h.getLevel(), p -> p.load(saved));
        h.assertTrue(Warehouse.of(loaded).getStackInSlot(7).is(Items.DIAMOND) && count(Warehouse.of(loaded), Items.DIAMOND) == 5,
                "saved and loaded, " + count(Warehouse.of(loaded), Items.DIAMOND) + " of 5 are left");
        TestPlayers.leave(loaded);
        h.succeed();
    }

    /** On the surface a cabinet opens in a safehouse that is on, and shuts when it falls; nowhere else. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void onTheSurfaceACabinetOpensInSafehouses(GameTestHelper h) {
        ServerPlayer player = player(h);
        use(h, player, ArkBlocks.WAREHOUSE_CABINET.get());
        h.assertFalse(player.containerMenu instanceof WarehouseMenu, "a cabinet on the surface opened");
        try {
            Safehouses.setTestQuery(safehouse(h.absolutePos(AT).offset(0, 0, 6)));
            use(h, player, ArkBlocks.WAREHOUSE_CABINET.get());
            h.assertFalse(player.containerMenu instanceof WarehouseMenu, "a cabinet outside the safehouse opened");
            Safehouses.setTestQuery(safehouse(h.absolutePos(AT).offset(0, 0, 5)));
            use(h, player, ArkBlocks.WAREHOUSE_CABINET.get());
            h.assertTrue(player.containerMenu instanceof WarehouseMenu && player.containerMenu.stillValid(player), "a cabinet in a safehouse did not open");
            Safehouses.setTestQuery(safehouse(null));
            h.assertFalse(player.containerMenu.stillValid(player), "the cabinet stayed open when the safehouse fell");
            Safehouses.setTestQuery(safehouse(h.absolutePos(AT)));
            h.assertTrue(player.containerMenu.stillValid(player), "the cabinet is shut in a safehouse");
            player.setHealth(0);
            h.assertFalse(player.containerMenu.stillValid(player), "the cabinet stayed open for a dead player");
            player.setHealth(20);
        } finally {
            Safehouses.setTestQuery(null);
        }
        TestPlayers.leave(player);
        h.succeed();
    }

    /** What holds things goes into neither the warehouse nor the machine. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void nothingThatHoldsThingsGoesIn(GameTestHelper h) {
        ServerPlayer player = player(h);
        for (Item item : List.of(Items.SHULKER_BOX, Items.BUNDLE)) {
            h.assertTrue(send(h, player, new ItemStack(item)) == Delivery.Outcome.NONE && player.getInventory().getItem(0).is(item),
                    "the machine took " + item);
            h.assertFalse(Warehouse.of(player).isItemValid(0, new ItemStack(item)), "the warehouse takes " + item);
        }
        TestPlayers.leave(player);
        h.succeed();
    }

    /** The config's slots are the ones in use; what lies past them stays there, out of reach. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theWarehouseHasAsManySlotsAsTheConfigSays(GameTestHelper h) {
        ServerPlayer player = player(h);
        Warehouse.of(player).setStackInSlot(9, new ItemStack(Items.DIAMOND, 5));
        try {
            ArkConfig.overrideStorage(new ArkConfig.Storage(9, 0));
            Safehouses.setTestQuery(safehouse(h.absolutePos(AT)));
            use(h, player, ArkBlocks.WAREHOUSE_CABINET.get());
            player.containerMenu.clicked(9, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(count(Warehouse.of(player), Items.DIAMOND) == 5, "a slot out of use gave up what is in it");
            for (int i = 0; i < 10; i++) {
                player.getInventory().setItem(0, new ItemStack(i == 9 ? Items.DIAMOND : Items.COBBLESTONE, 59));
                player.containerMenu.clicked(AFTER_WAREHOUSE, 0, ClickType.QUICK_MOVE, player);
                if (i < 9) Warehouse.of(player).getStackInSlot(i).setCount(64);
            }
            h.assertTrue(player.getInventory().getItem(0).getCount() == 59 && count(Warehouse.of(player), Items.DIAMOND) == 5,
                    "with the 9 slots in use full, something more went in");
            player.closeContainer();
            h.assertTrue(send(h, player, player.getInventory().getItem(0)) == Delivery.Outcome.NO_ROOM, "the machine sent to a full warehouse");
        } finally {
            Safehouses.setTestQuery(null);
            ArkConfig.overrideStorage(null);
        }
        TestPlayers.leave(player);
        h.succeed();
    }

    // ---- The rig and the backpack the player wears (lib 1.39.0 CarriedSlots; apoc-gear is stood in for)

    /** {@code player} opens the warehouse at a cabinet in a safehouse that is on. */
    private static WarehouseMenu warehouse(GameTestHelper h, ServerPlayer player) {
        Safehouses.setTestQuery(safehouse(h.absolutePos(AT)));
        use(h, player, ArkBlocks.WAREHOUSE_CABINET.get());
        h.assertTrue(player.containerMenu instanceof WarehouseMenu, "the warehouse did not open");
        return (WarehouseMenu) player.containerMenu;
    }

    private static int active(AbstractContainerMenu menu, int from, int to) {
        int n = 0;
        for (int i = from; i < to; i++) if (menu.getSlot(i).isActive()) n++;
        return n;
    }

    private static boolean holds(ItemStack stack, Item item, int count) {
        return stack.is(item) && stack.getCount() == count;
    }

    /** Drags what is on the cursor over {@code slots} with the left button, shared out. */
    private static void drag(AbstractContainerMenu menu, ServerPlayer player, int... slots) {
        menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(0, 0), ClickType.QUICK_CRAFT, player);
        for (int slot : slots) menu.clicked(slot, AbstractContainerMenu.getQuickcraftMask(1, 0), ClickType.QUICK_CRAFT, player);
        menu.clicked(-999, AbstractContainerMenu.getQuickcraftMask(2, 0), ClickType.QUICK_CRAFT, player);
    }

    /**
     * The warehouse and the delivery machine have the rig's and the backpack's slots after the inventory's, as many in use
     * as they have, in a column right of the warehouse; the client's menu, made from the type alone, the same. Without
     * apoc-gear, or with nothing worn, none are in use and the screen is as wide as before.
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theWarehouseShowsTheRigAndTheBackpack(GameTestHelper h) {
        ServerPlayer bare = player(h), player = player(h);
        try {
            WarehouseMenu menu = warehouse(h, bare);
            CarriedSlots carried = menu.carried();
            h.assertTrue(menu.slots.size() == Warehouse.MAX_SLOTS + 36 + GearQuery.MAX_RIG + GearQuery.MAX_BACKPACK && carried.rig == Warehouse.MAX_SLOTS + 36
                    && carried.end == menu.slots.size(), "the warehouse has " + menu.slots.size() + " slots, the carriers' from " + carried.rig);
            h.assertTrue(active(menu, carried.rig, carried.end) == 0 && carried.width == 0 && carried.menuWidth(StorageMenu.WIDTH) == StorageMenu.WIDTH,
                    "without apoc-gear the warehouse shows carriers");
            bare.closeContainer();
            StandInGear stand = StandInGear.install();
            stand.carrying(player, 8, 18);
            menu = warehouse(h, player);
            carried = menu.carried();
            h.assertTrue(active(menu, carried.rig, carried.pack) == 8 && active(menu, carried.pack, carried.end) == 18, "slots in use: "
                    + active(menu, carried.rig, carried.pack) + " of the rig's 8, " + active(menu, carried.pack, carried.end) + " of the backpack's 18");
            int x = StorageMenu.WIDTH + CarriedSlots.COLUMN_GAP + 1;
            h.assertTrue(menu.getSlot(carried.rig).x == x && menu.getSlot(carried.rig + 4).y == menu.getSlot(carried.rig).y + 18 && menu.getSlot(carried.pack).x == x
                    && menu.getSlot(carried.pack + 9).y == menu.getSlot(carried.pack).y + 18, "the column is not right of the warehouse");
            h.assertTrue(carried.menuWidth(StorageMenu.WIDTH) == x - 1 + 9 * 18, "the screen is " + carried.menuWidth(StorageMenu.WIDTH) + " wide");
            AbstractContainerMenu client = StorageMenu.WAREHOUSE.get().create(99, player.getInventory());
            h.assertTrue(client.slots.size() == menu.slots.size() && active(client, carried.rig, carried.end) == 26, "the client's warehouse has "
                    + client.slots.size() + " slots, " + active(client, carried.rig, carried.end) + " of the carriers' in use");
            player.closeContainer();
            DeliveryMenu machine = machine(h, player);
            h.assertTrue(machine.carried().rig == DeliveryMenu.SLOTS + 36 && active(machine, machine.carried().rig, machine.carried().end) == 26,
                    "the delivery machine shows " + active(machine, machine.carried().rig, machine.carried().end) + " of the carriers' slots");
            player.closeContainer();
            stand.carrying(player, 0, 0);
            menu = warehouse(h, player);
            h.assertTrue(active(menu, menu.carried().rig, menu.carried().end) == 0 && menu.carried().width == 0, "with nothing worn it shows carriers");
        } finally {
            StandInGear.remove();
            Safehouses.setTestQuery(null);
            TestPlayers.leave(bare);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /**
     * Shift-click out of the warehouse goes as a pickup does: stacks of it topped up first (the inventory's, the rig's,
     * the backpack's), then the first empty slot (the inventory's, the rig's, the backpack's); out of the rig or the
     * backpack it goes into the warehouse. By hand too: dragged over two backpack slots, clicked into the rig, and back.
     */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void thingsMoveBetweenTheWarehouseAndTheRigAndBackpack(GameTestHelper h) {
        ServerPlayer player = player(h);
        StandInGear stand = StandInGear.install();
        try {
            stand.carrying(player, 4, 9);
            ItemStackHandler rig = stand.inside(player, GearQuery.RIG), pack = stand.inside(player, GearQuery.BACKPACK);
            for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
            rig.setStackInSlot(1, new ItemStack(Items.ARROW, 50));
            pack.setStackInSlot(3, new ItemStack(Items.ARROW, 10));
            Warehouse warehouse = Warehouse.of(player);
            warehouse.setStackInSlot(0, new ItemStack(Items.ARROW, 20));
            warehouse.setStackInSlot(1, new ItemStack(Items.BREAD, 64));
            WarehouseMenu menu = warehouse(h, player);
            CarriedSlots carried = menu.carried();

            menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(rig.getStackInSlot(1), Items.ARROW, 64) && holds(pack.getStackInSlot(3), Items.ARROW, 16) && warehouse.getStackInSlot(0).isEmpty(),
                    "the arrows went " + rig.getStackInSlot(1) + ", " + pack.getStackInSlot(3));
            menu.clicked(1, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(rig.getStackInSlot(0), Items.BREAD, 64) && warehouse.getStackInSlot(1).isEmpty(), "with the pockets full the bread went to "
                    + rig.getStackInSlot(0));
            player.getInventory().setItem(30, ItemStack.EMPTY);
            warehouse.setStackInSlot(2, new ItemStack(Items.FLINT, 5));
            menu.clicked(2, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(player.getInventory().getItem(30), Items.FLINT, 5), "the flint went past the empty pocket");

            menu.clicked(carried.rig + 1, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(warehouse.getStackInSlot(0), Items.ARROW, 64) && rig.getStackInSlot(1).isEmpty(), "out of the rig: " + warehouse.getStackInSlot(0));
            menu.clicked(carried.pack + 3, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(warehouse.getStackInSlot(1), Items.ARROW, 16) && pack.getStackInSlot(3).isEmpty(), "out of the backpack: " + warehouse.getStackInSlot(1));

            menu.clicked(1, 0, ClickType.PICKUP, player);
            drag(menu, player, carried.pack, carried.pack + 1);
            h.assertTrue(holds(pack.getStackInSlot(0), Items.ARROW, 8) && holds(pack.getStackInSlot(1), Items.ARROW, 8) && menu.getCarried().isEmpty(),
                    "dragged over two backpack slots: " + pack.getStackInSlot(0) + ", " + pack.getStackInSlot(1));
            menu.clicked(carried.pack, 0, ClickType.PICKUP, player);
            menu.clicked(carried.rig + 2, 0, ClickType.PICKUP, player);
            h.assertTrue(holds(rig.getStackInSlot(2), Items.ARROW, 8) && menu.getCarried().isEmpty(), "clicked into the rig: " + rig.getStackInSlot(2));
            menu.clicked(carried.rig + 2, 0, ClickType.PICKUP, player);
            menu.clicked(5, 0, ClickType.PICKUP, player);
            h.assertTrue(holds(warehouse.getStackInSlot(5), Items.ARROW, 8) && rig.getStackInSlot(2).isEmpty(), "clicked back into the warehouse: "
                    + warehouse.getStackInSlot(5));
            menu.setCarried(new ItemStack(Items.SHULKER_BOX));
            menu.clicked(carried.pack + 2, 0, ClickType.PICKUP, player);
            h.assertTrue(pack.getStackInSlot(2).isEmpty() && menu.getCarried().is(Items.SHULKER_BOX), "a shulker box went into the backpack");
            menu.setCarried(ItemStack.EMPTY);
        } finally {
            StandInGear.remove();
            Safehouses.setTestQuery(null);
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    /** What is in the backpack goes into the delivery machine by shift-click, and is sent from there. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void theBackpackFillsTheDeliveryMachine(GameTestHelper h) {
        ServerPlayer player = player(h);
        StandInGear stand = StandInGear.install();
        try {
            stand.carrying(player, 0, 9);
            ItemStackHandler pack = stand.inside(player, GearQuery.BACKPACK);
            pack.setStackInSlot(4, new ItemStack(Items.DIAMOND, 5));
            DeliveryMenu menu = machine(h, player);
            menu.clicked(menu.carried().pack + 4, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(holds(menu.getSlot(0).getItem(), Items.DIAMOND, 5) && pack.getStackInSlot(4).isEmpty(), "the diamonds did not go into the machine");
            menu.clickMenuButton(player, DeliveryMenu.SEND);
            h.assertTrue(menu.outcome() == Delivery.Outcome.SENT && count(Warehouse.of(player), Items.DIAMOND) == 5, "the diamonds were not sent: " + menu.outcome());
        } finally {
            StandInGear.remove();
            TestPlayers.leave(player);
        }
        h.succeed();
    }

    // ---- The delivery machine

    /** With no wallet about, sending is free, and works wherever the machine stands: here, out on the surface. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void withoutMoneySendingIsFree(GameTestHelper h) {
        ServerPlayer player = player(h);
        h.assertFalse(TestPlayers.has(player, ArkMilestones.DELIVERY), "a milestone before anything was sent");
        h.assertTrue(send(h, player, new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.GOLD_INGOT, 3)) == Delivery.Outcome.SENT, "nothing was sent");
        h.assertTrue(TestPlayers.has(player, ArkMilestones.DELIVERY), "no milestone for what was sent");
        Warehouse warehouse = Warehouse.of(player);
        h.assertTrue(count(warehouse, Items.DIAMOND) == 5 && count(warehouse, Items.GOLD_INGOT) == 3, "what was sent is not in the warehouse");
        player.closeContainer();
        h.assertTrue(player.getInventory().isEmpty(), "the player has something they sent, too");
        TestPlayers.leave(player);
        h.succeed();
    }

    /** It costs so much a stack; without the money nothing goes, and what was in the machine comes back. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void sendingIsPaidForByTheStack(GameTestHelper h) {
        ServerPlayer player = player(h);
        Purse purse = new Purse(99);
        try {
            ArkConfig.overrideStorage(new ArkConfig.Storage(Warehouse.MAX_SLOTS, 30));
            Delivery.setTestWallet(purse);
            h.assertTrue(send(h, player, new ItemStack(Items.DIAMOND, 64), new ItemStack(Items.DIAMOND, 1)) == Delivery.Outcome.SENT && purse.money == 39,
                    "two stacks at 30 left " + purse.money + " of 99");
            player.closeContainer();
            h.assertTrue(send(h, player, new ItemStack(Items.GOLD_INGOT, 3), new ItemStack(Items.IRON_INGOT, 3)) == Delivery.Outcome.CANNOT_PAY && purse.money == 39,
                    "two stacks at 30 were sent for 39");
            h.assertTrue(count(Warehouse.of(player), Items.GOLD_INGOT) == 0, "gold nobody paid for was sent");
            player.closeContainer();
            h.assertTrue(player.getInventory().countItem(Items.GOLD_INGOT) == 3 && player.getInventory().countItem(Items.IRON_INGOT) == 3,
                    "what was not sent did not come back");
        } finally {
            Delivery.setTestWallet(null);
            ArkConfig.overrideStorage(null);
        }
        TestPlayers.leave(player);
        h.succeed();
    }

    /** With no room for all of it, none of it goes, no money is taken and nothing is lost. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void withoutRoomNothingIsSent(GameTestHelper h) {
        ServerPlayer player = player(h);
        fill(player, 1);
        Purse purse = new Purse(1000);
        try {
            Delivery.setTestWallet(purse);
            h.assertTrue(send(h, player, new ItemStack(Items.DIAMOND, 5), new ItemStack(Items.GOLD_INGOT, 3)) == Delivery.Outcome.NO_ROOM,
                    "two stacks went into one slot");
            h.assertTrue(purse.money == 1000 && Warehouse.of(player).getStackInSlot(0).isEmpty(), "a delivery with no room for it half went");
            player.closeContainer();
            h.assertTrue(player.getInventory().countItem(Items.DIAMOND) == 5 && player.getInventory().countItem(Items.GOLD_INGOT) == 3,
                    "what was not sent did not come back");
            player.getInventory().clearContent();
            h.assertTrue(send(h, player, new ItemStack(Items.DIAMOND, 5)) == Delivery.Outcome.SENT && purse.money < 1000, "one stack did not go into one slot");
        } finally {
            Delivery.setTestWallet(null);
        }
        TestPlayers.leave(player);
        h.succeed();
    }

    /** Another mod (a downed player's rules) refuses the delivery through {@link PlayerActionEvent}. */
    @GameTest(template = ROOM, batch = ArkDimensionTests.SHIP)
    public static void aDeliveryCanBeRefused(GameTestHelper h) {
        ServerPlayer player = player(h);
        Consumer<PlayerActionEvent> veto = e -> {
            if (e.player() == player && e.action().equals(Delivery.ACTION)) e.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(veto);
        try {
            h.assertTrue(send(h, player, new ItemStack(Items.DIAMOND, 5)) == Delivery.Outcome.REFUSED, "a refused delivery went ahead");
            h.assertFalse(TestPlayers.has(player, ArkMilestones.DELIVERY), "a milestone for a refused delivery");
            h.assertTrue(count(Warehouse.of(player), Items.DIAMOND) == 0, "a refused delivery reached the warehouse");
        } finally {
            NeoForge.EVENT_BUS.unregister(veto);
        }
        TestPlayers.leave(player);
        h.succeed();
    }
}
