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
import dev.apoc.ark.warehouse.Warehouse;
import dev.apoc.ark.warehouse.WarehouseMenu;
import dev.apoc.lib.event.PlayerActionEvent;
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
