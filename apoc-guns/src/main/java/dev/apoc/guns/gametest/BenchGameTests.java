package dev.apoc.guns.gametest;

import com.mojang.authlib.GameProfile;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.bench.BenchMenu;
import dev.apoc.guns.bench.Lever;
import dev.apoc.guns.magazine.Magazine;
import dev.apoc.guns.magazine.MagazineItem;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.round.Rounds;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The reloading bench, with what data the GameTests have for it: apoc-raid's materials are not there. */
@GameTestHolder(ApocGuns.MODID)
@PrefixGameTestTemplate(false)
public final class BenchGameTests {
    private static final ResourceLocation AP = ApocGuns.id("armor_piercing"), RIFLE = ResourceLocation.fromNamespaceAndPath("tacz", "556x45");

    private BenchGameTests() {}

    /** Held down to the end, it makes a box, out of what it takes; and it is told whose hands made it. */
    @GameTest(template = "gametest/empty", batch = "bench")
    public static void aBoxIsPressed(GameTestHelper h) {
        Bench b = new Bench(h, "Kim");
        b.choose(AP, RIFLE);
        b.put(Items.COPPER_INGOT, 5, Items.FLINT, 2, Items.GUNPOWDER, 2, Items.IRON_INGOT, 1);
        b.menu.clickMenuButton(b.player, BenchMenu.HOLD);
        b.tick(Lever.LENGTH * Lever.STROKES - 1);
        h.assertTrue(b.made().isEmpty(), "it was done too soon");
        b.tick(1);
        h.assertTrue(b.made().getCount() == 30 && b.left(0) == 3 && b.left(1) == 1 && b.left(2) == 0 && b.left(3) == 0, "it made " + b.made() + ", with left " + b.left(0) + ", " + b.left(1) + ", " + b.left(2) + ", " + b.left(3));
        h.assertTrue(Round.of(b.made()).equals(new Round(Optional.of(AP), Optional.of("Kim"))), "they are " + Round.of(b.made()));
        b.tick(200);
        h.assertTrue(b.made().getCount() == 30, "it went on, to " + b.made());
        h.succeed();
    }

    /** With all four done well it is two fifths more; and those of the same hands go together. */
    @GameTest(template = "gametest/empty", batch = "bench")
    public static void doneWellItIsMore(GameTestHelper h) {
        Bench b = new Bench(h, "Kim");
        b.choose(AP, RIFLE);
        b.put(Items.COPPER_INGOT, 4, Items.FLINT, 2, Items.GUNPOWDER, 4, Items.IRON_INGOT, 2);
        for (int i = 0; i < Lever.STROKES; i++) b.press(Lever.GOOD + 1);
        h.assertTrue(b.made().getCount() == 42, "it made " + b.made());
        b.press(Lever.GOOD);
        b.press(Lever.GOOD - 1); // not far enough
        b.menu.clickMenuButton(b.player, BenchMenu.HOLD);
        b.tick(Lever.LENGTH * 3);
        int made = b.player.getInventory().items.stream().filter(stack -> Round.of(stack).special().isPresent()).mapToInt(ItemStack::getCount).sum();
        long stacks = b.player.getInventory().items.stream().filter(stack -> Round.of(stack).special().isPresent()).count();
        h.assertTrue(made == 42 + 33 && stacks == 2, "with one done well it made " + (made - 42) + ", in all in " + stacks + " stacks");
        h.succeed();
    }

    /** A primer pressed too hard goes off: that one is gone, and it starts again. */
    @GameTest(template = "gametest/empty", batch = "bench")
    public static void aPrimerGoesOff(GameTestHelper h) {
        Bench b = new Bench(h, "Kim");
        b.choose(AP, RIFLE);
        b.put(Items.COPPER_INGOT, 2, Items.FLINT, 2, Items.GUNPOWDER, 2, Items.IRON_INGOT, 1);
        b.press(Lever.GOOD);
        b.press(Lever.LENGTH - 1);
        h.assertTrue(b.left(1) == 1 && b.left(0) == 2 && b.menu.stroke() == 0 && b.menu.well() == 0, "left are " + b.left(1) + " of 2 primers, at stroke " + b.menu.stroke());
        h.succeed();
    }

