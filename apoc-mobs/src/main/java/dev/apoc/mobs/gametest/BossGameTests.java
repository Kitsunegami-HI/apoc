package dev.apoc.mobs.gametest;

import net.minecraft.world.entity.Mob;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.BanditTier;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.bandit.Brain;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The first boss, 绮良 (design doc, mobs: bosses): a bandit of her own type and tier. She is what her tier says (her look,
 * name, health, speed, gear), keeps to herself, charges one who hides from her, holds her fire only fully suppressed,
 * keeps to her home and goes back to it, loads her gun with armour-piercing rounds each time and leaves them dead.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class BossGameTests {
    private static final ResourceLocation KIRARA = ApocMobs.id("kirara");
    private static final ResourceLocation ANDREI = ApocMobs.id("andrei");
    private static final ResourceLocation HOMEBODY = ApocMobs.id("gametest/homebody");
    private static final ResourceLocation AP = ResourceLocation.parse("apoc_guns:armor_piercing");
    private static final long NOON = 6000;

    private BossGameTests() {}

    /** She is a boss, of her tier: her own skin and name, 60 health, quicker than a bandit, in her own gear. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void sheIsWhatHerTierSays(GameTestHelper h) {
        Bandit k = boss(h, new Vec3(8.5, 0, 8.5), KIRARA);
        h.assertTrue(k.getType() == Bandits.BOSS.get() && k.getType().is(ApocTags.Entities.BOSS), "she is no boss: " + k.getType());
        h.assertTrue(k.getType().is(ApocTags.Entities.LEAVES_CORPSE), "she leaves no corpse");
        h.assertTrue(ApocMobs.id("textures/entity/boss/kirara.png").equals(k.ownSkin()), "she looks like " + k.ownSkin());
        h.assertTrue(k.getName().getContents() instanceof TranslatableContents t && t.getKey().equals("boss.apoc_mobs.kirara"), "she is called " + k.getName());
        h.assertTrue(k.getMaxHealth() == 60 && k.getHealth() == 60, "she has " + k.getHealth() + " of " + k.getMaxHealth());
        h.assertTrue(Math.abs(k.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) - 0.32) < 1e-6, "she goes at " + k.getAttributeBaseValue(Attributes.MOVEMENT_SPEED));
        // Without apoc-guns and TaCZ (as here), what stands in for her own: all four pieces, and a crossbow.
        for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
            h.assertFalse(k.getItemBySlot(slot).isEmpty(), "she wears nothing on her " + slot.getName());
        }
        h.assertTrue(k.getMainHandItem().is(Items.CROSSBOW), "she holds " + k.getMainHandItem());
        Bandit b = BanditGameTests.bandit(h, new Vec3(4.5, 0, 8.5), BanditTier.THUG);
        h.assertTrue(b.ownSkin() == null && b.getName().getContents() instanceof TranslatableContents t && t.getKey().equals("entity.apoc_mobs.bandit"),
                "a bandit looks like " + b.ownSkin() + " and is called " + b.getName());
        SquadBossGameTests.gone(k, b);
        h.succeed();
    }

    /** Her egg is a boss's, of her tier. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void herEggIsHers(GameTestHelper h) {
        ItemStack egg = Bandits.bossEgg("kirara");
        h.assertTrue(egg.getItem() instanceof SpawnEggItem item && item.getType(egg) == Bandits.BOSS.get(), "the egg is of " + egg);
        CustomData data = egg.get(DataComponents.ENTITY_DATA);
        h.assertTrue(data != null && data.copyTag().getString("tier").equals(KIRARA.toString()), "the egg is of tier " + data);
        h.succeed();
    }

    /** "Red Phosphorus" Andrei is what his tier says: bare head, 55 health, solo surface sniper who flashes encroaching foes and switches marksmanship. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void andreiIsWhatHisTierSays(GameTestHelper h) {
        Bandit a = boss(h, new Vec3(8.5, 0, 8.5), ANDREI);
        h.assertTrue(a.getType() == Bandits.BOSS.get() && a.getType().is(ApocTags.Entities.BOSS), "he is no boss: " + a.getType());
        h.assertTrue(a.getType().is(ApocTags.Entities.LEAVES_CORPSE), "he leaves no corpse");
        h.assertTrue(ApocMobs.id("textures/entity/boss/andrei.png").equals(a.ownSkin()), "he looks like " + a.ownSkin());
        h.assertTrue(a.getName().getContents() instanceof TranslatableContents t && t.getKey().equals("boss.apoc_mobs.andrei"), "he is called " + a.getName());
        h.assertTrue(a.getMaxHealth() == 55 && a.getHealth() == 55, "he has " + a.getHealth() + " of " + a.getMaxHealth());
        h.assertTrue(Math.abs(a.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) - 0.29) < 1e-6, "he goes at " + a.getAttributeBaseValue(Attributes.MOVEMENT_SPEED));
        h.assertTrue(a.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "Andrei should be bare-headed, wore " + a.getItemBySlot(EquipmentSlot.HEAD));
        for (EquipmentSlot slot : List.of(EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
            h.assertFalse(a.getItemBySlot(slot).isEmpty(), "he wears nothing on his " + slot.getName());
        }
        h.assertTrue(a.getMainHandItem().is(Items.CROSSBOW), "he holds " + a.getMainHandItem());
        BanditTier tier = a.tier();
        h.assertTrue(tier.solo(), "Andrei should be solo");
        h.assertTrue(AP.equals(tier.rounds().orElse(null)), "his rounds are " + tier.rounds());
        BanditTier.Home home = tier.home().orElseThrow();
        h.assertTrue(home.reach() == 48 && home.below() == 3, "his home is " + home);
        h.assertTrue(tier.fighting().keepOff() == 14 && tier.fighting().flashWithin() == 18, "his tactics: " + tier.fighting());
        BanditTier.Sidearm sidearm = tier.sidearm().orElseThrow();
        h.assertTrue(sidearm.within() == 16 && sidearm.marksmanship().equals(java.util.Optional.of(ApocMobs.id("andrei_close"))),
                "his sidearm: " + sidearm);
        h.assertTrue(tier.shooting().spread() < 1F && tier.shooting().burst().max() <= 2, "his primary shooting: " + tier.shooting());
        dev.apoc.mobs.npc.Marksmanship close = dev.apoc.mobs.npc.Marksmanship.of(sidearm.marksmanship().orElseThrow());
        h.assertTrue(close.spread() > 2F && close.burst().min() >= 6 && close.blindFire() == 1F, "his close shooting: " + close);
        // With his SVT dry he keeps the AVT up: it reaches as far as the SVT, so he does not walk in to fire it.
        h.assertTrue(close.range() >= tier.shooting().range(), "his AVT reaches " + close.range() + ", his SVT " + tier.shooting().range());
        ItemStack egg = Bandits.bossEgg("andrei");
        CustomData data = egg.get(DataComponents.ENTITY_DATA);
        h.assertTrue(data != null && data.copyTag().getString("tier").equals(ANDREI.toString()), "Andrei egg is " + data);
        SquadBossGameTests.gone(a);
        h.succeed();
    }

    /** She is in no squad with bandits that came with her, and neither she nor they turn on, or hurt, the other. */
    @GameTest(template = MobsGameTests.ARENA)
    public static void sheKeepsToHerself(GameTestHelper h) {
        Bandit before = BanditGameTests.bandit(h, new Vec3(6.5, 0, 8.5), BanditTier.THUG);
        Bandit k = boss(h, new Vec3(8.5, 0, 8.5), KIRARA);
        Bandit after = BanditGameTests.bandit(h, new Vec3(10.5, 0, 8.5), BanditTier.THUG);
        h.assertTrue(!k.squad().equals(before.squad()) && !k.squad().equals(after.squad()), "she is in a squad with them");
        h.assertTrue(before.squad().equals(after.squad()), "the bandits about her are in no squad together");
        h.assertFalse(k.isFoe(before) || before.isFoe(k), "she and a bandit are foes");
        h.assertFalse(k.hurt(h.getLevel().damageSources().mobAttack(before), 5) || before.hurt(h.getLevel().damageSources().mobAttack(k), 5),
                "she and a bandit hurt each other");
        SquadBossGameTests.gone(before, k, after);
        h.succeed();
    }

    /** Hidden from her a second and a half, one she has seen she charges, quicker; a thug does not. */
    @GameTest(template = MobsGameTests.ARENA, batch = "boss-charge", timeoutTicks = 300)
    public static void sheChargesOneWhoHides(GameTestHelper h) {
        Bandit k = boss(h, new Vec3(8.5, 0, 3.5), KIRARA);
        Bandit thug = BanditGameTests.bandit(h, new Vec3(4.5, 0, 3.5), BanditTier.THUG);
        for (Bandit b : List.of(k, thug)) {
            SensesGameTests.Recorder.give(b); // a gun that harms no one
            b.setPersistenceRequired();
        }
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 12.5));
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        k.setTarget(p);
        thug.setTarget(p);
        long[] hid = {-1};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(k.awareness().inSight(p), "she does not see them"))
                .thenIdle(Brain.EVERY * 2) // she has had them in sight as she thought
                .thenExecute(() -> {
                    for (int x = 1; x <= 15; x++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 8), Blocks.STONE);
                    hid[0] = h.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> h.assertTrue(k.brain().charging(), "she does not charge, about " + k.brain().intent()))
                .thenExecute(() -> {
                    long after = h.getLevel().getGameTime() - hid[0];
                    h.assertTrue(after >= 30, "she charged " + after + " ticks after they hid, not after 30");
                    h.assertTrue(k.brain().intent() == Brain.Intent.SEARCH || k.brain().intent() == Brain.Intent.ADVANCE,
                            "charging, she is about " + k.brain().intent());
                    h.assertFalse(thug.brain().charging(), "a thug charges");
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(p);
                    SquadBossGameTests.gone(k, thug);
                })
                .thenSucceed();
    }

    /** As suppressed as pins a thug down, she fires on; only fully suppressed does she hold her fire. */
    @GameTest(template = MobsGameTests.ARENA, batch = "boss-pinned", timeoutTicks = 100)
    public static void sheHoldsHerFireOnlyFullySuppressed(GameTestHelper h) {
        Bandit k = boss(h, new Vec3(10.5, 0, 8.5), KIRARA);
        Bandit thug = BanditGameTests.bandit(h, new Vec3(6.5, 0, 8.5), BanditTier.THUG);
        for (Bandit b : List.of(k, thug)) {
            SensesGameTests.Recorder.give(b);
            b.setPersistenceRequired();
            for (int i = 0; i < 3; i++) b.awareness().wentPast(0); // 0.9, and less as it wears off
        }
        // Kept at the most there is once asked (it wears off a little between): registered now, as the test runner will not
        // take more to run while it runs them.
        boolean[] full = {false};
        h.onEachTick(() -> {
            if (full[0]) for (int i = 0; i < 4; i++) k.awareness().wentPast(0);
        });
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    h.assertTrue(thug.hands().pinned(), "0.9 suppressed, a thug fires on");
                    h.assertFalse(k.hands().pinned(), "0.9 suppressed, she holds her fire");
                    full[0] = true;
                })
                .thenWaitUntil(() -> h.assertTrue(k.hands().pinned(), "fully suppressed, she fires on"))
                .thenExecute(() -> SquadBossGameTests.gone(k, thug))
                .thenSucceed();
    }

    /** Her home is so far round, and only so far up and down; she goes after no one far beyond it. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void herHomeIsAColumn(GameTestHelper h) {
        BanditTier.Home home = BanditTier.of(KIRARA).home().orElseThrow();
        BlockPos at = new BlockPos(100, 64, 100);
        h.assertTrue(home.holds(at, at.offset(60, 0, 0)) && !home.holds(at, at.offset(43, 0, 43)), "60 round is not her home");
        h.assertTrue(home.holds(at, at.offset(0, 10, 0)) && !home.holds(at, at.offset(0, 11, 0)), "she keeps not to 10 up");
        h.assertTrue(home.holds(at, at.offset(0, -2, 0)) && !home.holds(at, at.offset(0, -3, 0)), "she keeps not to 2 down");
        h.assertTrue(home.within(at, Vec3.atBottomCenterOf(at.offset(92, 0, 0))) && !home.within(at, Vec3.atBottomCenterOf(at.offset(93, 0, 0))),
                "she does not go after one up to 32 beyond it, and not further");
        h.succeed();
    }

    /**
     * Taken far off from its home (further than vanilla's wandering looks for it: its reach and 11), with no one to fight,
     * one goes back to it.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "boss-home", timeoutTicks = 600)
    public static void sheGoesBackHome(GameTestHelper h) {
        Bandit b = BanditGameTests.bandit(h, new Vec3(1.5, 0, 8.5), HOMEBODY);
        b.setPersistenceRequired();
        h.assertTrue(b.isWithinRestriction(), "it is not at home where it came");
        Vec3 off = h.absoluteVec(new Vec3(15.5, 0, 8.5));
        b.moveTo(off.x, off.y, off.z);
        h.assertFalse(b.isWithinRestriction(), "14 blocks off is still its home");
        h.succeedWhen(() -> {
            h.assertTrue(b.isWithinRestriction(), "it has not gone back: at " + h.relativeVec(b.position()));
            SquadBossGameTests.gone(b);
        });
    }

    /** Her gun is loaded with armour-piercing rounds as she comes, and again each time she reloads. */
    @GameTest(template = MobsGameTests.ARENA, batch = "boss-rounds", timeoutTicks = 300)
    public static void herGunIsLoadedWithHerRounds(GameTestHelper h) {
        Bandit k = boss(h, new Vec3(8.5, 0, 3.5), KIRARA);
        h.assertTrue(AP.equals(TestRounds.of(k.getMainHandItem())), "her gun came with " + TestRounds.of(k.getMainHandItem()));
        Bandit thug = BanditGameTests.bandit(h, new Vec3(4.5, 0, 3.5), BanditTier.THUG);
        h.assertTrue(TestRounds.of(thug.getMainHandItem()) == null, "a thug's gun came with " + TestRounds.of(thug.getMainHandItem()));
        k.setPersistenceRequired();
        OneRound gun = OneRound.give(k);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 12.5));
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        k.setTarget(p);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(gun.fired > 0 && gun.loaded, "she has not fired and reloaded"))
                .thenExecute(() -> {
                    h.assertTrue(AP.equals(TestRounds.of(k.getMainHandItem())), "reloaded, her gun has " + TestRounds.of(k.getMainHandItem()));
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(p);
                    SquadBossGameTests.gone(k, thug);
                })
                .thenSucceed();
    }

    /** Dead, she leaves rounds of hers. */
    @GameTest(template = MobsGameTests.ARENA, batch = "boss-drops")
    public static void sheLeavesHerRounds(GameTestHelper h) {
        Bandit k = boss(h, new Vec3(8.5, 0, 8.5), KIRARA);
        List<ItemStack> dropped = new ArrayList<>();
        Consumer<LivingDropsEvent> see = e -> {
            if (e.getEntity() == k) for (ItemEntity item : e.getDrops()) dropped.add(item.getItem().copy());
        };
        NeoForge.EVENT_BUS.addListener(see);
        k.hurt(h.getLevel().damageSources().generic(), 1000);
        NeoForge.EVENT_BUS.unregister(see);
        List<ItemStack> arrows = dropped.stream().filter(s -> s.is(Items.ARROW)).toList();
        int count = arrows.stream().mapToInt(ItemStack::getCount).sum();
        h.assertTrue(count >= 40, "she left " + count + " rounds"); // a crossbow's bolts come in one stack, 64 at most
        h.assertTrue(arrows.stream().allMatch(s -> AP.equals(TestRounds.of(s))), "she left rounds not hers: " + arrows);
        h.succeed();
    }

    // --- helpers

    /** A boss of {@code tier}, come into the world as a spawn marker's does: told its tier before it does. */
    static Bandit boss(GameTestHelper h, Vec3 at, ResourceLocation tier) {
        Bandit b = Bandits.BOSS.get().create(h.getLevel());
        CompoundTag tag = b.saveWithoutId(new CompoundTag());
        tag.putString("tier", tier.toString());
        b.load(tag);
        Vec3 where = h.absoluteVec(at);
        b.moveTo(where.x, where.y, where.z, 0, 0);
        h.getLevel().addFreshEntity(b);
        return b;
    }

    /** A gun of one round, reloaded in a moment, that harms no one: whether it has fired, and been loaded since. */
    private static final class OneRound {
        private static final Item ITEM = Items.BLAZE_ROD;
        private static final Map<Bandit, OneRound> GUNS = new HashMap<>();
        private static final Firearm BY_BANDIT = new Firearm() {
            @Override
            public boolean loaded(Mob by) {
                OneRound gun = GUNS.get(by);
                return gun != null && gun.rounds > 0;
            }

            @Override
            public boolean fire(Mob by, Vec3 aim, double distance) {
                OneRound gun = GUNS.get(by);
                gun.rounds--;
                gun.fired++;
                gun.loaded = false;
                TestRounds.clear(by.getMainHandItem()); // what was in it is gone
                return true;
            }

            @Override
            public int reload(Mob by) {
                return 3;
            }

            @Override
            public void load(Mob by) {
                OneRound gun = GUNS.get(by);
                gun.rounds = 1;
                if (gun.fired > 0) gun.loaded = true;
            }
        };

        static {
            Firearms.register(stack -> stack.is(ITEM) ? BY_BANDIT : null);
        }

        int rounds = 1, fired;
        boolean loaded;

        static OneRound give(Bandit b) {
            OneRound gun = new OneRound();
            GUNS.put(b, gun);
            b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ITEM));
            return gun;
        }
    }
}
