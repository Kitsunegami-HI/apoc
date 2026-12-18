package dev.apoc.optics.gametest;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.LampQuery;
import dev.apoc.lib.service.MountQuery;
import dev.apoc.optics.ApocOptics;
import dev.apoc.optics.device.Batteries;
import dev.apoc.optics.device.Carried;
import dev.apoc.optics.device.DeviceItem;
import dev.apoc.optics.device.Devices;
import dev.apoc.optics.device.Kind;
import dev.apoc.optics.device.Mounted;
import dev.apoc.optics.device.Switches;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.ItemStackedOnOtherEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.StackCopySlot;

/** Devices put on, mounted, charged, turned on and run down. In these tests flint is a battery, and a crossbow a gun. */
@GameTestHolder(ApocOptics.MODID)
@PrefixGameTestTemplate(false)
public final class OpticsGameTests {
    /** Of the player's inventory menu: the helmet's slot, and the first of its three rows. */
    private static final int HELMET = 5, ROW = 9;
    private static final int LEFT = 0, RIGHT = 1;

    private OpticsGameTests() {}

    // --- worn and mounted

    /** Each for the head goes on it by a click of its own, and by what puts armour on. */
    @GameTest(template = "gametest/empty")
    public static void theyGoOnTheHead(GameTestHelper h) {
        Player player = player(h);
        for (var device : ApocOptics.DEVICES) {
            ItemStack stack = device.toStack();
            boolean head = device != ApocOptics.FLASHLIGHT && device != ApocOptics.WEAPON_LIGHT;
            h.assertTrue(stack.canEquip(EquipmentSlot.HEAD, player) == head, device.getId() + " goes on the head, or not");
            h.assertTrue(stack.getAttributeModifiers().modifiers().isEmpty() && stack.getMaxStackSize() == 1, device.getId() + " is armour, or stacks");
            if (!head) continue;
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            stack.use(h.getLevel(), player, InteractionHand.MAIN_HAND);
            h.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD).is(device), device.getId() + " was not put on: there is " + player.getItemBySlot(EquipmentSlot.HEAD));
        }
        player.getInventory().setItem(ROW, ApocOptics.QUAD.toStack());
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        player.inventoryMenu.clicked(ROW, LEFT, ClickType.QUICK_MOVE, player);
        h.assertTrue(player.getItemBySlot(EquipmentSlot.HEAD).is(ApocOptics.QUAD), "shift-click did not put it on");
        h.succeed();
    }

    /** Right-clicked on a helmet it is on that; with nothing in hand, off again, as it was. */
    @GameTest(template = "gametest/empty")
    public static void itIsMountedAndTakenOff(GameTestHelper h) {
        Player player = player(h);
        for (int slot : new int[] {HELMET, ROW}) {
            player.inventoryMenu.getSlot(slot).set(new ItemStack(Items.IRON_HELMET));
            carry(player, with(device(ApocOptics.QUAD, true), 0.4F));
            click(player, slot, RIGHT);
            ItemStack helmet = player.inventoryMenu.getSlot(slot).getItem();
            h.assertTrue(helmet.is(Items.IRON_HELMET) && carried(player).isEmpty(), "in slot " + slot + " is " + helmet + ", on the cursor " + carried(player));
            h.assertTrue(Devices.in(helmet).is(ApocOptics.QUAD), "on the helmet is " + Devices.in(helmet));
            click(player, slot, RIGHT);
            h.assertTrue(!player.inventoryMenu.getSlot(slot).getItem().has(ApocOptics.MOUNTED), "it is on the helmet yet");
            h.assertTrue(carried(player).is(ApocOptics.QUAD) && Devices.on(carried(player)) && Devices.charge(carried(player)) == 0.4F, "it came off as " + carried(player));
        }
        h.succeed();
    }

    /** One right-clicked on a helmet that has one changes places with it. */
    @GameTest(template = "gametest/empty")
    public static void twoChangePlaces(GameTestHelper h) {
        Player player = player(h);
        player.getInventory().setItem(ROW, helmet(ApocOptics.QUAD.toStack()));
        carry(player, ApocOptics.THERMAL.toStack());
        click(player, ROW, RIGHT);
        h.assertTrue(Devices.in(player.getInventory().getItem(ROW)).is(ApocOptics.THERMAL) && carried(player).is(ApocOptics.QUAD), "there is "
                + Devices.in(player.getInventory().getItem(ROW)) + " on it, and " + carried(player) + " on the cursor");
        h.succeed();
    }

    /** A left click is what it ever was; so is a right click with what cannot be mounted, or on what it cannot be mounted on. */
    @GameTest(template = "gametest/empty")
    public static void otherClicksAreAsEver(GameTestHelper h) {
        Player player = player(h);
        leavesAlone(h, player, ApocOptics.QUAD, new ItemStack(Items.IRON_HELMET), LEFT);
        leavesAlone(h, player, ApocOptics.FLASHLIGHT, new ItemStack(Items.IRON_HELMET), RIGHT);
        leavesAlone(h, player, Items.STICK, new ItemStack(Items.IRON_HELMET), RIGHT);
        leavesAlone(h, player, ApocOptics.WEAPON_LIGHT, new ItemStack(Items.IRON_HELMET), RIGHT);
        leavesAlone(h, player, ApocOptics.WEAPON_LIGHT, new ItemStack(Items.BOW), RIGHT);
        leavesAlone(h, player, ApocOptics.WEAPON_LIGHT, new ItemStack(Items.CROSSBOW), LEFT);
        leavesAlone(h, player, ApocOptics.FLASHLIGHT, new ItemStack(Items.CROSSBOW), RIGHT);
        leavesAlone(h, player, ApocOptics.QUAD, new ItemStack(Items.CROSSBOW), RIGHT);
        leavesAlone(h, player, ApocOptics.QUAD, new ItemStack(Items.IRON_CHESTPLATE), RIGHT);
        leavesAlone(h, player, ApocOptics.QUAD, new ItemStack(Items.CARVED_PUMPKIN), RIGHT); // of which there can be many
        leavesAlone(h, player, ApocOptics.QUAD, ApocOptics.THERMAL.toStack(), RIGHT);
        player.getInventory().setItem(ROW, helmet(ApocOptics.QUAD.toStack()));
        carry(player, ItemStack.EMPTY);
        click(player, ROW, LEFT);
        h.assertTrue(carried(player).is(Items.IRON_HELMET) && Devices.in(carried(player)).is(ApocOptics.QUAD), "a helmet picked up is " + carried(player));
        h.succeed();
    }

    private static void leavesAlone(GameTestHelper h, Player player, ItemLike carried, ItemStack on, int button) {
        ItemStack before = on.copy();
        player.getInventory().setItem(ROW, on);
        carry(player, new ItemStack(carried));
        click(player, ROW, button);
        h.assertTrue(ItemStack.matches(carried(player), before) && player.getInventory().getItem(ROW).is(carried.asItem()), carried + " on " + before + " did not change places with it");
    }

    /** In a slot too that gives out a copy of what is in it each time it is asked. */
    @GameTest(template = "gametest/empty")
    public static void itIsMountedInAnySlot(GameTestHelper h) {
        Player player = player(h);
        ItemStack[] inside = {new ItemStack(Items.IRON_HELMET)};
        Slot slot = new StackCopySlot(0, 0, 0) {
            @Override
            protected ItemStack getStackCopy() {
                return inside[0].copy();
            }

            @Override
            protected void setStackCopy(ItemStack stack) {
                inside[0] = stack.copy();
            }
        };
        ItemStack[] cursor = {ApocOptics.QUAD.toStack()};
        SlotAccess access = SlotAccess.of(() -> cursor[0], stack -> cursor[0] = stack);
        boolean done = NeoForge.EVENT_BUS.post(new ItemStackedOnOtherEvent(cursor[0], slot.getItem(), slot, ClickAction.SECONDARY, player, access)).isCanceled();
        h.assertTrue(done && cursor[0].isEmpty() && Devices.in(inside[0]).is(ApocOptics.QUAD), "in it is " + inside[0] + ", on the cursor " + cursor[0]);
        h.succeed();
    }

    /** A weapon light goes on a gun and off again, and changes places with another; a battery charges it there. */
    @GameTest(template = "gametest/empty")
    public static void aGunTakesAWeaponLight(GameTestHelper h) {
        Player player = player(h);
        player.getInventory().setItem(ROW, new ItemStack(Items.CROSSBOW));
        carry(player, with(device(ApocOptics.WEAPON_LIGHT, true), 0.4F));
        click(player, ROW, RIGHT);
        ItemStack gun = player.getInventory().getItem(ROW);
        h.assertTrue(gun.is(Items.CROSSBOW) && Devices.in(gun).is(ApocOptics.WEAPON_LIGHT) && carried(player).isEmpty(), "there is " + gun + " with " + Devices.in(gun) + ", on the cursor " + carried(player));
        carry(player, with(ApocOptics.WEAPON_LIGHT.toStack(), 0.8F));
        click(player, ROW, RIGHT);
        h.assertTrue(Devices.charge(Devices.in(gun)) == 0.8F && Devices.charge(carried(player)) == 0.4F && Devices.on(carried(player)), "they did not change places");
        carry(player, new ItemStack(Items.FLINT, 2));
        click(player, ROW, RIGHT);
        h.assertTrue(Devices.charge(Devices.in(gun)) == 1 && carried(player).getCount() == 1, "on the gun it has " + Devices.charge(Devices.in(gun)) + ", and there are " + carried(player));
        carry(player, ItemStack.EMPTY);
        click(player, ROW, RIGHT);
        h.assertTrue(carried(player).is(ApocOptics.WEAPON_LIGHT) && ItemStack.matches(gun, new ItemStack(Items.CROSSBOW)), "off came " + carried(player) + ", and left is " + gun);
        h.succeed();
    }

    /** A helmet with one mounted protects as it did. */
    @GameTest(template = "gametest/empty")
    public static void theHelmetKeepsItsArmour(GameTestHelper h) {
        Husk plain = husk(h, new ItemStack(Items.DIAMOND_HELMET)), mounted = husk(h, mounted(Items.DIAMOND_HELMET, device(ApocOptics.QUAD, true)));
        h.runAfterDelay(5, () -> {
            h.assertTrue(mounted.getArmorValue() == plain.getArmorValue() && mounted.getArmorValue() >= 3, "it protects " + mounted.getArmorValue() + ", not " + plain.getArmorValue());
            h.succeed();
        });
    }

    private static Husk husk(GameTestHelper h, ItemStack helmet) {
        Husk husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1));
        husk.setNoGravity(true);
        husk.setItemSlot(EquipmentSlot.HEAD, helmet);
        return husk;
    }

    /** As the design doc gives one by command; and saved and read again it is the same. */
    @GameTest(template = "gametest/empty")
    public static void itCanBeGivenAndSaved(GameTestHelper h) {
        ItemStack helmet;
        try {
            ItemParser.ItemResult read = new ItemParser(h.getLevel().registryAccess())
                    .parse(new StringReader("iron_helmet[apoc_optics:mounted={id:\"apoc_optics:quad\",components:{\"apoc_optics:charge\":0.5}}]"));
            helmet = new ItemStack(read.item(), 1, read.components());
        } catch (CommandSyntaxException e) {
            h.fail(e.getMessage());
            return;
        }
        h.assertTrue(Devices.in(helmet).is(ApocOptics.QUAD) && Devices.charge(Devices.in(helmet)) == 0.5F, "given is " + Devices.in(helmet));
        ItemStack again = ItemStack.parseOptional(h.getLevel().registryAccess(), (net.minecraft.nbt.CompoundTag) helmet.save(h.getLevel().registryAccess()));
        h.assertTrue(ItemStack.matches(helmet, again) && !ItemStack.matches(helmet, helmet(ApocOptics.QUAD.toStack())), "saved and read it is " + again);
        h.succeed();
    }

    // --- batteries

    /** A battery fills it, whatever it had left, and is used up; on a device and on a helmet with one. */
    @GameTest(template = "gametest/empty")
    public static void aBatteryFillsIt(GameTestHelper h) {
        Player player = player(h);
        carry(player, new ItemStack(Items.FLINT, 3));
        player.getInventory().setItem(ROW, with(ApocOptics.FLASHLIGHT.toStack(), 0.7F));
        player.getInventory().setItem(ROW + 1, helmet(with(ApocOptics.QUAD.toStack(), 0)));
        click(player, ROW, RIGHT);
        h.assertTrue(Devices.charge(player.getInventory().getItem(ROW)) == 1 && carried(player).getCount() == 2, "the flashlight has "
                + Devices.charge(player.getInventory().getItem(ROW)) + ", and there are " + carried(player));
        click(player, ROW + 1, RIGHT);
        h.assertTrue(Devices.charge(Devices.in(player.getInventory().getItem(ROW + 1))) == 1 && carried(player).getCount() == 1, "that on the helmet has "
                + Devices.charge(Devices.in(player.getInventory().getItem(ROW + 1))) + ", and there are " + carried(player));
        h.succeed();
    }

    /** On a full one it is not used up, nor on anything else; and nothing else fills one. */
    @GameTest(template = "gametest/empty")
    public static void aFullOneTakesNone(GameTestHelper h) {
        Player player = player(h);
        leavesAlone(h, player, Items.FLINT, ApocOptics.FLASHLIGHT.toStack(), RIGHT);
        leavesAlone(h, player, Items.FLINT, helmet(ApocOptics.QUAD.toStack()), RIGHT);
        leavesAlone(h, player, Items.FLINT, new ItemStack(Items.IRON_HELMET), RIGHT);
        leavesAlone(h, player, Items.STICK, with(ApocOptics.FLASHLIGHT.toStack(), 0.5F), RIGHT);
        leavesAlone(h, player, Items.FLINT, with(ApocOptics.FLASHLIGHT.toStack(), 0.5F), LEFT);
        h.succeed();
    }

    /** On, and where it does something, it runs down, in as many minutes as it is to last; and then it goes off and stays off. */
    @GameTest(template = "gametest/empty")
    public static void itRunsDownAndDies(GameTestHelper h) {
        runsDown(h, ApocOptics.FLASHLIGHT, 20, EquipmentSlot.MAINHAND, false);
        runsDown(h, ApocOptics.FLASHLIGHT, 20, EquipmentSlot.OFFHAND, false);
        runsDown(h, ApocOptics.HEADLAMP, 20, EquipmentSlot.HEAD, false);
        runsDown(h, ApocOptics.WEAPON_LIGHT, 20, EquipmentSlot.MAINHAND, true);
        runsDown(h, ApocOptics.OLD_MONOCULAR, 10, EquipmentSlot.HEAD, true);
        runsDown(h, ApocOptics.OLD_BINOCULAR, 10, EquipmentSlot.HEAD, false);
        runsDown(h, ApocOptics.NEW_BINOCULAR, 12, EquipmentSlot.HEAD, true);
        runsDown(h, ApocOptics.QUAD, 12, EquipmentSlot.HEAD, false);
        runsDown(h, ApocOptics.WHITE_PHOSPHOR, 15, EquipmentSlot.HEAD, true);
        runsDown(h, ApocOptics.THERMAL, 6, EquipmentSlot.HEAD, false);
        h.succeed();
    }

    private static void runsDown(GameTestHelper h, ItemLike which, int minutes, EquipmentSlot slot, boolean mounted) {
        Player player = player(h);
        ItemStack device = device(which, true);
        player.setItemSlot(slot, !mounted ? device : slot == EquipmentSlot.HEAD ? helmet(device) : mounted(Items.CROSSBOW, device));
        seconds(player, minutes * 30);
        near(h, "after half its minutes " + which + " has", Devices.charge(Carried.at(player, slot)), 0.5);
        seconds(player, minutes * 30 - 5);
        h.assertTrue(Devices.on(Carried.at(player, slot)), which + " died too soon");
        seconds(player, 5);
        Kind kind = ((DeviceItem) which.asItem()).kind();
        h.assertTrue(Devices.charge(Carried.at(player, slot)) == 0 && !Devices.on(Carried.at(player, slot)), which + " has " + Devices.charge(Carried.at(player, slot)) + " left, and is on yet or not");
        Switches.pressed(player, kind);
        h.assertTrue(!Devices.on(Carried.at(player, slot)), which + " went on with a dead battery");
    }

    /** It does not run down while it is off, nor where it does nothing, nor for one who wants for nothing. */
    @GameTest(template = "gametest/empty")
    public static void elseItDoesNotRunDown(GameTestHelper h) {
        Player player = player(h);
        player.setItemSlot(EquipmentSlot.HEAD, ApocOptics.QUAD.toStack());
        player.setItemSlot(EquipmentSlot.MAINHAND, device(ApocOptics.THERMAL, true));
        player.setItemSlot(EquipmentSlot.OFFHAND, helmet(device(ApocOptics.HEADLAMP, true)));
        player.getInventory().setItem(ROW, device(ApocOptics.FLASHLIGHT, true));
        seconds(player, 60);
        for (ItemStack stack : List.of(player.getItemBySlot(EquipmentSlot.HEAD), player.getMainHandItem(), player.getOffhandItem(), player.getInventory().getItem(ROW))) {
            h.assertTrue(!Devices.in(stack).has(ApocOptics.CHARGE), stack + " ran down to " + Devices.charge(Devices.in(stack)));
        }
        player.setItemSlot(EquipmentSlot.MAINHAND, device(ApocOptics.FLASHLIGHT, true));
        player.getAbilities().instabuild = true;
        seconds(player, 60);
        h.assertTrue(!player.getMainHandItem().has(ApocOptics.CHARGE), "in creative it ran down");
        player.getAbilities().instabuild = false;
        // It is not told of each second.
        seconds(player, 4);
        h.assertTrue(!player.getMainHandItem().has(ApocOptics.CHARGE), "after four seconds it was told of them");
        seconds(player, 1);
        near(h, "after five it has", Devices.charge(player.getMainHandItem()), 1 - 5 / 1200.0);
        h.succeed();
    }

    // --- on and off

    /** The key for lamps turns on what is in the main hand, be it on a gun, or else in the other, or else on the head; that for goggles those on the head. */
    @GameTest(template = "gametest/empty")
    public static void theKeysFindTheirDevice(GameTestHelper h) {
        Player player = player(h);
        player.setItemSlot(EquipmentSlot.MAINHAND, ApocOptics.FLASHLIGHT.toStack());
        player.setItemSlot(EquipmentSlot.OFFHAND, ApocOptics.FLASHLIGHT.toStack());
        player.setItemSlot(EquipmentSlot.HEAD, helmet(ApocOptics.HEADLAMP.toStack()));
        for (EquipmentSlot slot : List.of(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD)) {
            Switches.pressed(player, Kind.GOGGLES);
            h.assertTrue(Carried.lit(player, Kind.LAMP) == null, "the goggles' key turned a lamp on");
            Switches.pressed(player, Kind.LAMP);
            h.assertTrue(Carried.lit(player, Kind.LAMP) == slot, "on is that in " + Carried.lit(player, Kind.LAMP) + ", not in " + slot);
            Switches.pressed(player, Kind.LAMP);
            h.assertTrue(Carried.lit(player, Kind.LAMP) == null, "in " + slot + " it does not go off");
            player.setItemSlot(slot, ItemStack.EMPTY);
        }
        player.setItemSlot(EquipmentSlot.OFFHAND, device(ApocOptics.FLASHLIGHT, false));
        player.setItemSlot(EquipmentSlot.MAINHAND, gun(false));
        Switches.pressed(player, Kind.LAMP);
        h.assertTrue(Carried.lit(player, Kind.LAMP) == EquipmentSlot.MAINHAND && Devices.on(Devices.in(player.getMainHandItem())), "the gun's light is not on");
        Switches.pressed(player, Kind.LAMP);
        h.assertTrue(Carried.lit(player, Kind.LAMP) == null && !Devices.on(Devices.in(player.getMainHandItem())), "the gun's light is not off");
        player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        player.setItemSlot(EquipmentSlot.OFFHAND, gun(false));
        Switches.pressed(player, Kind.LAMP);
        h.assertTrue(!Devices.on(Devices.in(player.getOffhandItem())), "in the other hand the gun's light went on");
        for (ItemStack worn : List.of(ApocOptics.THERMAL.toStack(), helmet(ApocOptics.QUAD.toStack()))) {
            player.setItemSlot(EquipmentSlot.HEAD, worn);
            Switches.pressed(player, Kind.LAMP);
            h.assertTrue(Carried.lit(player, Kind.GOGGLES) == null, "the lamp's key put goggles down");
            Switches.pressed(player, Kind.GOGGLES);
            h.assertTrue(Carried.lit(player, Kind.GOGGLES) == EquipmentSlot.HEAD, "the goggles are not down");
            Switches.pressed(player, Kind.GOGGLES);
            h.assertTrue(Carried.lit(player, Kind.GOGGLES) == null, "the goggles are not up again");
        }
        h.succeed();
    }

    /** What others forbid is not done. */
    @GameTest(template = "gametest/empty", batch = "refused")
    public static void othersMayRefuse(GameTestHelper h) {
        Player player = player(h);
        player.setItemSlot(EquipmentSlot.MAINHAND, ApocOptics.FLASHLIGHT.toStack());
        Consumer<PlayerActionEvent> refuse = event -> {
            if (event.player() == player && event.action().equals(ApocOptics.id("lamp"))) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(refuse);
        try {
            Switches.pressed(player, Kind.LAMP);
        } finally {
            NeoForge.EVENT_BUS.unregister(refuse);
        }
        h.assertTrue(!Devices.on(player.getMainHandItem()), "it went on for one who may not");
        Switches.pressed(player, Kind.LAMP);
        h.assertTrue(Devices.on(player.getMainHandItem()), "it did not go on");
        h.succeed();
    }

    /** A flashlight is turned on and off by using it too: once for each press of the button, however long. */
    @GameTest(template = "gametest/empty")
    public static void aFlashlightIsUsed(GameTestHelper h) {
        Player player = player(h);
        player.setItemSlot(EquipmentSlot.MAINHAND, ApocOptics.FLASHLIGHT.toStack());
        Runnable use = () -> player.getMainHandItem().use(h.getLevel(), player, InteractionHand.MAIN_HAND);
        use.run();
        h.assertTrue(Devices.on(player.getMainHandItem()), "it is not on");
        for (int tick = 4; tick <= 20; tick += 4) {
            h.runAfterDelay(tick, () -> {
                use.run();
                h.assertTrue(Devices.on(player.getMainHandItem()), "held, the button turned it off again");
            });
        }
        h.runAfterDelay(30, () -> {
            use.run();
            h.assertTrue(!Devices.on(player.getMainHandItem()), "it is not off");
            h.succeed();
        });
    }

    /** One sees by goggles rather than by a lamp, and by nothing that is off. */
    @GameTest(template = "gametest/empty")
    public static void whatOneSeesBy(GameTestHelper h) {
        Player player = player(h);
        player.setItemSlot(EquipmentSlot.OFFHAND, ApocOptics.FLASHLIGHT.toStack());
        player.setItemSlot(EquipmentSlot.HEAD, helmet(ApocOptics.QUAD.toStack()));
        seesBy(h, player, null);
        Switches.pressed(player, Kind.LAMP);
        seesBy(h, player, "torch");
        Switches.pressed(player, Kind.GOGGLES);
        seesBy(h, player, "quad");
        player.setItemSlot(EquipmentSlot.HEAD, device(ApocOptics.HEADLAMP, true));
        seesBy(h, player, "torch");
        Switches.pressed(player, Kind.LAMP);
        seesBy(h, player, "headlamp");
        player.setItemSlot(EquipmentSlot.MAINHAND, gun(true));
        seesBy(h, player, "weapon_light");
        h.succeed();
    }

    private static void seesBy(GameTestHelper h, Player player, String view) {
        ResourceLocation by = Carried.view(player);
        h.assertTrue(view == null ? by == null : by != null && by.equals(ResourceLocation.fromNamespaceAndPath("apoc_fx", view)), "one sees by " + by + ", not " + view);
    }

    /** Other mods are told of lamps that are on, in either hand, on the gun and on the head; not of goggles. */
    @GameTest(template = "gametest/empty")
    public static void lampsGiveOneAway(GameTestHelper h) {
        LampQuery lamps = LampQuery.get();
        lit(h, lamps, EquipmentSlot.MAINHAND, device(ApocOptics.FLASHLIGHT, true), true);
        lit(h, lamps, EquipmentSlot.OFFHAND, device(ApocOptics.FLASHLIGHT, true), true);
        lit(h, lamps, EquipmentSlot.HEAD, device(ApocOptics.HEADLAMP, true), true);
        lit(h, lamps, EquipmentSlot.HEAD, helmet(device(ApocOptics.HEADLAMP, true)), true);
        lit(h, lamps, EquipmentSlot.MAINHAND, gun(true), true);
        lit(h, lamps, EquipmentSlot.MAINHAND, gun(false), false);
        lit(h, lamps, EquipmentSlot.OFFHAND, gun(true), false);
        lit(h, lamps, EquipmentSlot.MAINHAND, device(ApocOptics.FLASHLIGHT, false), false);
        lit(h, lamps, EquipmentSlot.MAINHAND, device(ApocOptics.HEADLAMP, true), false);
        lit(h, lamps, EquipmentSlot.HEAD, device(ApocOptics.QUAD, true), false);
        lit(h, lamps, EquipmentSlot.HEAD, helmet(device(ApocOptics.THERMAL, true)), false);
        Husk husk = husk(h, helmet(device(ApocOptics.HEADLAMP, true)));
        h.assertTrue(lamps.lit(husk), "a husk with a headlamp has none");
        h.succeed();
    }

    /** Other mods are told what is mounted on a helmet or a gun (to draw it on heads drawn their own way); on nothing else, nothing. */
    @GameTest(template = "gametest/empty")
    public static void othersSeeWhatIsMounted(GameTestHelper h) {
        MountQuery mounts = MountQuery.get();
        ItemStack goggles = device(ApocOptics.QUAD, true);
        ItemStack on = mounts.mounted(helmet(goggles));
        h.assertTrue(on.is(ApocOptics.QUAD.get()) && Devices.on(on), "a helmet's goggles, down, read as " + on);
        h.assertTrue(mounts.mounted(helmet(device(ApocOptics.QUAD, false))).is(ApocOptics.QUAD.get()), "a helmet's goggles, up, read as nothing");
        h.assertTrue(mounts.mounted(gun(true)).is(ApocOptics.WEAPON_LIGHT.get()), "a gun's light read as nothing");
        h.assertTrue(mounts.mounted(new ItemStack(Items.IRON_HELMET)).isEmpty(), "a bare helmet has something on it");
        h.assertTrue(mounts.mounted(goggles).isEmpty(), "goggles have something on them");
        h.succeed();
    }

    private static void lit(GameTestHelper h, LampQuery lamps, EquipmentSlot slot, ItemStack stack, boolean should) {
        Player player = player(h);
        player.setItemSlot(slot, stack);
        h.assertTrue(lamps.lit(player) == should, "with " + stack + " in " + slot + " one is lit or not: " + lamps.lit(player));
    }

    // --- helpers

    private static Player player(GameTestHelper h) {
        return h.makeMockPlayer(GameType.SURVIVAL);
    }

    private static ItemStack device(ItemLike which, boolean on) {
        ItemStack device = new ItemStack(which);
        if (on) device.set(ApocOptics.ON, true);
        return device;
    }

    private static ItemStack with(ItemStack device, float charge) {
        device.set(ApocOptics.CHARGE, charge);
        return device;
    }

    private static ItemStack helmet(ItemStack device) {
        return mounted(Items.IRON_HELMET, device);
    }

    private static ItemStack gun(boolean on) {
        return mounted(Items.CROSSBOW, device(ApocOptics.WEAPON_LIGHT, on));
    }

    private static ItemStack mounted(ItemLike on, ItemStack device) {
        ItemStack stack = new ItemStack(on);
        stack.set(ApocOptics.MOUNTED, new Mounted(device));
        return stack;
    }

    private static void seconds(Player player, int seconds) {
        for (int i = 0; i < seconds; i++) Batteries.second(player);
    }

    private static void carry(Player player, ItemStack stack) {
        player.inventoryMenu.setCarried(stack);
    }

    private static ItemStack carried(Player player) {
        return player.inventoryMenu.getCarried();
    }

    private static void click(Player player, int slot, int button) {
        player.inventoryMenu.clicked(slot, button, ClickType.PICKUP, player);
    }

    private static void near(GameTestHelper h, String what, double is, double should) {
        h.assertTrue(Math.abs(is - should) < 1e-4, what + " " + is + ", not " + should);
    }
}