    /** Without all it takes it does nothing, nor once some is taken away. */
    @GameTest(template = "gametest/empty", batch = "bench")
    public static void itWantsAllItTakes(GameTestHelper h) {
        Bench b = new Bench(h, "Kim");
        b.put(Items.COPPER_INGOT, 2, Items.FLINT, 1, Items.GUNPOWDER, 2, Items.IRON_INGOT, 1);
        b.press(Lever.GOOD);
        h.assertTrue(b.menu.stroke() == 0, "it was pressed with nothing chosen");
        b.choose(AP, null);
        b.press(Lever.GOOD);
        h.assertTrue(b.menu.stroke() == 0, "it was pressed in no calibre");
        b.choose(AP, RIFLE);
        b.press(Lever.GOOD);
        h.assertTrue(b.menu.stroke() == 1, "it was not pressed");
        b.menu.slots.get(0).remove(1); // of two
        b.tick(1);
        h.assertTrue(b.menu.stroke() == 0, "it goes on with too few cases");
        b.press(Lever.GOOD);
        h.assertTrue(b.menu.stroke() == 0, "it was pressed with too few cases");
        h.succeed();
    }

    /** One that is not open to its user cannot be pressed; one whose condition is of a mod that is not there can. */
    @GameTest(template = "gametest/empty", batch = "bench")
    public static void whatIsNotLearnedIsNotPressed(GameTestHelper h) {
        Bench b = new Bench(h, "Kim");
        h.assertTrue(!b.choice(ApocGuns.id("hollow_point")).open() && b.choice(ApocGuns.id("slug")).open(), "open are " + b.menu.choices().stream().map(BenchMenu.Choice::open).toList());
        b.choose(ApocGuns.id("hollow_point"), RIFLE);
        b.put(Items.COPPER_INGOT, 2, Items.FLINT, 1, Items.GUNPOWDER, 2, Items.IRON_INGOT, 1);
        b.press(Lever.GOOD);
        h.assertTrue(b.menu.stroke() == 0, "one not learned was pressed");
        h.assertTrue(b.choice(ApocGuns.id("slug")).boxes().stream().map(BenchMenu.Box::ammo).toList().equals(List.of(ResourceLocation.fromNamespaceAndPath("tacz", "12g"))), "slugs are of " + b.choice(ApocGuns.id("slug")).boxes());
        List<ResourceLocation> ordinary = b.choice(null).boxes().stream().map(BenchMenu.Box::ammo).toList();
        h.assertTrue(ordinary.equals(List.of(ResourceLocation.fromNamespaceAndPath("tacz", "338"))), "ordinary ones are of " + ordinary);
        h.assertTrue(b.choice(AP).boxes().stream().noneMatch(box -> box.ammo().equals(ResourceLocation.fromNamespaceAndPath("tacz", "9mm"))), "one is of a calibre it is not to be");
        h.succeed();
    }

