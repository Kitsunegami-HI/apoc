package dev.apoc.guns.gametest;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.AttachmentItemBuilder;
import com.tacz.guns.init.ModItems;
import com.tacz.guns.item.AmmoBoxItem;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.magazine.FeedData;
import dev.apoc.guns.magazine.Magazine;
import dev.apoc.guns.magazine.Magazine.Family;
import dev.apoc.guns.magazine.Magazine.Size;
import dev.apoc.guns.magazine.MagazineItem;
import dev.apoc.guns.round.Rounds;
import dev.apoc.guns.tacz.Loads;
import dev.apoc.guns.tacz.Magazines;
import dev.apoc.lib.data.Condition;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Magazines, and TaCZ's own guns with them. As in {@link RoundGameTests}, fake players have the guns. */
@GameTestHolder(ApocGuns.MODID)
@PrefixGameTestTemplate(false)
public final class MagazineGameTests {
    private static final ResourceLocation AP = ApocGuns.id("armor_piercing"), HP = ApocGuns.id("hollow_point");
    private static final Family RIFLE = new Family(tacz("556x45"), "rifle");

    private MagazineGameTests() {}

    // --- on someone

    /** What a story can wait for: that one has a gun, or a gun with rounds in it, or a magazine with some; the chambered one counts, and another gun's rounds do not make a magazine. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void whatOneHasOnHim(GameTestHelper h) {
        Shooter s = new Shooter(h, "glock_17", 0, false);
        String gun = "{\"type\": \"apoc_guns:gun\"%s}", magazine = "{\"type\": \"apoc_guns:magazine\"%s}", some = ", \"rounds\": 1";
        Family pistol = new Family(tacz("9mm"), "pistol");
        s.carry(MagazineItem.of(new Magazine(pistol, Size.STANDARD), Rounds.NONE));
        h.assertTrue(holds(s, gun.formatted("")) && !holds(s, gun.formatted(some)) && !holds(s, magazine.formatted("")), "with an empty gun and an empty magazine he has none, or they are loaded");
        s.carry(MagazineItem.of(new Magazine(pistol, Size.STANDARD), rounds(null, 5)));
        h.assertTrue(holds(s, magazine.formatted("")) && holds(s, magazine.formatted(", \"rounds\": 5")) && !holds(s, magazine.formatted(", \"rounds\": 6")), "a magazine with five does not count, or for six");
        s.item.setBulletInBarrel(s.gun, true);
        h.assertTrue(holds(s, gun.formatted(some)) && !holds(s, gun.formatted(", \"rounds\": 2")), "with one in the chamber the gun is empty, or has two");
        s.player.getInventory().clearContent();
        h.assertFalse(holds(s, gun.formatted("")) || holds(s, magazine.formatted("")), "with nothing on him he has a gun or a magazine");
        s.leave();
    }

    private static boolean holds(Shooter s, String condition) {
        return Condition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(condition)).getOrThrow().test(s.player);
    }

    // --- in a gun

    /** Reloaded, a gun takes the fullest magazine in exchange for its own; and the one in the chamber stays there. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void theFullestGoesIn(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 5, true);
        s.carry(magazine(Size.STANDARD, rounds(null, 10)), magazine(Size.EXTENDED, rounds(AP, 40)), magazine(Size.STANDARD, rounds(HP, 30)));
        h.assertTrue(s.item.canReload(s.player, s.gun), "it cannot be reloaded");
        h.assertTrue(s.api.getMaxAmmoCount() == 30, "as it is it holds " + s.api.getMaxAmmoCount());
        reload(s);
        h.assertTrue(s.count() == 40 && s.item.hasBulletInBarrel(s.gun), "it has " + s.count());
        h.assertTrue(s.loaded().equals(rounds(null, 1, AP, 40)), "loaded: " + s.loaded());
        h.assertTrue(s.api.getMaxAmmoCount() == 40, "with the extended one it holds " + s.api.getMaxAmmoCount());
        ItemStack old = s.player.getInventory().getItem(10);
        h.assertTrue(new Magazine(RIFLE, Size.STANDARD).equals(MagazineItem.which(old)) && MagazineItem.in(old).equals(rounds(null, 5)), "its old one is " + old + " with " + MagazineItem.in(old));
        h.assertTrue(!s.item.canReload(s.player, s.gun), "it can be reloaded with one that has fewer");
        reload(s);
        h.assertTrue(s.count() == 40, "it was reloaded with one that has fewer: " + s.count());
        s.leave();
    }

    /** What is left in a magazine is in it yet when it is out; and it goes in again as it was. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void whatIsLeftStaysInIt(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 0, false);
        s.gun.set(ApocGuns.INSERTED, Optional.empty());
        s.carry(magazine(Size.STANDARD, rounds(AP, 2, HP, 4)));
        reload(s);
        s.bolt();
        h.assertTrue(s.player.getInventory().getItem(9).isEmpty(), "a gun without one gave one back: " + s.player.getInventory().getItem(9));
        h.assertTrue(s.loaded().equals(rounds(AP, 2, HP, 4)) && s.count() == 5, "loaded: " + s.loaded() + ", " + s.count() + " in the magazine");
        h.assertTrue(s.fire(1).equals(List.of("armor_piercing")), "it fired something else");
        s.carry(magazine(Size.STANDARD, rounds(null, 20)));
        reload(s);
        h.assertTrue(MagazineItem.in(s.player.getInventory().getItem(9)).equals(rounds(HP, 4)), "in the old one are " + MagazineItem.in(s.player.getInventory().getItem(9)));
        h.assertTrue(s.loaded().equals(rounds(AP, 1, null, 20)), "loaded: " + s.loaded());
        s.leave();
    }

    /** One whose script puts a round of it straight into the empty chamber has no more for that. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void oneIntoTheChamberAtOnce(GameTestHelper h) {
        Shooter s = new Shooter(h, "hk_mk23", 0, false);
        s.carry(MagazineItem.of(new Magazine(new Family(tacz("45acp"), "pistol"), Size.STANDARD), rounds(HP, 2, AP, 8)));
        int taken = s.api.consumeAmmoFromPlayer(s.api.getNeededAmmoAmount());
        s.api.setAmmoInBarrel(true);
        s.api.putAmmoInMagazine(taken - 1);
        Loads.settle(s.gun);
        h.assertTrue(s.count() == 9 && s.loaded().equals(rounds(HP, 2, AP, 8)), "it has " + s.count() + ": " + s.loaded());
        s.leave();
    }

    /** Without a better one it is not reloaded; loose rounds, and those in an ammo box, are no use to it. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void onlyMagazinesGoIn(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 3, false);
        AmmoBoxItem type = (AmmoBoxItem) ModItems.AMMO_BOX.get();
        ItemStack box = new ItemStack(type);
        type.setAmmoId(box, RIFLE.ammo());
        type.setAmmoCount(box, 100);
        s.carry(s.ammo(null, 60), box, magazine(Size.STANDARD, rounds(null, 3)), MagazineItem.of(new Magazine(new Family(RIFLE.ammo(), "mg"), Size.STANDARD), rounds(null, 75)),
                MagazineItem.of(new Magazine(new Family(tacz("9mm"), "rifle"), Size.STANDARD), rounds(null, 75)), magazine(Size.DRUM, Rounds.NONE));
        h.assertTrue(!s.item.canReload(s.player, s.gun), "it can be reloaded");
        reload(s);
        h.assertTrue(s.count() == 3 && s.player.getInventory().getItem(9).getCount() == 60, "it took what it should not: " + s.count());
        h.assertTrue(Magazines.spare(s.player, s.gun) == 1, "to it there are " + Magazines.spare(s.player, s.gun) + " with anything in them");
        s.leave();
    }

    /** With not a round in it, its magazine comes out all the same: that may be the only one they have. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void anEmptyOneComesOut(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 1, false);
        h.assertTrue(!Magazines.emptyIn(s.gun), "one with a round in it is empty");
        Magazines.TakeOut.handle(s.player);
        h.assertTrue(s.count() == 1, "one with a round in it was unloaded so");
        s.item.setCurrentAmmoCount(s.gun, 0);
        s.item.setBulletInBarrel(s.gun, true);
        h.assertTrue(!Magazines.emptyIn(s.gun), "one with a round in its chamber is empty");
        s.item.setBulletInBarrel(s.gun, false);
        Magazines.TakeOut.handle(s.player);
        ItemStack magazine = s.player.getInventory().items.stream().filter(stack -> MagazineItem.which(stack) != null).findFirst().orElse(ItemStack.EMPTY);
        h.assertTrue(new Magazine(RIFLE, Size.STANDARD).equals(MagazineItem.which(magazine)) && MagazineItem.in(magazine).size() == 0, "out came " + magazine);
        h.assertTrue(Magazines.without(s.gun) && !Magazines.emptyIn(s.gun), "it has one yet");
        Magazines.TakeOut.handle(s.player);
        h.assertTrue(s.player.getInventory().items.stream().filter(stack -> MagazineItem.which(stack) != null).count() == 1, "another came out");
        s.leave();
    }

    /** One with more in it than there is room for any more, since what it holds was made less, does not go in: they would be lost. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void oneTooFullDoesNotGoIn(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 0, false);
        s.carry(magazine(Size.STANDARD, rounds(null, 31)));
        h.assertTrue(!s.item.canReload(s.player, s.gun), "it can be reloaded with it");
        s.carry(magazine(Size.STANDARD, rounds(null, 31)), magazine(Size.STANDARD, rounds(null, 30)));
        reload(s);
        h.assertTrue(s.count() == 30 && MagazineItem.in(s.player.getInventory().getItem(9)).size() == 31, "it has " + s.count());
        s.leave();
    }

    /** What a player sees who looks a gun over. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void whatThereIsToSee(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 0, false);
        s.carry(magazine(Size.EXTENDED, rounds(AP, 1, HP, 9)));
        reload(s);
        s.bolt();
        h.assertTrue(Loads.inMagazine(s.gun) == 9 && Loads.inChamber(s.gun) == 1 && Loads.holds(s.gun) == 40, Loads.inMagazine(s.gun) + "+" + Loads.inChamber(s.gun) + " of " + Loads.holds(s.gun));
        h.assertTrue(Loads.nextIn(s.gun).equals(Optional.of(ApocGuns.id("armor_piercing"))) && !Magazines.without(s.gun), "next is " + Loads.nextIn(s.gun));
        s.fire(1);
        h.assertTrue(Loads.nextIn(s.gun).equals(Optional.of(ApocGuns.id("hollow_point"))), "then " + Loads.nextIn(s.gun));
        s.item.unloadAmmo(s.gun, s.player, false, -1);
        h.assertTrue(Loads.inMagazine(s.gun) == 0 && Magazines.without(s.gun), "unloaded, it has a magazine yet");
        s.leave();
        Shooter pump = new Shooter(h, "m870", 4, true);
        h.assertTrue(Loads.inMagazine(pump.gun) == 4 && Loads.inChamber(pump.gun) == 1 && Loads.nextIn(pump.gun).isEmpty() && !Magazines.without(pump.gun), "a pump gun: " + Loads.inMagazine(pump.gun) + "+" + Loads.inChamber(pump.gun));
        pump.leave();
    }

    /** Unloaded, its magazine comes out with what is in it, and the one in the chamber after it; there is no more where they were. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void unloadedItComesOut(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 0, false);
        s.carry(magazine(Size.EXTENDED, rounds(AP, 1, HP, 9)));
        reload(s);
        s.bolt();
        ItemStack standard = s.player.getInventory().getItem(9).copy();
        h.assertTrue(new Magazine(RIFLE, Size.STANDARD).equals(MagazineItem.which(standard)) && MagazineItem.in(standard).size() == 0, "TaCZ's own gun had in it " + standard);
        s.player.getInventory().clearContent();
        s.player.getInventory().setItem(0, s.gun);
        int out = s.item.unloadAmmo(s.gun, s.player, true, -1);
        ItemStack magazine = s.player.getInventory().items.stream().filter(stack -> MagazineItem.which(stack) != null).findFirst().orElse(ItemStack.EMPTY);
        h.assertTrue(out == 10 && new Magazine(RIFLE, Size.EXTENDED).equals(MagazineItem.which(magazine)) && MagazineItem.in(magazine).equals(rounds(HP, 9)), out + " came out, in " + magazine + ": " + MagazineItem.in(magazine));
        h.assertTrue(s.carried().equals(Map.of("armor_piercing", 1)), "loose there are " + s.carried());
        h.assertTrue(s.count() == 0 && !s.item.hasBulletInBarrel(s.gun) && !s.gun.has(ApocGuns.LOADED), "there is yet in it " + s.count() + ", " + s.loaded());
        reload(s);
        h.assertTrue(s.count() == 9 && s.player.getInventory().items.stream().noneMatch(stack -> MagazineItem.which(stack) != null), "put back, it has " + s.count() + ", and gave another back");
        s.leave();
    }

    /** One TaCZ filled with one of its extended magazines had one that holds as many. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void whatTaczPutThere(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 60, true);
        h.assertTrue(s.api.getMaxAmmoCount() == 60, "it holds " + s.api.getMaxAmmoCount());
        s.item.dropAllAmmo(s.player, s.gun);
        ItemStack magazine = s.player.getInventory().items.stream().filter(stack -> MagazineItem.which(stack) != null).findFirst().orElse(ItemStack.EMPTY);
        h.assertTrue(new Magazine(RIFLE, Size.DRUM).equals(MagazineItem.which(magazine)) && MagazineItem.in(magazine).equals(rounds(null, 60)), "out of it came " + magazine + " with " + MagazineItem.in(magazine));
        h.assertTrue(s.count() == 0 && s.item.hasBulletInBarrel(s.gun), "the one in the chamber went with it");
        s.leave();
    }

    /** A creative player's is filled as TaCZ does it, with a magazine in it or without. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void aCreativePlayersIsFilled(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 0, false);
        s.player.setGameMode(GameType.CREATIVE);
        s.gun.set(ApocGuns.INSERTED, Optional.empty());
        h.assertTrue(!s.api.isReloadingNeedConsumeAmmo() && s.api.getNeededAmmoAmount() == 30, "it wants " + s.api.getNeededAmmoAmount());
        s.api.putAmmoInMagazine(s.api.getNeededAmmoAmount());
        h.assertTrue(s.count() == 30 && s.api.getMaxAmmoCount() == 30, "it has " + s.count() + " of " + s.api.getMaxAmmoCount());
        s.leave();
    }

    /** TaCZ's extended magazines do not go on a gun that takes ours; on one that does not they do. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void taczsDoNotGoOn(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 0, false);
        ItemStack extended = AttachmentItemBuilder.create().setId(tacz("extended_mag_1")).build(), scope = AttachmentItemBuilder.create().setId(tacz("sight_t2")).build();
        h.assertTrue(!s.item.allowAttachment(s.gun, extended), "an extended magazine goes on");
        h.assertTrue(s.item.allowAttachment(s.gun, scope), "a sight does not go on");
        Shooter pump = new Shooter(h, "m870", 0, false);
        h.assertTrue(pump.item.allowAttachment(pump.gun, AttachmentItemBuilder.create().setId(tacz("shotgun_extended_mag_1")).build()), "a pump gun's longer tube does not go on");
        s.leave();
    }

    // --- in an inventory

    /** Ammunition clicked on it goes in, what there is room for, the last on top; a right click takes out what is on top. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void filledAndEmptiedByHand(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 0, false);
        ItemStack magazine = magazine(Size.STANDARD, rounds(null, 2));
        Slot slot = new Slot(new SimpleContainer(magazine), 0, 0, 0);
        ItemStack[] hand = {s.ammo(AP, 25)};
        SlotAccess cursor = SlotAccess.of(() -> hand[0], stack -> hand[0] = stack);
        h.assertTrue(click(s, magazine, hand[0], slot, ClickAction.PRIMARY, cursor) && hand[0].isEmpty() && MagazineItem.in(magazine).equals(rounds(AP, 25, null, 2)), "in it are " + MagazineItem.in(magazine));
        hand[0] = s.ammo(HP, 10);
        h.assertTrue(click(s, magazine, hand[0], slot, ClickAction.SECONDARY, cursor) && hand[0].getCount() == 7 && MagazineItem.in(magazine).equals(rounds(HP, 3, AP, 25, null, 2)), "in it are " + MagazineItem.in(magazine));
        h.assertTrue(!click(s, magazine, hand[0], slot, ClickAction.SECONDARY, cursor) && hand[0].getCount() == 7, "more went into a full one");
        hand[0] = AmmoItemBuilder.create().setId(tacz("9mm")).setCount(5).build();
        ItemStack room = magazine(Size.STANDARD, Rounds.NONE);
        h.assertTrue(!click(s, room, hand[0], slot, ClickAction.SECONDARY, cursor) && hand[0].getCount() == 5, "another calibre went in");
        hand[0] = ItemStack.EMPTY;
        h.assertTrue(click(s, magazine, hand[0], slot, ClickAction.SECONDARY, cursor) && HP.equals(hand[0].get(ApocGuns.ROUND)) && hand[0].getCount() == 3 && MagazineItem.in(magazine).equals(rounds(AP, 25, null, 2)),
                "out came " + hand[0] + ", and there are " + MagazineItem.in(magazine));
        hand[0] = ItemStack.EMPTY;
        h.assertTrue(!click(s, magazine, hand[0], slot, ClickAction.PRIMARY, cursor), "it cannot be picked up");
        s.leave();
    }

    /** So it is with the magazine on the cursor, and a right click: on ammunition, and on an empty slot. */
    @GameTest(template = "gametest/empty", batch = "magazines")
    public static void filledAndEmptiedFromTheCursor(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 0, false);
        ItemStack magazine = magazine(Size.STANDARD, rounds(null, 28));
        SimpleContainer chest = new SimpleContainer(s.ammo(AP, 10), ItemStack.EMPTY);
        MagazineItem item = ApocGuns.MAGAZINE.get();
        h.assertTrue(!item.overrideStackedOnOther(magazine, new Slot(chest, 0, 0, 0), ClickAction.PRIMARY, s.player), "it cannot be put down");
        h.assertTrue(item.overrideStackedOnOther(magazine, new Slot(chest, 0, 0, 0), ClickAction.SECONDARY, s.player) && chest.getItem(0).getCount() == 8 && MagazineItem.in(magazine).equals(rounds(AP, 2, null, 28)),
                "left are " + chest.getItem(0) + ", in it " + MagazineItem.in(magazine));
        h.assertTrue(item.overrideStackedOnOther(magazine, new Slot(chest, 1, 0, 0), ClickAction.SECONDARY, s.player) && chest.getItem(1).getCount() == 2 && AP.equals(chest.getItem(1).get(ApocGuns.ROUND)) && MagazineItem.in(magazine).equals(rounds(null, 28)),
                "out came " + chest.getItem(1) + ", in it are " + MagazineItem.in(magazine));
        Slot closed = new Slot(new SimpleContainer(ItemStack.EMPTY), 0, 0, 0) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        };
        h.assertTrue(!item.overrideStackedOnOther(magazine, closed, ClickAction.SECONDARY, s.player) && MagazineItem.in(magazine).equals(rounds(null, 28)), "they went where nothing goes: " + MagazineItem.in(magazine));
        s.leave();
    }

    // --- the data

    /** Every one of TaCZ's own guns is said to take magazines or not; and what those hold is what it should be. */
    @GameTest(template = "gametest/empty")
    public static void everyGunIsToldOf(GameTestHelper h) {
        Set<ResourceLocation> told = new TreeSet<>();
        FeedData.now().guns().forEach(guns -> guns.guns().forEach(gun -> h.assertTrue(told.add(gun) && TimelessAPI.getCommonGunIndex(gun).isPresent(), gun + " is told of twice, or is not there")));
        Set<ResourceLocation> there = new TreeSet<>();
        TimelessAPI.getAllCommonGunIndex().forEach(gun -> there.add(gun.getKey()));
        there.removeAll(told);
        h.assertTrue(there.isEmpty(), "nothing is told of " + there);
        for (String loose : List.of("m870", "rhino357", "kar98", "db_short", "minigun", "rpg7")) h.assertTrue(Magazines.capacities().of(tacz(loose)).isEmpty(), loose + " takes magazines");
        holds(h, RIFLE, 30, 40, 60);
        holds(h, new Family(tacz("9mm"), "pistol"), 17, 20, 30);
        holds(h, new Family(tacz("762x54"), "sniper"), 10, 0, 0);
        holds(h, new Family(tacz("57x28"), "smg"), 50, 0, 0);
        h.succeed();
    }

    private static void holds(GameTestHelper h, Family family, int... holds) {
        for (Size size : Size.values()) {
            int is = Magazines.capacities().holds(new Magazine(family, size));
            h.assertTrue(is == holds[size.ordinal()], family + " " + size + " holds " + is);
        }
    }

    // --- helpers

    private static ResourceLocation tacz(String path) {
        return ResourceLocation.fromNamespaceAndPath("tacz", path);
    }

    private static ItemStack magazine(Size size, Rounds rounds) {
        return MagazineItem.of(new Magazine(RIFLE, size), rounds);
    }

    private static Rounds rounds(Object... what) {
        return RoundGameTests.rounds(what);
    }

    private static boolean click(Shooter s, ItemStack magazine, ItemStack hand, Slot slot, ClickAction how, SlotAccess cursor) {
        return magazine.getItem().overrideOtherStackedOnMe(magazine, hand, slot, how, s.player, cursor);
    }

    /** As TaCZ does it, and its guns' scripts. */
    private static void reload(Shooter s) {
        s.api.putAmmoInMagazine(s.api.consumeAmmoFromPlayer(s.api.getNeededAmmoAmount()));
        Loads.settle(s.gun);
    }
}
