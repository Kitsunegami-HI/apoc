package dev.apoc.mobs.gametest;

import net.minecraft.world.entity.Mob;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Bandits;
import dev.apoc.mobs.bandit.Brain;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * A second weapon ({@code sidearm} in a bandit tier): taken up near, put away further off, taken up with the first dry; each
 * loaded with its own rounds; both left dead. The test tier {@code gametest/sidearmed}: a "long" gun loaded with
 * {@code gametest/heavy}, a "short" one with {@code gametest/light}, taken up within 10 blocks.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class SidearmGameTests {
    private static final ResourceLocation SIDEARMED = ApocMobs.id("gametest/sidearmed");
    private static final ResourceLocation HEAVY = ApocMobs.id("gametest/heavy"), LIGHT = ApocMobs.id("gametest/light");

    private SidearmGameTests() {}

    private static Bandit sidearmed(GameTestHelper h, Vec3 at) {
        Bandit b = BanditGameTests.bandit(h, at, SIDEARMED);
        b.setPersistenceRequired();
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        return b;
    }

    /** Whom it fights moved to {@code at} (relative to the test), and it told so, the next tick; it does not see. */
    private static void tell(GameTestHelper h, Bandit b, ServerPlayer p, Vec3 at) {
        Vec3 world = h.absoluteVec(at);
        p.moveTo(world.x, world.y, world.z, 0, 0);
        b.awareness().tell(p, p.position(), 1); // at once only if it knows nothing of them yet
    }

    /** It comes with both, each loaded, and its own rounds in each; the second put away. */
    @GameTest(template = MobsGameTests.EMPTY, batch = "sidearm-rounds")
    public static void eachIsLoadedWithItsOwnRounds(GameTestHelper h) {
        Bandit b = sidearmed(h, new Vec3(2.5, 0, 2.5));
        h.assertTrue(StackGun.name(b.getMainHandItem()).equals("long") && StackGun.name(b.stowed()).equals("short") && !b.sidearmOut(),
                "it has " + b.getMainHandItem() + " in hand and " + b.stowed() + " put away");
        h.assertTrue(StackGun.rounds(b.getMainHandItem()) > 0 && StackGun.rounds(b.stowed()) > 0, "they are not both loaded");
        h.assertTrue(HEAVY.equals(TestRounds.of(b.getMainHandItem())) && LIGHT.equals(TestRounds.of(b.stowed())),
                "they are loaded with " + TestRounds.of(b.getMainHandItem()) + " and " + TestRounds.of(b.stowed()));
        SquadBossGameTests.gone(b);
        h.succeed();
    }

    /** Whom it fights near, it takes up the second; a little further than that, it keeps it; further still, it puts it away. */
    @GameTest(template = MobsGameTests.ARENA, batch = "sidearm-near", timeoutTicks = 100)
    public static void itTakesUpItsSecondNearAndPutsItAwayFurther(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 16.5));
        Bandit b = sidearmed(h, new Vec3(8.5, 0, 0.5));
        b.setTarget(p);
        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> h.assertTrue(!b.sidearmOut(), "it took up its second with them 16 blocks off"))
                .thenExecute(() -> tell(h, b, p, new Vec3(8.5, 0, 5.5)))
                .thenIdle(3)
                .thenExecute(() -> h.assertTrue(b.sidearmOut() && StackGun.name(b.getMainHandItem()).equals("short"), "with them 5 blocks off it has " + b.getMainHandItem()))
                .thenExecute(() -> tell(h, b, p, new Vec3(8.5, 0, 12.5)))
                .thenIdle(3)
                .thenExecute(() -> h.assertTrue(b.sidearmOut(), "it put its second away with them 12 blocks off"))
                .thenExecute(() -> tell(h, b, p, new Vec3(8.5, 0, 16.5)))
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(!b.sidearmOut() && StackGun.name(b.getMainHandItem()).equals("long") && StackGun.name(b.stowed()).equals("short"),
                            "with them 16 blocks off it has " + b.getMainHandItem() + " in hand and " + b.stowed() + " put away");
                    TestPlayers.leave(p);
                    SquadBossGameTests.gone(b);
                })
                .thenSucceed();
    }

    /**
     * Its first dry, it takes up the second, near or not; that dry too, it keeps it. The second dry with the first not, it goes
     * back to the first though they are near, and stays with it.
     */
    @GameTest(template = MobsGameTests.EMPTY, batch = "sidearm-dry", timeoutTicks = 600)
    public static void itTakesUpItsSecondWithTheFirstDry(GameTestHelper h) {
        Bandit dry = sidearmed(h, new Vec3(1.5, 0, 1.5));
        Bandit spent = sidearmed(h, new Vec3(3.5, 0, 1.5));
        StackGun.setRounds(dry.getMainHandItem(), 0);
        dry.setLoads(0);
        ServerPlayer[] near = new ServerPlayer[1];
        h.startSequence()
                // A chunk's border may run between the two, and its chunk not tick yet while the machine is busy.
                .thenWaitUntil(() -> h.assertTrue(dry.tickCount > 0 && spent.tickCount > 0, "their places do not tick yet"))
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(dry.sidearmOut(), "its first dry, it did not take up its second");
                    StackGun.setRounds(dry.getMainHandItem(), 0);
                    dry.setLoads(0);
                })
                .thenIdle(10)
                .thenExecute(() -> h.assertTrue(dry.sidearmOut() && StackGun.name(dry.getMainHandItem()).equals("short"), "both dry, it has " + dry.getMainHandItem()))
                .thenExecute(() -> {
                    // The other: its second taken up near, then dry.
                    near[0] = TestPlayers.fighter(h, new Vec3(3.5, 0, 4.5));
                    spent.setTarget(near[0]);
                })
                .thenWaitUntil(() -> h.assertTrue(spent.sidearmOut(), "with them near it did not take up its second: it is after " + spent.getTarget()
                        + ", knows " + spent.awareness().of(near[0]) + ", is " + spent.tickCount + " ticks old, its place ticks " + h.getLevel().isPositionEntityTicking(spent.blockPosition())))
                .thenExecute(() -> {
                    StackGun.setRounds(spent.getMainHandItem(), 0);
                    spent.setLoads(0);
                })
                .thenIdle(12)
                .thenExecute(() -> {
                    h.assertTrue(!spent.sidearmOut() && StackGun.name(spent.getMainHandItem()).equals("long"),
                            "its second dry, it has " + spent.getMainHandItem() + " though its first has rounds");
                    TestPlayers.leave(near[0]);
                    SquadBossGameTests.gone(dry, spent);
                })
                .thenSucceed();
    }

    /** It keeps how many reloads are left for each: the second's are its own, by its own count of magazines. */
    @GameTest(template = MobsGameTests.EMPTY, batch = "sidearm-loads", timeoutTicks = 100)
    public static void eachHasItsOwnMagazines(GameTestHelper h) {
        Bandit b = sidearmed(h, new Vec3(2.5, 0, 2.5));
        StackGun.setRounds(b.getMainHandItem(), 0);
        h.startSequence()
                .thenIdle(12)
                .thenExecute(() -> {
                    // Its one magazine for the first went into it; that empty again, it is dry.
                    h.assertTrue(!b.sidearmOut() && b.loads() == 0 && StackGun.rounds(b.getMainHandItem()) > 0, "it did not reload its first: " + b.loads());
                    StackGun.setRounds(b.getMainHandItem(), 0);
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(b.sidearmOut(), "its first dry, it did not take up its second");
                    TestRounds.clear(b.getMainHandItem());
                    StackGun.setRounds(b.getMainHandItem(), 0);
                })
                .thenIdle(12)
                .thenExecute(() -> {
                    h.assertTrue(b.sidearmOut() && b.loads() == 1 && StackGun.rounds(b.getMainHandItem()) > 0, "its second has " + b.loads() + " reloads left, not 1 of 2");
                    h.assertTrue(LIGHT.equals(TestRounds.of(b.getMainHandItem())), "reloaded, its second has " + TestRounds.of(b.getMainHandItem()));
                    SquadBossGameTests.gone(b);
                })
                .thenSucceed();
    }

    /** Saved and loaded, it has both where they were; dead, it leaves both, and rounds for its first. */
    @GameTest(template = MobsGameTests.ARENA, batch = "sidearm-dead", timeoutTicks = 100)
    public static void itKeepsAndLeavesBoth(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 5.5));
        Bandit b = sidearmed(h, new Vec3(8.5, 0, 0.5));
        b.setTarget(p);
        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    h.assertTrue(b.sidearmOut(), "with them near it did not take up its second");
                    Bandit copy = Bandits.BANDIT.get().create(h.getLevel()); // not in the world: only what was saved
                    copy.load(b.saveWithoutId(new CompoundTag()));
                    h.assertTrue(copy.sidearmOut() && StackGun.name(copy.getMainHandItem()).equals("short") && StackGun.name(copy.stowed()).equals("long"),
                            "saved and loaded it has " + copy.getMainHandItem() + " in hand and " + copy.stowed() + " put away");
                    List<ItemStack> dropped = new ArrayList<>();
                    Consumer<LivingDropsEvent> see = e -> {
                        if (e.getEntity() == b) for (ItemEntity item : e.getDrops()) dropped.add(item.getItem().copy());
                    };
                    NeoForge.EVENT_BUS.addListener(see);
                    b.hurt(h.getLevel().damageSources().generic(), 1000);
                    NeoForge.EVENT_BUS.unregister(see);
                    for (String name : List.of("long", "short")) {
                        h.assertTrue(dropped.stream().filter(d -> d.is(StackGun.ITEM) && StackGun.name(d).equals(name)).count() == 1, "it did not leave its " + name + " gun once: " + dropped);
                    }
                    List<ItemStack> rounds = dropped.stream().filter(d -> d.is(Items.GOLD_NUGGET)).toList();
                    h.assertTrue(rounds.size() == 1 && rounds.getFirst().getCount() == 3 && rounds.getFirst().getHoverName().getString().equals("long")
                            && HEAVY.equals(TestRounds.of(rounds.getFirst())), "it left rounds " + rounds + ", not 3 of its first's");
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /** When an arm or sidearm item is no gun {@code Firearms} knows, it uses {@code fallback}; known items stay as given. */
    @GameTest(template = MobsGameTests.EMPTY, batch = "sidearm-fallback")
    public static void itFallsBackWhenAnItemIsNoGun(GameTestHelper h) {
        Bandit b = BanditGameTests.bandit(h, new Vec3(2.5, 0, 2.5), ApocMobs.id("gametest/fallback"));
        h.assertTrue(b.getMainHandItem().is(StackGun.ITEM) && StackGun.name(b.getMainHandItem()).equals("long_fb"),
                "unknown primary fell back to " + b.getMainHandItem());
        h.assertTrue(b.stowed().is(StackGun.ITEM) && StackGun.name(b.stowed()).equals("short_fb"),
                "unknown sidearm fell back to " + b.stowed());
        ItemStack known = new ItemStack(Items.CROSSBOW);
        ItemStack unused = new ItemStack(Items.STICK);
        dev.apoc.mobs.bandit.BanditArms.Arm arm = new dev.apoc.mobs.bandit.BanditArms.Arm(
                net.minecraft.util.random.Weight.of(1), known, java.util.Optional.of(unused));
        h.assertTrue(arm.chosen().is(Items.CROSSBOW), "known gun unexpectedly fell back to " + arm.chosen());
        SquadBossGameTests.gone(b);
        h.succeed();
    }

    /**
     * A sidearm with its own {@code marksmanship} is fired as that says, and the tier's is back once it is put away. Drawn
     * with them 8 blocks off, it raises it to fire there (the sidearm's range is 18, the tier's 6) and stands to fight
     * rather than going in; once they are hidden from it, it fires blind as often as the sidearm's {@code blind_fire} says
     * (never), not the tier's (always).
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "sidearm-marksmanship", timeoutTicks = 200, skyAccess = true)
    public static void theSecondUsesItsOwnMarksmanship(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 16.5));
        Bandit b = BanditGameTests.bandit(h, new Vec3(8.5, 0, 0.5), ApocMobs.id("gametest/fallback"));
        b.setPersistenceRequired();
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        b.setTarget(p);
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(6000); // it sees them by day
        h.assertTrue(!b.sidearmOut() && b.shooting().burst().min() == 2 && b.shooting().range() == 6F,
                "primary shooting was " + b.shooting());
        Runnable done = () -> {
            h.getLevel().setDayTime(time);
            TestPlayers.leave(p);
            SquadBossGameTests.gone(b);
        };
        h.startSequence()
                .thenIdle(3)
                .thenExecute(() -> tell(h, b, p, new Vec3(8.5, 0, 8.5)))
                .thenWaitUntil(() -> h.assertTrue(b.sidearmOut() && b.isAiming(),
                        "8 blocks off it does not raise its sidearm to fire: out " + b.sidearmOut() + ", " + b.shooting()))
                // Its next thought, with the sidearm out: it stands to fight.
                .thenWaitUntil(() -> h.assertTrue(b.brain().intent() == Brain.Intent.ENGAGE, "with its sidearm 8 blocks off it is about " + b.brain().intent()))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(b.shooting().burst().min() == 6 && b.shooting().spread() == 3F && b.shooting().range() == 18F,
                                "sidearm shooting did not switch: " + b.shooting());
                        for (int x = 0; x <= 16; x++) for (int y = 0; y <= 3; y++) h.setBlock(x, y, 5, Blocks.STONE);
                    } catch (RuntimeException e) {
                        done.run();
                        throw e;
                    }
                })
                .thenWaitUntil(() -> h.assertTrue(!b.awareness().inSight(p), "it sees them through the wall"))
                .thenIdle(12)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(b.sidearmOut() && b.brain().intent() != Brain.Intent.SUPPRESS,
                                "with its sidearm out it fired blind as its tier would: " + b.brain().intent());
                        for (int x = 0; x <= 16; x++) for (int y = 0; y <= 3; y++) h.setBlock(x, y, 5, Blocks.AIR);
                        tell(h, b, p, new Vec3(8.5, 0, 16.5));
                    } catch (RuntimeException e) {
                        done.run();
                        throw e;
                    }
                })
                .thenWaitUntil(() -> h.assertTrue(!b.sidearmOut(), "sidearm not put away"))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(b.shooting().burst().min() == 2 && b.shooting().range() == 6F,
                                "stowed sidearm did not restore tier shooting: " + b.shooting());
                    } finally {
                        done.run();
                    }
                })
                .thenSucceed();
    }

    /** A gun whose rounds and name are in its stack: it never goes off, and loads ten; its rounds are gold nuggets named for it. */
    static final class StackGun implements Firearm {
        static final Item ITEM = Items.STRUCTURE_VOID;
        private static final StackGun ONE = new StackGun();

        static {
            Firearms.register(stack -> stack.is(ITEM) ? ONE : null);
        }

        private StackGun() {}

        static int rounds(ItemStack stack) {
            CustomData data = stack.get(DataComponents.CUSTOM_DATA);
            return data == null ? 0 : data.copyTag().getInt("rounds");
        }

        static void setRounds(ItemStack stack, int rounds) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt("rounds", rounds));
        }

        static String name(ItemStack stack) {
            CustomData data = stack.get(DataComponents.CUSTOM_DATA);
            return data == null ? "" : data.copyTag().getString("name");
        }

        @Override
        public boolean loaded(Mob by) {
            return rounds(by.getMainHandItem()) > 0;
        }

        @Override
        public boolean fire(Mob by, Vec3 aim, double distance) {
            return false;
        }

        @Override
        public int reload(Mob by) {
            return 5;
        }

        @Override
        public void load(Mob by) {
            setRounds(by.getMainHandItem(), 10);
        }

        @Override
        public List<ItemStack> ammo(Mob by, int rounds) {
            ItemStack nuggets = new ItemStack(Items.GOLD_NUGGET, rounds);
            nuggets.set(DataComponents.CUSTOM_NAME, Component.literal(name(by.getMainHandItem())));
            return List.of(nuggets);
        }
    }
}
