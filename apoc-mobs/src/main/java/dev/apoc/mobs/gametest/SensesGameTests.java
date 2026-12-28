package dev.apoc.mobs.gametest;

import net.minecraft.world.entity.Mob;
import dev.apoc.lib.event.NearMissEvent;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.BanditTier;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.npc.Awareness;
import dev.apoc.mobs.npc.Marksmanship;
import dev.apoc.mobs.npc.Senses;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * How bandits see, hear and shoot (design doc, mobs: the first block of the creature AI). Most look on their own, with
 * senses given here and the clock run by hand: a bandit without AI, facing north, someone ten blocks before it.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class SensesGameTests {
    private static final long NOON = 6000, MIDNIGHT = 18000;
    /** Seeing 48 blocks, noticing in 0.6 s and 0.02 s a block more: someone ten blocks off in 0.8 s, eight looks. */
    private static final Senses PLAIN = new Senses(48, 120, new Senses.Notice(0.6F, 0.02F), 1, 10, Senses.Modifiers.DEFAULT);
    private static final Vec3 BANDIT = new Vec3(8.5, 0, 14.5), BEFORE = new Vec3(8.5, 0, 4.5);

    private SensesGameTests() {}

    /** A bandit that does nothing of itself, facing north: what it knows changes only as the test has it look. */
    private static Bandit still(GameTestHelper h, Vec3 at) {
        Bandit b = BanditGameTests.bandit(h, at, BanditTier.THUG);
        b.setNoAi(true);
        return b;
    }

    /** Shelled from the ark, nobody on the ground goes to look for the gunner at the gunner's place aboard. */
    @GameTest(template = MobsGameTests.ARENA, batch = "shelled_from_the_ark")
    public static void aGunnerInAnotherDimensionIsNotLookedForHere(GameTestHelper h) {
        LivingEntity gunner = EntityType.VILLAGER.create(h.getLevel().getServer().getLevel(Level.NETHER));
        gunner.setPos(-22, 201, 22);
        Bandit b = still(h, BANDIT);
        h.assertTrue(b.hurt(h.getLevel().damageSources().explosion(null, gunner), 1), "the shell did not hurt the bandit");
        h.assertTrue(b.awareness().clue() == null && b.awareness().of(gunner) == null, "the bandit goes to look at " + b.awareness().clue());

        Infected elite = h.spawn(InfectedTypes.RUNNER_ELITE.get(), BEFORE), about = h.spawn(InfectedTypes.RUNNER.get(), BEFORE.add(2, 0, 0));
        elite.setNoAi(true);
        about.setNoAi(true);
        elite.callForHelp(h.getLevel(), gunner);
        h.assertTrue(about.lead() != null && about.lead().distanceTo(elite.position()) < 1e-3, "called for help, the infected go to " + about.lead());
        h.succeed();
    }

    /** How many looks it takes {@code b} to notice {@code p}, with {@code senses}; -1 if not in a hundred. */
    private static int looks(Bandit b, ServerPlayer p, Senses senses) {
        for (int i = 1; i <= 100; i++) {
            b.awareness().update(senses, b::isFoe, 24);
            if (b.awareness().of(p) != null) return i;
        }
        return -1;
    }

    /** How many looks noticing {@code p} should take {@code b}, by {@code senses}, times {@code factor}. */
    private static int expected(Bandit b, ServerPlayer p, Senses senses, double factor) {
        double seconds = senses.noticeSeconds(b.getEyePosition().distanceTo(p.getEyePosition())) * factor;
        return (int) Math.ceil(seconds / (Awareness.UPDATE / 20.0) - 1e-6);
    }

    /** Runs {@code test} at {@code time} of day, once the sky has caught up with it (a tick later), and puts the time back. */
    private static void at(GameTestHelper h, long time, Runnable test) {
        long was = h.getLevel().getDayTime();
        h.getLevel().setDayTime(time);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    try {
                        test.run();
                    } finally {
                        h.getLevel().setDayTime(was);
                    }
                })
                .thenSucceed();
    }

    /** Noticing takes as long as the senses say: longer further off, and longer crouching; halfway, it looks that way. */
    @GameTest(template = MobsGameTests.ARENA, batch = "senses-notice")
    public static void noticingTakesTime(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, BEFORE);
        at(h, NOON, () -> {
            try {
                Bandit b = still(h, BANDIT);
                int should = expected(b, p, PLAIN, 1);
                for (int i = 0; i < should / 2; i++) b.awareness().update(PLAIN, b::isFoe, 24);
                h.assertTrue(b.awareness().of(p) == null && b.awareness().noticing(p) >= 0.45F && b.awareness().suspected(0.4F) == p,
                        "halfway it notices " + b.awareness().noticing(p));
                int near = should / 2 + looks(b, p, PLAIN);
                h.assertTrue(should == 8 && near == should, "ten blocks off it noticed after " + near + " looks, not " + should);
                Bandit crouched = still(h, BANDIT.add(1, 0, 0));
                p.setPose(Pose.CROUCHING);
                int down = looks(crouched, p, PLAIN), downShould = expected(crouched, p, PLAIN, 1.5);
                p.setPose(Pose.STANDING);
                h.assertTrue(down == downShould, "crouching it noticed after " + down + " looks, not " + downShould);
                Bandit slow = still(h, BANDIT.add(-1, 0, 0));
                Senses dull = new Senses(48, 120, new Senses.Notice(0.6F, 0.1F), 1, 10, Senses.Modifiers.DEFAULT);
                int far = looks(slow, p, dull), farShould = expected(slow, p, dull, 1);
                h.assertTrue(far == farShould && far > near, "with 0.1 s a block more it noticed after " + far + " looks, not " + farShould);
            } finally {
                TestPlayers.leave(p);
            }
        });
    }

    /** By night one is seen not half as far; with a lamp on, further than by day. */
    @GameTest(template = MobsGameTests.ARENA, batch = "senses-dark")
    public static void theDarkAndLamps(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, BEFORE);
        Senses near = new Senses(20, 120, new Senses.Notice(0.1F, 0), 1, 10, Senses.Modifiers.DEFAULT);
        Predicate<LivingEntity> was = Targets.setLitForTests(e -> false);
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(MIDNIGHT);
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> {
                    Bandit b = still(h, BANDIT);
                    h.assertTrue(looks(b, p, near) == -1, "by night it saw one ten blocks off, seeing seven");
                    Targets.setLitForTests(e -> e == p);
                    h.assertTrue(looks(b, p, near) > 0, "by night it did not see one with a lamp on");
                    Targets.setLitForTests(e -> false);
                    h.getLevel().setDayTime(NOON);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    h.assertTrue(looks(still(h, BANDIT.add(1, 0, 0)), p, near) > 0, "by day it did not see one ten blocks off");
                    Targets.setLitForTests(was);
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /** Behind it, it sees no one; it hears them, near where they are. */
    @GameTest(template = MobsGameTests.ARENA, batch = "senses-behind")
    public static void behindItHearsOnly(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 4.5));
        at(h, NOON, () -> {
            try {
                // A veteran: it always goes to see what it hears (a thug only some of the time).
                Bandit b = BanditGameTests.bandit(h, new Vec3(8.5, 0, 0.5), ApocMobs.id("veteran"));
                b.setNoAi(true);
                h.assertTrue(looks(b, p, PLAIN) == -1, "it saw one behind it");
                NoiseEvent.post(h.getLevel(), p.position(), 16, ApocMobs.id("test"), p);
                Awareness.Clue clue = b.awareness().clue();
                h.assertTrue(clue != null && clue.at().distanceTo(p.position()) <= 4 * 0.15 * Math.sqrt(2) + 1e-6, "it heard " + clue);
                Bandit deaf = still(h, new Vec3(2.5, 0, 0.5));
                NoiseEvent.post(h.getLevel(), p.position(), 2, ApocMobs.id("test"), p);
                h.assertTrue(deaf.awareness().clue() == null, "it heard a noise that does not carry so far");
            } finally {
                TestPlayers.leave(p);
            }
        });
    }

    /** Only partly in sight, noticing takes half as long again; hidden, never; under cover, crouching, as the cover has it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "senses-cover")
    public static void coverAndConcealment(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, BEFORE);
        ToDoubleFunction<LivingEntity> was = Awareness.setConcealmentForTests(e -> e == p ? 2 : 0);
        at(h, NOON, () -> {
            try {
                Bandit open = still(h, BANDIT);
                h.assertTrue(looks(open, p, PLAIN) == expected(open, p, PLAIN, 1), "unhidden, standing, cover counted");
                Bandit hiding = still(h, BANDIT.add(1, 0, 0));
                p.setPose(Pose.CROUCHING);
                int hidden = looks(hiding, p, PLAIN), hiddenShould = expected(hiding, p, PLAIN, 1.5 * 3);
                p.setPose(Pose.STANDING);
                h.assertTrue(hidden == hiddenShould, "crouching in cover of 2, it noticed after " + hidden + " looks, not " + hiddenShould);
                Awareness.setConcealmentForTests(e -> 0);
                // A wall knee-high just before them: their legs out of sight, chest and head not.
                for (int x = 6; x <= 11; x++) h.setBlock(new BlockPos(x, 0, 5), Blocks.STONE);
                Bandit partial = still(h, BANDIT.add(-1, 0, 0));
                int partly = looks(partial, p, PLAIN), partlyShould = expected(partial, p, PLAIN, 1.5);
                h.assertTrue(partly == partlyShould, "partly hidden it noticed after " + partly + " looks, not " + partlyShould);
                for (int x = 6; x <= 11; x++) for (int y = 1; y < 3; y++) h.setBlock(new BlockPos(x, y, 5), Blocks.STONE);
                h.assertTrue(looks(still(h, BANDIT.add(2, 0, 0)), p, PLAIN) == -1, "it saw one behind a wall");
            } finally {
                Awareness.setConcealmentForTests(was);
                TestPlayers.leave(p);
            }
        });
    }

    /** Hit from behind, it knows by whom at once; by someone out of sight, it has a clue where. Shot, not struck, it is shaken. */
    @GameTest(template = MobsGameTests.ARENA, batch = "senses-hit")
    public static void hitItKnowsByWhom(GameTestHelper h) {
        ServerPlayer behind = TestPlayers.fighter(h, new Vec3(8.5, 0, 3.5)), walled = TestPlayers.fighter(h, new Vec3(2.5, 0, 3.5));
        at(h, NOON, () -> {
            try {
                Bandit b = still(h, new Vec3(8.5, 0, 0.5));
                b.hurt(h.getLevel().damageSources().playerAttack(behind), 1);
                h.assertTrue(b.awareness().of(behind) != null, "hit from behind it did not know by whom");
                h.assertTrue(b.awareness().suppression() == 0, "struck up close, it was shaken: " + b.awareness().suppression());
                Arrow arrow = new Arrow(h.getLevel(), behind, new ItemStack(Items.ARROW), null);
                b.invulnerableTime = 0;
                b.hurt(h.getLevel().damageSources().arrow(arrow, behind), 1);
                h.assertTrue(b.awareness().suppression() >= 0.59F, "shot, it was not shaken: " + b.awareness().suppression());
                for (int x = 1; x <= 4; x++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 2), Blocks.STONE);
                Bandit other = still(h, new Vec3(2.5, 0, 0.5));
                other.hurt(h.getLevel().damageSources().playerAttack(walled), 1);
                h.assertTrue(other.awareness().of(walled) == null && other.awareness().clue() != null, "hit from behind a wall it knew by whom, or not where");
            } finally {
                TestPlayers.leave(behind);
                TestPlayers.leave(walled);
            }
        });
    }

    /** Spotting someone, it tells the bandits near, who know of them a moment later; out of sight past its memory, it forgets. */
    @GameTest(template = MobsGameTests.ARENA, batch = "senses-tell", timeoutTicks = 200)
    public static void itTellsAndForgets(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, BEFORE);
        Senses brief = new Senses(48, 120, new Senses.Notice(0.1F, 0), 1, 1, Senses.Modifiers.DEFAULT);
        long was = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        Bandit spotter = still(h, BANDIT), mate = still(h, new Vec3(14.5, 0, 14.5));
        mate.setYHeadRot(0); // facing away
        h.startSequence()
                .thenIdle(2)
                .thenExecute(() -> h.assertTrue(looks(spotter, p, brief) > 0 && looks(mate, p, brief) == -1, "the spotter did not see them, or its mate did"))
                .thenIdle(21)
                .thenExecute(() -> {
                    mate.awareness().update(brief, mate::isFoe, 24);
                    h.assertTrue(mate.awareness().of(p) != null, "it was not told");
                    spotter.awareness().update(brief, spotter::isFoe, 24);
                    for (int x = 6; x <= 11; x++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 10), Blocks.STONE);
                    spotter.awareness().update(brief, spotter::isFoe, 24);
                    h.assertTrue(spotter.awareness().of(p) != null && !spotter.awareness().inSight(p), "out of sight it forgot at once, or still sees them");
                })
                .thenIdle(21)
                .thenExecute(() -> {
                    spotter.awareness().update(brief, spotter::isFoe, 24);
                    h.assertTrue(spotter.awareness().of(p) == null, "a second out of sight, with a second's memory, it still knows of them");
                    h.getLevel().setDayTime(was);
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /** Rounds from its foes going past it shake it, each once; enough of them, it holds its fire until it has calmed. */
    @GameTest(template = MobsGameTests.ARENA, batch = "senses-suppressed", timeoutTicks = 600)
    public static void nearMissesPinItDown(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, BEFORE);
        Bandit b = still(h, BANDIT);
        Vec3 at = b.position();
        Arrow past = new Arrow(h.getLevel(), p, new ItemStack(Items.ARROW), null);
        past.setPos(at.x + 1.5, at.y + 1, at.z - 3);
        past.setDeltaMovement(0, 0, 6);
        h.getLevel().addFreshEntity(past);
        b.awareness().suppress(b::isFoe);
        b.awareness().suppress(b::isFoe);
        Arrow wide = new Arrow(h.getLevel(), p, new ItemStack(Items.ARROW), null);
        wide.setPos(at.x + 4, at.y + 1, at.z - 3);
        wide.setDeltaMovement(0, 0, 6);
        h.getLevel().addFreshEntity(wide);
        b.awareness().suppress(b::isFoe);
        float shaken = b.awareness().suppression();
        past.discard();
        wide.discard();
        h.assertTrue(Math.abs(shaken - 0.3F) < 1e-4, "one near miss, counted once, and one wide of it shook it by " + shaken);
        // Pinned, it holds its fire; calmed down, it shoots.
        Bandit shooter = BanditGameTests.bandit(h, BANDIT.add(2, 0, 0), BanditTier.THUG);
        shooter.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Recorder gun = Recorder.give(shooter);
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        // Told of them, so as not to wait on its looking about: it turns to where they are.
        shooter.setTarget(p);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(shooter.awareness().of(p) != null, "it has not taken them in"))
                .thenExecute(() -> shooter.awareness().setSuppression(1))
                .thenIdle(30)
                .thenExecute(() -> h.assertTrue(gun.shots.isEmpty() && shooter.hands().pinned(), "pinned, it fired " + gun.shots.size()))
                .thenWaitUntil(() -> h.assertTrue(!gun.shots.isEmpty(), "calmed, it has not fired"))
                .thenExecute(() -> {
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /**
     * Rounds that are no entities, such as the AA turret's, go past it by lib's {@link NearMissEvent}: a foe's within two
     * blocks shakes it as one it sees would; one wide of it, a mate's, or no one's does not.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "senses-suppressed")
    public static void roundsThatAreNoEntitiesShakeItToo(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, BEFORE);
        Bandit b = still(h, BANDIT), mate = still(h, BANDIT.add(3, 0, 0));
        ResourceLocation round = ResourceLocation.fromNamespaceAndPath("apoc_test", "round");
        Vec3 at = b.position().add(1.5, 1, 0);
        try {
            NeoForge.EVENT_BUS.post(new NearMissEvent(h.getLevel(), b, p, round, new NearMissEvent.Pass(20, at, 1.2), 0));
            NeoForge.EVENT_BUS.post(new NearMissEvent(h.getLevel(), b, p, round, new NearMissEvent.Pass(20, at, 3), 0));
            NeoForge.EVENT_BUS.post(new NearMissEvent(h.getLevel(), b, mate, round, new NearMissEvent.Pass(20, at, 0.5), 0));
            NeoForge.EVENT_BUS.post(new NearMissEvent(h.getLevel(), b, null, round, new NearMissEvent.Pass(20, at, 0.5), 0));
            float shaken = b.awareness().suppression();
            h.assertTrue(Math.abs(shaken - 0.3F) < 1e-4, "one near miss of a foe's, and others not, shook it by " + shaken);
            h.assertTrue(mate.awareness().suppression() == 0, "its mate was shaken by a round past another");
        } finally {
            TestPlayers.leave(p);
        }
        h.succeed();
    }

    /** It aims only at what of them it sees: with all but their head behind a wall, at their head, though it seldom would. */
    @GameTest(template = MobsGameTests.ARENA, batch = "senses-aim", timeoutTicks = 900)
    public static void itAimsAtWhatItSees(GameTestHelper h) {
        // A wall chest-high right before them: a block and a slab on it.
        for (int x = 6; x <= 11; x++) {
            h.setBlock(new BlockPos(x, 0, 9), Blocks.STONE);
            h.setBlock(new BlockPos(x, 1, 9), Blocks.STONE_SLAB);
        }
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 8.2));
        Bandit b = BanditGameTests.bandit(h, new Vec3(8.5, 0, 16.5), ApocMobs.id("veteran"));
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Recorder gun = Recorder.give(b);
        b.setTarget(p);
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(gun.shots.size() >= 30, "it has fired " + gun.shots.size()))
                .thenExecute(() -> {
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(p);
                    List<Marksmanship.Part> parts = gun.shots.stream().map(Recorder.Shot::part).toList();
                    h.assertTrue(parts.stream().allMatch(part -> part == Marksmanship.Part.HEAD), "it aimed at " + parts);
                })
                .thenSucceed();
    }

    /** It keeps to whom it is after while another is about as near; one much nearer, it turns to. */
    @GameTest(template = MobsGameTests.ARENA, batch = "senses-keep")
    public static void itKeepsToWhomItIsAfter(GameTestHelper h) {
        ServerPlayer first = TestPlayers.fighter(h, new Vec3(8.5, 0, 9.5)), second = TestPlayers.fighter(h, new Vec3(10.5, 0, 9.0));
        at(h, NOON, () -> {
            try {
                Bandit b = still(h, BANDIT);
                b.awareness().tell(first, first.position(), 0);
                b.awareness().tell(second, second.position(), 0);
                b.awareness().update(PLAIN, b::isFoe, 24);
                dev.apoc.mobs.bandit.ai.FoeGoal goal = new dev.apoc.mobs.bandit.ai.FoeGoal(b);
                h.assertTrue(goal.canUse(), "it goes for no one");
                goal.start();
                h.assertTrue(b.getTarget() == first, "it went for " + b.getTarget() + ", not the nearer");
                second.teleportTo(h.absoluteVec(new Vec3(9.0, 0, 9.8)).x, second.getY(), h.absoluteVec(new Vec3(9.0, 0, 9.8)).z);
                b.awareness().update(PLAIN, b::isFoe, 24);
                goal.tick();
                h.assertTrue(b.getTarget() == first, "it turned to one hardly nearer");
                Vec3 close = h.absoluteVec(new Vec3(8.5, 0, 12.5));
                second.teleportTo(close.x, second.getY(), close.z);
                b.awareness().update(PLAIN, b::isFoe, 24);
                goal.tick();
                h.assertTrue(b.getTarget() == second, "it did not turn to one much nearer");
            } finally {
                TestPlayers.leave(first);
                TestPlayers.leave(second);
            }
        });
    }

    /** The straying goes as the marksmanship says, and the parts aimed at are among those in sight. */
    @GameTest(template = MobsGameTests.EMPTY)
    public static void marksmanship(GameTestHelper h) {
        Marksmanship thug = Marksmanship.of(BanditTier.THUG), veteran = Marksmanship.of(ApocMobs.id("veteran"));
        near(h, "settling", thug.straying(0, 0, 0, false, 0, false, false), 2);
        near(h, "settled", thug.straying(2, 0, 0, false, 0, false, false), 1);
        near(h, "the third of a burst", thug.straying(2, 2, 0, false, 0, false, false), 1.5);
        near(h, "at one running", thug.straying(2, 0, 2, false, 0, false, false), 2);
        near(h, "at one walking", thug.straying(2, 0, 1, false, 0, false, false), 1.4);
        near(h, "on the move", thug.straying(2, 0, 0, true, 0, false, false), 2);
        near(h, "half suppressed", thug.straying(2, 0, 0, false, 0.5, false, false), 2);
        near(h, "hurt and with them hard to make out", thug.straying(2, 0, 0, false, 0, true, true), 2.25);
        RandomSource random = RandomSource.create(1);
        Map<Marksmanship.Part, Integer> near = new HashMap<>(), far = new HashMap<>();
        EnumSet<Marksmanship.Part> top = EnumSet.of(Marksmanship.Part.HEAD, Marksmanship.Part.CHEST);
        for (int i = 0; i < 1000; i++) {
            near.merge(veteran.pick(top, 10, random), 1, Integer::sum);
            far.merge(veteran.pick(top, 40, random), 1, Integer::sum);
        }
        h.assertTrue(near.keySet().equals(top) && near.get(Marksmanship.Part.HEAD) > 180 && near.get(Marksmanship.Part.HEAD) < 320,
                "near, with head and chest in sight, it aimed at " + near);
        h.assertTrue(far.keySet().equals(EnumSet.of(Marksmanship.Part.CHEST)), "far off it aimed at " + far);
        h.assertTrue(thug.pick(EnumSet.noneOf(Marksmanship.Part.class), 10, random) == null, "it aimed at nothing in sight");
        h.assertTrue(thug.pick(EnumSet.of(Marksmanship.Part.HEAD), 10, random) == Marksmanship.Part.HEAD, "with only the head in sight, it aimed elsewhere");
        h.succeed();
    }

    /** Dead, it leaves the same rounds for its gun however many it fired: a crossbow's, arrows, as its tier says. */
    @GameTest(template = MobsGameTests.ARENA, batch = "senses-drop")
    public static void itLeavesASetNumberOfRounds(GameTestHelper h) {
        Marksmanship.Range drop = BanditTier.of(BanditTier.THUG).ammoDrop();
        for (int i = 0; i < 4; i++) {
            Bandit b = still(h, new Vec3(4.5 + i * 2, 0, 8.5));
            b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
            b.hands().gun();
            List<ItemStack> dropped = new ArrayList<>();
            Consumer<LivingDropsEvent> see = e -> {
                if (e.getEntity() == b) for (ItemEntity item : e.getDrops()) dropped.add(item.getItem().copy());
            };
            NeoForge.EVENT_BUS.addListener(see);
            b.setNoAi(false);
            b.tick();
            b.hurt(h.getLevel().damageSources().generic(), 1000);
            NeoForge.EVENT_BUS.unregister(see);
            int arrows = dropped.stream().filter(s -> s.is(Items.ARROW)).mapToInt(ItemStack::getCount).sum();
            h.assertTrue(arrows >= drop.min() && arrows <= drop.max(), "it left " + arrows + " arrows, not " + drop);
        }
        h.succeed();
    }

    private static void near(GameTestHelper h, String what, double is, double should) {
        h.assertTrue(Math.abs(is - should) < 1e-4, what + ": " + is + ", not " + should);
    }

    /** A gun that notes where each round was aimed from, and which way. */
    static final class Recorder {
        private static final Item ITEM = Items.KNOWLEDGE_BOOK;
        private static final Map<Bandit, Recorder> GUNS = new HashMap<>();
        private static final Firearm BY_BANDIT = new Firearm() {
            @Override
            public boolean loaded(Mob by) {
                return true;
            }

            @Override
            public boolean fire(Mob by, Vec3 aim, double distance) {
                Recorder gun = GUNS.get(by);
                if (gun != null) gun.shots.add(new Shot(by.getEyePosition(), aim, ((Bandit) by).hands().aimingAt()));
                return true;
            }

            @Override
            public int reload(Mob by) {
                return 1;
            }

            @Override
            public void load(Mob by) {}
        };

        static {
            Firearms.register(stack -> stack.is(ITEM) ? BY_BANDIT : null);
        }

        record Shot(Vec3 from, Vec3 aim, Marksmanship.Part part) {}

        final List<Shot> shots = new ArrayList<>();

        static Recorder give(Bandit b) {
            Recorder gun = new Recorder();
            GUNS.put(b, gun);
            b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ITEM));
            return gun;
        }
    }
}
