package dev.apoc.mobs.gametest;

import net.minecraft.world.entity.Mob;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Brain;
import dev.apoc.mobs.bandit.Squad;
import dev.apoc.mobs.bandit.ai.FlankGoal;
import dev.apoc.mobs.bandit.ai.FoeGoal;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import dev.apoc.mobs.npc.Senses;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Bandits as a squad (design doc, mobs: the first block of the creature AI, "五"): who is in one, the lead sending one round
 * to the side while the rest keep them down, going round, not all reloading at once, keeping to one target. With the
 * drill tier (gametest data: range 6). Each in a batch of its own, so that no other test's bandits join their squads.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class SquadGameTests {
    private static final ResourceLocation DRILL = ApocMobs.id("gametest/drill");
    private static final long NOON = 6000;
    private static final Senses SHARP = new Senses(48, 360, new Senses.Notice(0.05F, 0), 1, 10, Senses.Modifiers.DEFAULT);

    private SquadGameTests() {}

    /** A drill bandit with a gun that records, standing still unless {@code ai}. */
    static Bandit drill(GameTestHelper h, Vec3 at, boolean ai) {
        return armed(h, at, DRILL, ai);
    }

    static Bandit armed(GameTestHelper h, Vec3 at, ResourceLocation tier, boolean ai) {
        Bandit b = BanditGameTests.bandit(h, at, tier);
        b.setPersistenceRequired(); // with no player near, it would be gone
        SensesGameTests.Recorder.give(b);
        b.tick(); // takes up the gun in its hand
        b.setNoAi(!ai);
        return b;
    }

    /** Those that came into the world near each other, at once, are one squad, six at most; one far off, or later, is not. */
    @GameTest(template = MobsGameTests.ARENA, batch = "squad-join", timeoutTicks = 100)
    public static void thoseThatCameTogetherAreASquad(GameTestHelper h) {
        List<Bandit> seven = new ArrayList<>();
        for (int i = 0; i < 7; i++) seven.add(drill(h, new Vec3(0.5 + i, 0, 0.5), false));
        Bandit far = drill(h, new Vec3(14.5, 0, 14.5), false);
        UUID first = seven.getFirst().squad();
        h.assertTrue(first != null, "it is in no squad");
        for (int i = 1; i < 6; i++) h.assertTrue(first.equals(seven.get(i).squad()), "the " + (i + 1) + "th is not in the squad of the first");
        h.assertTrue(!first.equals(seven.get(6).squad()), "the seventh is in a squad of six");
        h.assertTrue(!far.squad().equals(first) && !far.squad().equals(seven.get(6).squad()), "one 16 blocks off and more joined a squad");
        h.assertTrue(Squad.members(seven.get(2)).size() == 6, "the squad has " + Squad.members(seven.get(2)).size());
        h.runAfterDelay(45, () -> {
            Bandit late = drill(h, new Vec3(3.5, 0, 2.5), false);
            h.assertTrue(!late.squad().equals(first) && !late.squad().equals(seven.get(6).squad()), "one two seconds later joined a squad");
            h.succeed();
        });
    }

    /**
     * With whom they are after out of their sight a while, the lead sends one round to the side (not the hurt one, the
     * nearest of the rest) and has the rest keep them down; once round, seeing them, it is done.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "squad-orders", timeoutTicks = 200)
    public static void theLeadSendsOneRound(GameTestHelper h) {
        Bandit lead = drill(h, new Vec3(5.5, 0, 7.5), false);
        Bandit near = drill(h, new Vec3(8.5, 0, 7), false);
        Bandit hurt = drill(h, new Vec3(10.5, 0, 8.5), false);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 11.5));
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        List<Bandit> all = List.of(lead, near, hurt);
        all.forEach(b -> b.setTarget(p)); // known of, not in sight
        hurt.setHealth(hurt.getMaxHealth() * 0.6F);
        all.forEach(b -> b.brain().think());
        h.assertTrue(all.stream().allMatch(b -> b.brain().intent() == Brain.Intent.SEARCH), "only told of them, they are about "
                + all.stream().map(b -> b.brain().intent().toString()).toList() + ", not going to look");
        Squad.command(lead, Squad.members(lead));
        h.assertTrue(all.stream().allMatch(b -> b.order() == Squad.Order.NONE), "it sent one round at once");
        h.runAfterDelay(65, () -> {
            try {
                Squad.command(lead, Squad.members(lead));
                h.assertTrue(near.order() == Squad.Order.FLANK, "the nearest whole one was told " + near.order());
                h.assertTrue(lead.order() == Squad.Order.SUPPRESS && hurt.order() == Squad.Order.SUPPRESS,
                        "the rest were told " + lead.order() + " and " + hurt.order());
                all.forEach(b -> b.brain().think());
                h.assertTrue(near.brain().intent() == Brain.Intent.FLANK, "the one sent round is about " + near.brain().intent());
                h.assertTrue(lead.brain().intent() == Brain.Intent.SUPPRESS && hurt.brain().intent() == Brain.Intent.SUPPRESS,
                        "the rest are about " + lead.brain().intent() + " and " + hurt.brain().intent());
                // Round the side, it sees them: done.
                near.awareness().update(SHARP, near::isFoe, 24);
                near.brain().think();
                h.assertTrue(near.order() == Squad.Order.NONE && near.brain().intent() == Brain.Intent.ENGAGE,
                        "seeing them, it was told " + near.order() + " and is about " + near.brain().intent());
                Squad.command(lead, Squad.members(lead));
                h.assertTrue(all.stream().noneMatch(b -> b.order() == Squad.Order.FLANK), "it sent another round at once");
            } finally {
                h.getLevel().setDayTime(time);
                TestPlayers.leave(p);
            }
            h.succeed();
        });
    }

    /** How long they have lost sight of whom they are after counts for them only: going after another, it starts again. */
    @GameTest(template = MobsGameTests.ARENA, batch = "squad-hiding", timeoutTicks = 300)
    public static void itCountsForWhomTheyAreAfter(GameTestHelper h) {
        Bandit lead = drill(h, new Vec3(6.5, 0, 4.5), false), mate = drill(h, new Vec3(10.5, 0, 4.5), false);
        ServerPlayer first = TestPlayers.fighter(h, new Vec3(4.5, 0, 12.5)), then = TestPlayers.fighter(h, new Vec3(12.5, 0, 12.5));
        List.of(lead, mate).forEach(b -> b.setTarget(first));
        Squad.command(lead, Squad.members(lead));
        h.startSequence()
                .thenIdle(65)
                .thenExecute(() -> {
                    List.of(lead, mate).forEach(b -> b.setTarget(then));
                    Squad.command(lead, Squad.members(lead));
                    h.assertTrue(lead.order() == Squad.Order.NONE && mate.order() == Squad.Order.NONE, "it sent one round after another at once");
                })
                .thenIdle(65)
                .thenExecute(() -> {
                    Squad.command(lead, Squad.members(lead));
                    h.assertTrue(lead.order() == Squad.Order.FLANK || mate.order() == Squad.Order.FLANK, "three seconds on, it sent none round");
                    TestPlayers.leave(first);
                    TestPlayers.leave(then);
                })
                .thenSucceed();
    }

    /** Where one goes round to: a quarter turn and less about them, away from its mates, as far as it is but 6 to 14 blocks. */
    @GameTest(template = MobsGameTests.EMPTY, batch = "squad-round")
    public static void whereItGoesRound(GameTestHelper h) {
        Vec3 at = Vec3.ZERO;
        Vec3 alone = FlankGoal.goal(at, new Vec3(0, 0, -8), new Vec3(0, 0, -8));
        h.assertTrue(Math.abs(alone.length() - 8) < 1e-6, "it goes " + alone.length() + " from them, not 8");
        h.assertTrue(Math.abs(degrees(alone, new Vec3(0, 0, -8)) - 75) < 1e-3, "it goes round " + degrees(alone, new Vec3(0, 0, -8)) + " degrees");
        Vec3 away = FlankGoal.goal(at, new Vec3(-4, 0, -6), new Vec3(0, 0, -8));
        h.assertTrue(away.x > 0, "with its mates to the west it goes round to the west: " + away);
        Vec3 other = FlankGoal.goal(at, new Vec3(4, 0, -6), new Vec3(0, 0, -8));
        h.assertTrue(other.x < 0, "with its mates to the east it goes round to the east: " + other);
        h.assertTrue(Math.abs(FlankGoal.goal(at, new Vec3(0, 0, -30), new Vec3(0, 0, -30)).length() - 14) < 1e-6, "from afar it goes in to 14");
        h.assertTrue(Math.abs(FlankGoal.goal(at, new Vec3(0, 0, -2), new Vec3(0, 0, -2)).length() - 6) < 1e-6, "from near it goes out to 6");
        h.succeed();
    }

    private static double degrees(Vec3 a, Vec3 b) {
        return Math.toDegrees(Math.acos(a.normalize().dot(b.normalize())));
    }

    /** Sent round, it goes round the wall they hide behind, all the way round or till it sees them. */
    @GameTest(template = MobsGameTests.ARENA, batch = "squad-flank", timeoutTicks = 300)
    public static void itGoesRound(GameTestHelper h) {
        for (int x = 4; x <= 12; x++) for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(x, y, 8), Blocks.STONE);
        Bandit lead = drill(h, new Vec3(6.5, 0, 4.5), false);
        Bandit mate = drill(h, new Vec3(10.5, 0, 4.5), false);
        // The nearest of them, and to one side: from the very middle a step of its own would send it round the other way.
        Bandit goer = drill(h, new Vec3(9.5, 0, 5.5), false);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 10.5));
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        List.of(lead, mate, goer).forEach(b -> b.setTarget(p));
        Squad.command(lead, Squad.members(lead));
        Vec3 spot = FlankGoal.goal(p.position(), lead.position().add(mate.position()).scale(0.5), goer.position());
        boolean[] going = {false}, stopped = {false};
        h.onEachTick(() -> {
            if (goer.isNoAi()) return;
            boolean round = goer.brain().intent() == Brain.Intent.FLANK;
            if (round) going[0] = true;
            else if (going[0] && !goer.awareness().inSight(p) && goer.position().distanceTo(spot) > 2.5) stopped[0] = true;
        });
        h.startSequence()
                .thenIdle(65)
                .thenExecute(() -> {
                    Squad.command(lead, Squad.members(lead));
                    h.assertTrue(goer.order() == Squad.Order.FLANK, "it was told " + goer.order());
                    goer.setNoAi(false);
                })
                .thenWaitUntil(() -> h.assertTrue(goer.awareness().inSight(p), "it has not got round: at " + h.relativeVec(goer.position())
                        + ", about " + goer.brain().intent()))
                .thenExecute(() -> {
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(p);
                    h.assertTrue(going[0] && !stopped[0], "it stopped going round short of " + h.relativeVec(spot) + ", not seeing them");
                })
                .thenSucceed();
    }

    /** Both empty at once, one waits while the other reloads. */
    @GameTest(template = MobsGameTests.ARENA, batch = "squad-reload", timeoutTicks = 400)
    public static void theyDoNotAllReloadAtOnce(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 4.5));
        Bandit a = drill(h, new Vec3(6.5, 0, 8.5), true), b = drill(h, new Vec3(10.5, 0, 8.5), true);
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        Magazine ga = Magazine.give(a, 2), gb = Magazine.give(b, 2);
        for (Bandit one : List.of(a, b)) {
            one.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            one.setLoads(10);
            one.setTarget(p);
        }
        boolean[] together = {false};
        int[] waited = {0};
        h.onEachTick(() -> {
            if (a.hands().reloading() && b.hands().reloading()) together[0] = true;
            if (a.hands().waiting() || b.hands().waiting()) waited[0]++;
        });
        h.startSequence()
                .thenWaitUntil(() -> {
                    h.assertFalse(together[0], "both reloaded at once");
                    h.assertTrue(ga.fired >= 8 && gb.fired >= 8, "they fired " + ga.fired + " and " + gb.fired);
                })
                .thenExecute(() -> {
                    h.assertTrue(waited[0] > 0, "neither waited");
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /** Of those it sees, it turns to its lead's one, unless another is much nearer. */
    @GameTest(template = MobsGameTests.ARENA, batch = "squad-focus", timeoutTicks = 300)
    public static void theyKeepToOneTarget(GameTestHelper h) {
        Bandit lead = drill(h, new Vec3(3.5, 0, 12.5), false);
        Bandit other = drill(h, new Vec3(8.5, 0, 8.5), true);
        other.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        ServerPlayer nearer = TestPlayers.fighter(h, new Vec3(7, 0, 7));
        // The lead's comes after: the two are nearly as near, and which it noticed first it would keep to.
        ServerPlayer[] leads = {null};
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        // It sees all round, at once: which it goes for is the point. By its own eyes it sees a third of the way round, and
        // with nobody to go for it looks about: looking away before it noticed the nearer one, it could turn away for good.
        h.onEachTick(() -> other.awareness().update(SHARP, other::isFoe, 24));
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(other.getTarget() == nearer, "on its own it does not go for the nearest"))
                .thenExecute(() -> {
                    leads[0] = TestPlayers.fighter(h, new Vec3(8.5, 0, 6.2));
                    lead.setTarget(leads[0]);
                })
                .thenWaitUntil(() -> h.assertTrue(other.getTarget() == leads[0], "it does not turn to its lead's"))
                .thenExecute(() -> {
                    Vec3 far = h.absoluteVec(new Vec3(8.5, 0, 2.5));
                    leads[0].teleportTo(far.x, far.y, far.z);
                })
                .thenWaitUntil(() -> h.assertTrue(other.getTarget() == nearer, "with its lead's much further, it does not turn back"))
                .thenExecute(() -> {
                    h.getLevel().setDayTime(time);
                    TestPlayers.leave(leads[0]);
                    TestPlayers.leave(nearer);
                })
                .thenSucceed();
    }

    /** A gun with a magazine of so many rounds, a second to reload, that counts what it fires. */
    private static final class Magazine {
        private static final Item ITEM = Items.ECHO_SHARD;
        private static final Map<Bandit, Magazine> GUNS = new HashMap<>();
        private static final Firearm BY_BANDIT = new Firearm() {
            @Override
            public boolean loaded(Mob by) {
                Magazine m = GUNS.get(by);
                return m != null && m.rounds > 0;
            }

            @Override
            public boolean fire(Mob by, Vec3 aim, double distance) {
                Magazine m = GUNS.get(by);
                m.rounds--;
                m.fired++;
                return true;
            }

            @Override
            public int reload(Mob by) {
                return 20;
            }

            @Override
            public void load(Mob by) {
                Magazine m = GUNS.get(by);
                if (m != null) m.rounds = m.size;
            }
        };

        static {
            Firearms.register(stack -> stack.is(ITEM) ? BY_BANDIT : null);
        }

        private final int size;
        int rounds, fired;

        private Magazine(int size) {
            this.size = rounds = size;
        }

        static Magazine give(Bandit b, int size) {
            Magazine m = new Magazine(size);
            GUNS.put(b, m);
            b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ITEM));
            return m;
        }
    }
}
