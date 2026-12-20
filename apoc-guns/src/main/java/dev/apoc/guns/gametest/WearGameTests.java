package dev.apoc.guns.gametest;

import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.event.common.GunFirePostEvent;
import com.tacz.guns.api.event.common.GunShootEvent;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.wear.Jams;
import dev.apoc.guns.wear.Lasting;
import dev.apoc.guns.wear.Repairs;
import dev.apoc.guns.wear.Wear;
import dev.apoc.guns.wear.Wears;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.GunWear;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.ItemStackedOnOtherEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.ItemHandlerCopySlot;

/** Guns that wear, jam and are repaired. */
@GameTestHolder(ApocGuns.MODID)
@PrefixGameTestTemplate(false)
public final class WearGameTests {
    private static final ResourceLocation AP = ApocGuns.id("armor_piercing");
    /** Of the player's inventory menu: the first of its three rows, and the first of the hotbar. */
    private static final int ROW = 9, HAND = 36;

    private WearGameTests() {}

    // --- wearing

    /** Each shot of a player's wears the gun, by so much that it lasts as long as data says; not one's who wants for nothing. */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void eachShotWearsIt(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 30, true);
        s.fire(10);
        near(h, "after ten shots", Wears.of(s.gun).left(), 1 - 10 / 2500.0);
        s.player.setGameMode(GameType.CREATIVE);
        s.fire(5);
        near(h, "after five more in creative", Wears.of(s.gun).left(), 1 - 10 / 2500.0);
        s.leave();
    }

    /** How long each of TaCZ's guns lasts is said, by its kind or of itself. */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void howLongEachLasts(GameTestHelper h) {
        Map<String, Integer> kinds = Map.of("pistol", 1500, "smg", 2500, "rifle", 2500, "dmr", 1200, "sniper", 600, "shotgun", 800, "mg", 5000, "rpg", 100);
        TimelessAPI.getAllCommonGunIndex().forEach(entry -> {
            if (!entry.getKey().getNamespace().equals("tacz")) return;
            ItemStack gun = GunItemBuilder.create().setId(entry.getKey()).build(h.getLevel().registryAccess());
            Integer should = entry.getKey().getPath().equals("minigun") ? (Integer) 20000 : kinds.get(entry.getValue().getType());
            h.assertTrue(should != null && Lasting.of(gun) == should, entry.getKey() + ", a " + entry.getValue().getType() + ", lasts " + Lasting.of(gun));
        });
        h.succeed();
    }

    /** One with much left is as good as new; one with less shoots wider and weaker, in a player's hands. */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void aWornOneShootsWide(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 30, true);
        Husk husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1));
        double fresh = s.value("inaccuracy", 2), far = s.value("effective_range", 10);
        wear(s.gun, 0.7);
        near(h, "a little worn it spreads", s.value("inaccuracy", 2), fresh);
        wear(s.gun, 0.35);
        near(h, "half way it spreads", s.value("inaccuracy", 2), fresh * 2);
        near(h, "half way it does", Wears.damage(s.gun, s.player), 0.925);
        near(h, "half way it reaches", s.value("effective_range", 10), far);
        wear(s.gun, 0);
        near(h, "worn out it spreads", s.value("inaccuracy", 2), fresh * 3);
        h.assertTrue(Wears.spread(s.gun, husk) == 1 && Wears.damage(s.gun, husk) == 1 && !Jams.stuck(s.gun, husk), "a husk has the worse of it");
        s.leave();
    }

    /** What a worn gun hits it hurts less. */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void aWornOneHurtsLess(GameTestHelper h) {
        float fresh = hurt(h, 1), worn = hurt(h, 0.35);
        near(h, "a worn one's damage is, of a new one's,", worn / fresh, 0.925);
        h.succeed();
    }

    private static float hurt(GameTestHelper h, double left) {
        Shooter s = new Shooter(h, "m4a1", 30, true);
        wear(s.gun, left);
        s.fire(1);
        return RoundGameTests.hurt(h, s.bullets.getFirst());
    }

    // --- one that does not fire

    /** One with nothing left does not fire, and has no less in it for that. */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void wornOutItDoesNotFire(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 30, true);
        wear(s.gun, 1 / 2500.0);
        h.assertTrue(fires(s), "with one shot left it does not fire");
        s.fire(1);
        h.assertTrue(Wears.of(s.gun).left() == 0 && s.count() == 29, "with one shot left it fired " + s.count());
        s.gun.remove(ApocGuns.JAMMED);
        h.assertTrue(!fires(s) && s.fire(3).isEmpty() && s.count() == 29, "worn out it fired, to " + s.count());
        s.leave();
    }

    /** The less it has left, the likelier it jams: never, with much. */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void itJamsTheMoreTheLessIsLeft(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 30, true);
        for (double[] chance : new double[][] {{1, 0}, {0.4, 0}, {0.2, 0.02}, {0.1, 0.03}, {0, 0.04}}) {
            wear(s.gun, 1);
            wear(s.gun, chance[0]);
            near(h, "with " + chance[0] + " left, it jams", Wears.jams(s.gun), chance[1]);
        }
        s.player.getRandom().setSeed(1);
        int jams = 0;
        for (int i = 0; i < 600; i++) {
            wear(s.gun, 1);
            wear(s.gun, 0.01);
            s.item.setCurrentAmmoCount(s.gun, 30);
            s.fire(1);
            if (Jams.jammed(s.gun)) jams++;
            s.gun.remove(ApocGuns.JAMMED);
        }
        h.assertTrue(jams >= 10 && jams <= 45, "of 600 shots it jammed at " + jams);
        s.item.setCurrentAmmoCount(s.gun, 0);
        s.item.setBulletInBarrel(s.gun, false);
        Jams.jam(s.gun);
        h.assertTrue(!Jams.jammed(s.gun), "it jammed with nothing in it");
        s.leave();
    }

    /** Jammed it does not fire until it is cleared: that takes a while, and the round in the way comes out, whatever it is. */
    @GameTest(template = "gametest/empty", batch = "wear", timeoutTicks = 200)
    public static void aJamIsCleared(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 0, false);
        s.gun.set(ApocGuns.LOADED, RoundGameTests.rounds(AP, 1, null, 20));
        s.item.setBulletInBarrel(s.gun, true);
        s.item.setCurrentAmmoCount(s.gun, 20);
        Jams.jam(s.gun);
        h.assertTrue(!fires(s) && s.fire(2).isEmpty() && s.count() == 20, "jammed it fired, to " + s.count());
        Jams.clear(s.player);
        h.startSequence()
                .thenExecuteFor(Jams.CLEARING - 1, () -> {
                    turn(s);
                    h.assertTrue(Jams.jammed(s.gun), "it was cleared too soon");
                })
                .thenExecute(() -> {
                    turn(s);
                    h.assertTrue(!Jams.jammed(s.gun) && fires(s), "it is not cleared");
                    h.assertTrue(s.count() == 20 && !s.item.hasBulletInBarrel(s.gun) && !s.gun.has(ApocGuns.LOADED), "in it are " + s.count() + ", " + s.loaded());
                    h.assertTrue(s.carried().equals(Map.of("armor_piercing", 1)), "out came " + s.carried());
                    s.leave();
                });
    }

    /** One with nothing in its chamber gives up the one on top of its magazine. */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void orTheOneOnTop(GameTestHelper h) {
        Shooter s = new Shooter(h, "m249", 50, false);
        s.gun.set(ApocGuns.LOADED, RoundGameTests.rounds(AP, 2, null, 48));
        Jams.jam(s.gun);
        Jams.clear(s.player);
        for (int i = 0; i < Jams.CLEARING; i++) turn(s);
        h.assertTrue(s.count() == 49 && s.loaded().equals(RoundGameTests.rounds(AP, 1, null, 48)) && s.carried().equals(Map.of("armor_piercing", 1)), "in it are " + s.loaded() + ", and out came " + s.carried());
        s.leave();
    }

    /** Nor while it is being reloaded: what is in it then is not settled. */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void reloadedItIsNotCleared(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 20, true);
        Jams.jam(s.gun);
        Jams.clear(s.player);
        turn(s);
        IGunOperator.fromLivingEntity(s.player).getDataHolder().reloadStateType = ReloadState.StateType.TACTICAL_RELOAD_FEEDING;
        turn(s);
        IGunOperator.fromLivingEntity(s.player).getDataHolder().reloadStateType = ReloadState.StateType.NOT_RELOADING;
        for (int i = 0; i < Jams.CLEARING * 2; i++) turn(s);
        h.assertTrue(Jams.jammed(s.gun) && s.carried().isEmpty(), "it was cleared while it was reloaded");
        s.leave();
    }

    /** Put away, it is not cleared; nor for one who may not. */
    @GameTest(template = "gametest/empty", batch = "wear-refused")
    public static void putAwayItIsNotCleared(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 20, true);
        Jams.jam(s.gun);
        Jams.clear(s.player);
        s.player.getInventory().selected = 1;
        turn(s);
        s.player.getInventory().selected = 0;
        for (int i = 0; i < Jams.CLEARING * 2; i++) turn(s);
        h.assertTrue(Jams.jammed(s.gun), "it was cleared while put away");
        Consumer<PlayerActionEvent> refuse = event -> {
            if (event.player() == s.player && event.action().equals(Jams.ACTION)) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(refuse);
        try {
            Jams.clear(s.player);
        } finally {
            NeoForge.EVENT_BUS.unregister(refuse);
        }
        for (int i = 0; i < Jams.CLEARING * 2; i++) turn(s);
        h.assertTrue(Jams.jammed(s.gun), "it was cleared by one who may not");
        Jams.clear(s.player);
        for (int i = 0; i < Jams.CLEARING; i++) turn(s);
        h.assertTrue(!Jams.jammed(s.gun), "it was not cleared");
        s.leave();
    }

    // --- a hired companion's (the lead, 2026-12-19)

    /**
     * A hired companion's gun (a husk the stand-in {@link TestCompanions} says someone owns) wears at each shot as a
     * player's does and gives her the worse of it: wider, weaker, jamming below 40% (never at 40%), and jammed or worn out
     * it does not fire. Another husk's (a bandit's, any mob's) does none of that.
     */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void aHiredCompanionsGunWearsAndJams(GameTestHelper h) {
        Husk her = TestCompanions.hire(h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1)));
        Husk bandit = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(3, 1, 1));
        ItemStack hers = armed(h, her), his = armed(h, bandit);
        for (int i = 0; i < 10; i++) {
            NeoForge.EVENT_BUS.post(new GunFirePostEvent(her, hers, LogicalSide.SERVER));
            NeoForge.EVENT_BUS.post(new GunFirePostEvent(bandit, his, LogicalSide.SERVER));
        }
        near(h, "after ten shots hers has", Wears.of(hers).left(), 1 - 10 / 2500.0);
        h.assertTrue(!his.has(ApocGuns.WEAR), "a bandit's wore: " + Wears.of(his));
        wear(hers, 0.35);
        wear(his, 0.35);
        near(h, "half way hers spreads", Wears.spread(hers, her), 2);
        near(h, "half way hers does", Wears.damage(hers, her), 0.925);
        h.assertTrue(Wears.spread(his, bandit) == 1 && Wears.damage(his, bandit) == 1, "a bandit has the worse of a worn gun");
        int low = jams(her, hers, 0.01), at = jams(her, hers, 0.4), banditLow = jams(bandit, his, 0.01);
        h.assertTrue(low >= 10 && low <= 45, "of 600 shots with 0.01 left hers jammed at " + low);
        h.assertTrue(at == 0, "of 600 shots with 0.4 left hers jammed at " + at);
        h.assertTrue(banditLow == 0, "of 600 shots with 0.01 left a bandit's jammed at " + banditLow);
        wear(hers, 0.5);
        wear(his, 0.5);
        Jams.jam(hers);
        Jams.jam(his);
        h.assertTrue(!fires(her, hers) && fires(bandit, his), "jammed, hers fires or a bandit's does not");
        hers.remove(ApocGuns.JAMMED);
        his.remove(ApocGuns.JAMMED);
        wear(hers, 0);
        wear(his, 0);
        h.assertTrue(!fires(her, hers) && fires(bandit, his), "worn out, hers fires or a bandit's does not");
        h.succeed();
    }

    /**
     * One not a player clears hers by the lib (lib 1.35.0 {@code GunWear}): it says it is jammed and that a player takes
     * 1.5 s, and she times it; cleared, it fires again, and the round in the way, the one in the chamber, goes into what she
     * carries; with no room there, the next (the one on top of the magazine) at her feet. Nothing to clear in one not
     * jammed; a player's is not cleared so (he clears his own).
     */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void sheClearsHersByTheLib(GameTestHelper h) {
        Husk her = TestCompanions.hire(h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(1, 1, 1)));
        ItemStack gun = armed(h, her);
        IGun item = IGun.getIGunOrNull(gun);
        gun.set(ApocGuns.LOADED, RoundGameTests.rounds(AP, 1, null, 20));
        item.setBulletInBarrel(gun, true);
        item.setCurrentAmmoCount(gun, 20);
        GunWear wear = GunWear.get();
        ItemStackHandler carried = new ItemStackHandler(2);
        h.assertTrue(wear.clearTicks() == 30, "clearing takes " + wear.clearTicks() + " ticks");
        h.assertTrue(!wear.jammed(gun) && !wear.clearJam(her, gun, carried) && item.getCurrentAmmoCount(gun) == 20 && carried.getStackInSlot(0).isEmpty(),
                "one not jammed was cleared");
        Jams.jam(gun);
        h.assertTrue(wear.jammed(gun) && !fires(her, gun), "jammed it fires");
        Shooter s = new Shooter(h, "m4a1", 20, true);
        Jams.jam(s.gun);
        h.assertTrue(!wear.clearJam(s.player, s.gun, carried) && Jams.jammed(s.gun) && carried.getStackInSlot(0).isEmpty(), "a player's was cleared by the lib");
        h.assertTrue(wear.clearJam(her, gun, carried) && !wear.jammed(gun) && fires(her, gun), "hers was not cleared");
        h.assertTrue(item.getCurrentAmmoCount(gun) == 20 && !item.hasBulletInBarrel(gun) && !gun.has(ApocGuns.LOADED), "in it are " + item.getCurrentAmmoCount(gun)
                + ", chambered " + item.hasBulletInBarrel(gun) + ", " + gun.get(ApocGuns.LOADED));
        ItemStack out = carried.getStackInSlot(0);
        h.assertTrue(out.getItem() instanceof IAmmo && out.getCount() == 1 && AP.equals(out.get(ApocGuns.ROUND)), "into what she carries came " + out);
        // No room: at her feet.
        carried.setStackInSlot(0, new ItemStack(Items.DIRT, 64));
        carried.setStackInSlot(1, new ItemStack(Items.DIRT, 64));
        Jams.jam(gun);
        h.assertTrue(wear.clearJam(her, gun, carried) && !wear.jammed(gun) && item.getCurrentAmmoCount(gun) == 19, "with no room it was not cleared: " + item.getCurrentAmmoCount(gun));
        List<ItemEntity> dropped = h.getLevel().getEntitiesOfClass(ItemEntity.class, her.getBoundingBox().inflate(2), e -> e.getItem().getItem() instanceof IAmmo);
        h.assertTrue(dropped.size() == 1 && dropped.getFirst().getItem().getCount() == 1 && !dropped.getFirst().getItem().has(ApocGuns.ROUND),
                "at her feet came " + dropped.stream().map(ItemEntity::getItem).toList());
        dropped.forEach(ItemEntity::discard);
        s.leave();
    }

    // --- repairing

    /** Clicked on with what repairs it, it has more left, and can have less again; which is used up. */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void itIsRepaired(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 20, true);
        wear(s.gun, 0.5);
        s.player.inventoryMenu.setCarried(new ItemStack(Items.FLINT, 3));
        click(s, HAND);
        near(h, "left is", Wears.of(s.gun).left(), 0.65);
        near(h, "again it can have", Wears.of(s.gun).most(), 1 - 0.15 * 0.25);
        h.assertTrue(s.player.inventoryMenu.getCarried().getCount() == 2 && s.player.getMainHandItem() == s.gun, "in hand there are " + s.player.inventoryMenu.getCarried());
        s.player.inventoryMenu.setCarried(new ItemStack(Items.IRON_INGOT));
        click(s, HAND);
        near(h, "with the best of it left is", Wears.of(s.gun).left(), Wears.of(s.gun).most());
        near(h, "that is", Wears.of(s.gun).left(), 0.65 + (1 - 0.15 * 0.25 - 0.65) / 1.25);
        h.assertTrue(s.player.inventoryMenu.getCarried().isEmpty(), "in hand there is " + s.player.inventoryMenu.getCarried());
        s.player.inventoryMenu.setCarried(new ItemStack(Items.FLINT));
        click(s, HAND);
        h.assertTrue(s.player.inventoryMenu.getCarried() == s.gun, "one that cannot be repaired used up something");
        s.leave();
    }

    /** In a slot too that gives out a copy of what is in it each time it is asked. */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void itIsRepairedInAnySlot(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 20, true);
        wear(s.gun, 0.5);
        ItemStackHandler inside = new ItemStackHandler(1);
        inside.setStackInSlot(0, s.gun.copy());
        Slot slot = new ItemHandlerCopySlot(inside, 0, 0, 0);
        ItemStack flint = new ItemStack(Items.FLINT, 3);
        boolean done = NeoForge.EVENT_BUS.post(new ItemStackedOnOtherEvent(flint, slot.getItem(), slot, ClickAction.PRIMARY, s.player, SlotAccess.of(() -> flint, stack -> {}))).isCanceled();
        h.assertTrue(done && flint.getCount() == 2, "it was not repaired");
        near(h, "left is", Wears.of(inside.getStackInSlot(0)).left(), 0.65);
        s.leave();
    }

    /** Nothing else repairs it; nor does that do anything to anything else. */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void nothingElseRepairsIt(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 20, true);
        wear(s.gun, 0.5);
        h.assertTrue(Repairs.gives(new ItemStack(Items.STICK)) == 0 && !s.gun.isDamageableItem() && !s.gun.isRepairable(), "vanilla would repair it");
        s.player.inventoryMenu.setCarried(new ItemStack(Items.STICK));
        click(s, HAND);
        h.assertTrue(s.player.inventoryMenu.getCarried() == s.gun && Wears.of(s.gun).left() == 0.5, "a stick did something to it");
        s.player.getInventory().setItem(ROW, new ItemStack(Items.IRON_SWORD));
        s.player.inventoryMenu.setCarried(new ItemStack(Items.FLINT));
        click(s, ROW);
        h.assertTrue(s.player.inventoryMenu.getCarried().is(Items.IRON_SWORD), "a sword was repaired");
        s.leave();
    }

    /** The other mods see to guns too, by the lib. */
    @GameTest(template = "gametest/empty", batch = "wear")
    public static void otherModsMay(GameTestHelper h) {
        Shooter s = new Shooter(h, "m4a1", 20, true);
        GunWear wear = GunWear.get();
        h.assertTrue(wear.wears(s.gun) && !wear.wears(new ItemStack(Items.BOW)) && wear.left(s.gun) == 1 && wear.most(s.gun) == 1, "a new one is not new");
        wear.wearTo(s.gun, 0.3);
        wear.wearTo(s.gun, 0.6);
        near(h, "worn to 0.3 it has", wear.left(s.gun), 0.3);
        near(h, "it was given", wear.repair(s.gun, 1, 0.1), 0.7 / 1.1);
        near(h, "left is", wear.left(s.gun), 0.3 + 0.7 / 1.1);
        near(h, "again it can have", wear.most(s.gun), wear.left(s.gun));
        h.assertTrue(wear.repair(s.gun, 1, 0.1) < 1e-9, "it was given more");
        ItemStack bow = new ItemStack(Items.BOW);
        wear.wearTo(bow, 0.5);
        h.assertTrue(wear.repair(bow, 1, 0) == 0 && !bow.has(ApocGuns.WEAR), "a bow is worn");
        s.leave();
    }

    // --- helpers

    private static void wear(ItemStack gun, double left) {
        gun.set(ApocGuns.WEAR, new Wear(left, 1));
    }

    /** Whether it goes off as the trigger is pulled. */
    private static boolean fires(Shooter s) {
        return !NeoForge.EVENT_BUS.post(new GunShootEvent(s.player, s.gun, LogicalSide.SERVER)).isCanceled();
    }

    /** Whether {@code gun} goes off as {@code shooter} pulls the trigger. */
    private static boolean fires(LivingEntity shooter, ItemStack gun) {
        return !NeoForge.EVENT_BUS.post(new GunShootEvent(shooter, gun, LogicalSide.SERVER)).isCanceled();
    }

    /** An M4A1, full and chambered, in {@code who}'s hand. */
    private static ItemStack armed(GameTestHelper h, LivingEntity who) {
        ItemStack gun = GunItemBuilder.create().setId(ResourceLocation.fromNamespaceAndPath("tacz", "m4a1")).setAmmoCount(30).setAmmoInBarrel(true)
                .build(h.getLevel().registryAccess());
        who.setItemInHand(InteractionHand.MAIN_HAND, gun);
        return gun;
    }

    /** Of 600 shots of {@code shooter}'s (as TaCZ tells them gone off), each with {@code left} of a new one's left, how many jammed it. */
    private static int jams(LivingEntity shooter, ItemStack gun, double left) {
        shooter.getRandom().setSeed(1);
        IGun item = IGun.getIGunOrNull(gun);
        int jams = 0;
        for (int i = 0; i < 600; i++) {
            wear(gun, left);
            item.setCurrentAmmoCount(gun, 30);
            NeoForge.EVENT_BUS.post(new GunFirePostEvent(shooter, gun, LogicalSide.SERVER));
            if (Jams.jammed(gun)) jams++;
            gun.remove(ApocGuns.JAMMED);
        }
        return jams;
    }

    private static void turn(Shooter s) {
        s.player.tickCount++;
        Jams.tick(s.player);
    }

    private static void click(Shooter s, int slot) {
        s.player.inventoryMenu.clicked(slot, 0, ClickType.PICKUP, s.player);
    }

    private static void near(GameTestHelper h, String what, double is, double should) {
        h.assertTrue(Math.abs(is - should) < 1e-4, what + " " + is + ", not " + should);
    }
}