    /** Who may not do as they like, may not press it. */
    @GameTest(template = "gametest/empty", batch = "bench-refused")
    public static void refusedItIsNotPressed(GameTestHelper h) {
        Bench b = new Bench(h, "Kim");
        b.choose(AP, RIFLE);
        b.put(Items.COPPER_INGOT, 2, Items.FLINT, 1, Items.GUNPOWDER, 2, Items.IRON_INGOT, 1);
        Consumer<PlayerActionEvent> refuse = event -> {
            if (event.player() == b.player && event.action().equals(BenchMenu.ACTION)) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(refuse);
        try {
            b.press(Lever.GOOD);
        } finally {
            NeoForge.EVENT_BUS.unregister(refuse);
        }
        h.assertTrue(b.menu.stroke() == 0, "it was pressed");
        h.succeed();
    }

    /** Left, it gives back what is on it. */
    @GameTest(template = "gametest/empty", batch = "bench")
    public static void leftItGivesBack(GameTestHelper h) {
        Bench b = new Bench(h, "Kim");
        b.put(Items.COPPER_INGOT, 5, Items.FLINT, 2, Items.GUNPOWDER, 2, Items.IRON_INGOT, 1);
        b.menu.removed(b.player);
        for (Item item : List.of(Items.COPPER_INGOT, Items.FLINT, Items.GUNPOWDER, Items.IRON_INGOT)) h.assertTrue(b.player.getInventory().countItem(item) > 0, "no " + item + " came back");
        h.succeed();
    }

    /** Only what is wanted goes where it is; quickly moved, it finds its own place. */
    @GameTest(template = "gametest/empty", batch = "bench")
    public static void eachInItsPlace(GameTestHelper h) {
        Bench b = new Bench(h, "Kim");
        h.assertTrue(!b.menu.slots.get(0).mayPlace(new ItemStack(Items.DIRT)) && !b.menu.slots.get(0).mayPlace(new ItemStack(Items.FLINT)) && b.menu.slots.get(1).mayPlace(new ItemStack(Items.FLINT)), "things go where they are no use");
        b.player.getInventory().setItem(9, new ItemStack(Items.GUNPOWDER, 3));
        b.menu.quickMoveStack(b.player, Lever.STROKES);
        h.assertTrue(b.left(2) == 3 && b.player.getInventory().getItem(9).isEmpty(), "moved to " + b.menu.slots.subList(0, 4).stream().map(Slot::getItem).toList());
        b.menu.quickMoveStack(b.player, 2);
        h.assertTrue(b.left(2) == 0 && b.player.getInventory().countItem(Items.GUNPOWDER) == 3, "it did not come back");
        h.succeed();
    }

    /** Through a magazine and a gun and out again, they are yet of the hands that made them. */
    @GameTest(template = "gametest/empty", batch = "bench")
    public static void theyStayTheirMakers(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 0, false);
        Round kims = new Round(Optional.empty(), Optional.of("Kim"));
        ItemStack magazine = MagazineItem.of(new Magazine(new Magazine.Family(RIFLE, "rifle"), Magazine.Size.STANDARD), Rounds.NONE);
        ItemStack[] hand = {Loads.ammunition(RIFLE, kims, 10)};
        SlotAccess cursor = SlotAccess.of(() -> hand[0], stack -> hand[0] = stack);
        Slot slot = new Slot(new SimpleContainer(magazine), 0, 0, 0);
        magazine.getItem().overrideOtherStackedOnMe(magazine, hand[0], slot, ClickAction.SECONDARY, s.player, cursor);
        s.carry(magazine);
        s.load(10);
        s.bolt();
        s.item.unloadAmmo(s.gun, s.player, true, -1);
        ItemStack out = s.player.getInventory().items.stream().filter(stack -> MagazineItem.which(stack) != null && MagazineItem.in(stack).size() > 0).findFirst().orElse(ItemStack.EMPTY);
        h.assertTrue(MagazineItem.in(out).equals(Rounds.of(kims, 9)), "in the magazine are " + MagazineItem.in(out));
        h.assertTrue(s.player.getInventory().items.stream().anyMatch(stack -> Round.of(stack).equals(kims) && stack.getCount() == 1), "the one in the chamber is another's");
        hand[0] = ItemStack.EMPTY;
        out.getItem().overrideOtherStackedOnMe(out, hand[0], slot, ClickAction.SECONDARY, s.player, cursor);
        h.assertTrue(Round.of(hand[0]).equals(kims) && hand[0].getCount() == 9, "out came " + hand[0]);
        s.leave();
    }

    /** Someone at a bench. */
    private static final class Bench {
        final FakePlayer player;
        final BenchMenu menu;

        Bench(GameTestHelper h, String who) {
            player = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), who));
            player.moveTo(h.absoluteVec(Vec3.ZERO));
            menu = new BenchMenu(1, player.getInventory(), BenchMenu.choices(player), ContainerLevelAccess.NULL);
        }

        BenchMenu.Choice choice(ResourceLocation round) {
            return menu.choices().stream().filter(choice -> choice.round().equals(Optional.ofNullable(round))).findFirst().orElseThrow();
        }

        void choose(ResourceLocation round, ResourceLocation calibre) {
            BenchMenu.Choice choice = choice(round);
            menu.clickMenuButton(player, BenchMenu.ROUND + menu.choices().indexOf(choice));
            if (calibre == null) return;
            for (int i = 0; i < choice.boxes().size(); i++) if (choice.boxes().get(i).ammo().equals(calibre)) menu.clickMenuButton(player, BenchMenu.CALIBRE + i);
        }

        void put(Object... what) {
            for (int i = 0; i < Lever.STROKES; i++) menu.slots.get(i).set(new ItemStack((Item) what[2 * i], (int) what[2 * i + 1]));
        }

        int left(int part) {
            return menu.slots.get(part).getItem().getCount();
        }

        void tick(int ticks) {
            for (int i = 0; i < ticks; i++) menu.tick(player);
        }

        void press(int ticks) {
            menu.clickMenuButton(player, BenchMenu.HOLD);
            tick(ticks);
            menu.clickMenuButton(player, BenchMenu.LET_GO);
        }

        ItemStack made() {
            return player.getInventory().items.stream().filter(stack -> Round.of(stack).special().isPresent()).findFirst().orElse(ItemStack.EMPTY);
        }
    }
}
