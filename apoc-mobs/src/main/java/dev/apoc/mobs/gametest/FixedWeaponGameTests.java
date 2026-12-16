package dev.apoc.mobs.gametest;

import dev.apoc.lib.service.FixedWeaponQuery;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Brain;
import dev.apoc.mobs.bandit.Gunnery;
import dev.apoc.mobs.npc.Marksmanship;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Bandits on fixed weapons (design doc, mobs: the first block of the creature AI, "六"), with a stand-in for apoc-facility's
 * weapons ({@link StubWeapons}; the gunner is not seated there, and each round is noted where it was aimed). The drill
 * tier (gametest data) mans weapons as readily as a veteran. Each test is a batch of its own: the stand-in is the only
 * weapons there are while it runs.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class FixedWeaponGameTests {
    private static final ResourceLocation DRILL = ApocMobs.id("gametest/drill");
    private static final long NOON = 6000;
    private static final Vec3 NORTH = new Vec3(0, 0, -1);

    private FixedWeaponGameTests() {}

    /**
     * A drill bandit at {@code at}, its gun taken up, standing still unless {@code ai}. Taking up the gun takes a tick of its
     * own, before the test has told it of anyone. A bandit thinks every {@link Brain#EVERY} ticks, on which ones by its id,
     * so now and then it thinks on that tick: with nobody to fight, it stands guard on a weapon near its home that is a
     * post, and which weapons are posts goes by where they stand, so by where the test was put. It would keep that weapon
     * from the one the test meant it for (one standing still, for good). So on that tick no weapon is a post; the tests
     * that want posts say which.
     */
    private static Bandit bandit(GameTestHelper h, Vec3 at, boolean ai) {
        Bandit b = BanditGameTests.bandit(h, at, DRILL);
        b.setPersistenceRequired();
        SensesGameTests.Recorder.give(b);
        Predicate<BlockPos> posts = Gunnery.setPostsForTests(pos -> false);
        try {
            b.tick();
        } finally {
            Gunnery.setPostsForTests(posts);
        }
        b.setNoAi(!ai);
        return b;
    }

    /** The stand-in in place, ticking, and everything put back when {@code done} runs. */
    private static StubWeapons weapons(GameTestHelper h, Runnable[] done) {
        StubWeapons stub = new StubWeapons();
        FixedWeaponQuery was = Gunnery.setWeaponsForTests(stub);
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        h.onEachTick(() -> stub.tick(h.getLevel().getGameTime()));
        done[0] = () -> {
            Gunnery.setWeaponsForTests(was);
            h.getLevel().setDayTime(time);
        };
        return stub;
    }

    private static void knows(Bandit b, ServerPlayer p) {
        b.awareness().tell(p, p.position(), 0);
        b.setTarget(p);
    }

    private static Vec3 chest(ServerPlayer p) {
        return p.position().add(0, p.getBbHeight() * Marksmanship.Part.CHEST.height, 0);
    }

    /** In a fight, it walks to a machine gun that covers them, mans it and fires at them, the rounds coming off the gun's. */
    @GameTest(template = MobsGameTests.ARENA, batch = "fixed-man", timeoutTicks = 300)
    public static void itMansAGunThatCoversThem(GameTestHelper h) {
        Runnable[] done = {null};
        StubWeapons stub = weapons(h, done);
        StubWeapons.Gun mg = stub.add(h.absolutePos(new BlockPos(8, 0, 9)), FixedWeaponQuery.Kind.MACHINE_GUN, NORTH, 0, 60, 40);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        Bandit b = bandit(h, new Vec3(3.5, 0, 12.5), true);
        knows(b, p);
        int[] pinnedAt = {0};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(mg.gunner == b, "it has not manned the gun: about " + b.brain().intent()))
                .thenWaitUntil(() -> h.assertTrue(mg.shots.size() >= 16, "it fired " + mg.shots.size()))
                // Pinned down, it keeps its head down on the gun as on its feet.
                .thenExecuteFor(3, () -> {
                    b.awareness().setSuppression(1);
                    pinnedAt[0] = mg.shots.size();
                })
                .thenExecuteFor(40, () -> {
                    b.awareness().setSuppression(1);
                    h.assertTrue(mg.shots.size() == pinnedAt[0], "pinned down, it fired on");
                })
                .thenExecute(() -> {
                    try {
                        // In bursts of 6 to 12 (the gun fires every 2 ticks while held), a pause of 16 ticks or more between.
                        int run = 1;
                        boolean paused = false;
                        for (int i = 1; i < mg.shotAt.size(); i++) {
                            long gap = mg.shotAt.get(i) - mg.shotAt.get(i - 1);
                            if (gap <= mg.every + 1) run++;
                            else {
                                h.assertTrue(gap >= 16, "a pause of only " + gap + " ticks");
                                paused = true;
                                run = 1;
                            }
                            h.assertTrue(run <= 12, "a burst of more than 12: " + mg.shotAt);
                        }
                        h.assertTrue(paused, "it never paused: " + mg.shotAt);
                        Vec3 to = chest(p).subtract(mg.sights).normalize();
                        for (Vec3 shot : mg.shots) {
                            double off = Math.toDegrees(Math.acos(Math.min(1, shot.subtract(mg.sights).normalize().dot(to))));
                            h.assertTrue(off < 15, "a round " + off + " degrees off them");
                        }
                        h.assertTrue(mg.ammo == 40 - mg.shots.size(), "the rounds did not come off the gun's: " + mg.ammo);
                        h.assertTrue(b.brain().intent() == Brain.Intent.MAN, "on it, it is about " + b.brain().intent());
                    } finally {
                        done[0].run();
                        TestPlayers.leave(p);
                    }
                })
                .thenSucceed();
    }

    /** Of a squad, one takes the gun; the other does not go for it too. Pinned down, it does not go to another. */
    @GameTest(template = MobsGameTests.ARENA, batch = "fixed-squad", timeoutTicks = 300)
    public static void oneOfASquadTakesItAndNoneUnderFire(GameTestHelper h) {
        Runnable[] done = {null};
        StubWeapons stub = weapons(h, done);
        StubWeapons.Gun mg = stub.add(h.absolutePos(new BlockPos(8, 0, 9)), FixedWeaponQuery.Kind.MACHINE_GUN, NORTH, 0, 60, 400);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        Bandit a = bandit(h, new Vec3(3.5, 0, 12.5), true), b = bandit(h, new Vec3(13.5, 0, 12.5), true);
        Bandit[] other = {null};
        StubWeapons.Gun[] second = {null};
        // Never both about the same gun: the squad gives it to one.
        // One squad from the first, and no guard posts: each would otherwise stand guard on it, in squads of their own.
        UUID squad = UUID.randomUUID();
        a.setSquad(squad);
        b.setSquad(squad);
        knows(a, p);
        knows(b, p);
        Predicate<BlockPos> was = Gunnery.setPostsForTests(pos -> false);
        h.onEachTick(() -> {
            if (a.gunnery().chosen() != null && a.gunnery().chosen().equals(b.gunnery().chosen())) h.fail("both of the squad are going for the one gun");
        });
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(mg.gunner != null, "neither has manned the gun"))
                .thenIdle(20)
                .thenExecute(() -> {
                    other[0] = mg.gunner == a ? b : a;
                    h.assertTrue(other[0].gunnery().chosen() == null && mg.gunner != other[0], "the other is going for the gun its mate is on");
                    second[0] = stub.add(h.absolutePos(new BlockPos(13, 0, 9)), FixedWeaponQuery.Kind.MACHINE_GUN, NORTH, 0, 60, 400);
                })
                .thenExecuteFor(60, () -> other[0].awareness().setSuppression(1))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(second[0].gunner == null && other[0].gunnery().chosen() == null, "pinned down, it went to the other gun");
                    } finally {
                        Gunnery.setPostsForTests(was);
                        done[0].run();
                        TestPlayers.leave(p);
                    }
                })
                .thenSucceed();
    }

    /** It leaves the gun out of rounds; and when they have gone round it out of its arc, after a while and not before. */
    @GameTest(template = MobsGameTests.ARENA, batch = "fixed-leave", timeoutTicks = 400)
    public static void itLeavesOutOfRoundsOrGoneRound(GameTestHelper h) {
        Runnable[] done = {null};
        StubWeapons stub = weapons(h, done);
        StubWeapons.Gun dry = stub.add(h.absolutePos(new BlockPos(4, 0, 9)), FixedWeaponQuery.Kind.MACHINE_GUN, NORTH, 0, 60, 4);
        StubWeapons.Gun full = stub.add(h.absolutePos(new BlockPos(12, 0, 9)), FixedWeaponQuery.Kind.MACHINE_GUN, NORTH, 0, 60, 1000);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        Bandit a = bandit(h, new Vec3(4.5, 0, 10.5), true), b = bandit(h, new Vec3(12.5, 0, 10.5), true);
        a.setSquad(UUID.randomUUID());
        b.setSquad(UUID.randomUUID());
        knows(a, p);
        knows(b, p);
        long[] behind = {0};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(dry.gunner == a && full.gunner == b, "they have not manned the guns"))
                .thenWaitUntil(() -> h.assertTrue(dry.ammo == 0 && dry.gunner == null && a.gunnery().manned() == null,
                        "out of rounds, it has not left the gun: " + dry.ammo + " left, on it " + dry.gunner + "; sees " + a.awareness().inSight(p)
                        + ", about " + a.brain().intent() + ", target " + a.getTarget() + ", trigger " + dry.trigger + ", aimed " + dry.aimedAt
                        + ", head " + a.getYHeadRot() + ", known " + a.awareness().of(p)))
                .thenExecute(() -> {
                    // They go round behind the other gun, making a noise as they go.
                    Vec3 round = h.absoluteVec(new Vec3(12.5, 0, 15.5));
                    p.teleportTo(round.x, round.y, round.z);
                    behind[0] = h.getLevel().getGameTime();
                })
                .thenExecuteFor(80, () -> {
                    b.awareness().hear(p.position(), p);
                    h.assertTrue(full.gunner == b, "it left the gun before they had long been out of its arc: "
                            + (h.getLevel().getGameTime() - behind[0]) + " ticks");
                })
                .thenExecuteFor(40, () -> b.awareness().hear(p.position(), p))
                .thenExecute(() -> {
                    try {
                        h.assertTrue(full.gunner == null, "they long out of its arc, it is still on the gun");
                        h.assertTrue(a.gunnery().chosen() == null, "it went back to the empty gun");
                    } finally {
                        done[0].run();
                        TestPlayers.leave(p);
                    }
                })
                .thenSucceed();
    }

    /** With nobody to fight, it stands guard on a weapon near its home that is a post, looking along its arc; not on one that is not. */
    @GameTest(template = MobsGameTests.ARENA, batch = "fixed-guard", timeoutTicks = 300)
    public static void itStandsGuardOnAPost(GameTestHelper h) {
        Runnable[] done = {null};
        StubWeapons stub = weapons(h, done);
        StubWeapons.Gun post = stub.add(h.absolutePos(new BlockPos(4, 0, 6)), FixedWeaponQuery.Kind.MACHINE_GUN, NORTH, 0, 60, 100);
        StubWeapons.Gun none = stub.add(h.absolutePos(new BlockPos(12, 0, 6)), FixedWeaponQuery.Kind.MACHINE_GUN, NORTH, 0, 60, 100);
        Predicate<BlockPos> was = Gunnery.setPostsForTests(pos -> pos.equals(post.pos));
        Bandit a = bandit(h, new Vec3(4.5, 0, 12.5), true), b = bandit(h, new Vec3(12.5, 0, 12.5), true);
        a.setSquad(UUID.randomUUID());
        b.setSquad(UUID.randomUUID());
        a.restrictTo(a.blockPosition(), 16);
        b.restrictTo(b.blockPosition(), 16);
        java.util.List<Vec3> looked = new java.util.ArrayList<>();
        h.startSequence()
                // Whichever of the two (both are within reach of it from home) takes it first.
                .thenWaitUntil(() -> h.assertTrue(post.gunner != null, "none has stood guard on the post: about " + a.brain().intent() + ", " + b.brain().intent()))
                .thenExecuteFor(90, () -> {
                    if (h.getLevel().getGameTime() % 10 == 0 && post.aimedAt != null) looked.add(post.aimedAt);
                })
                .thenExecute(() -> {
                    try {
                        double most = 0;
                        for (Vec3 x : looked) for (Vec3 y : looked) most = Math.max(most, x.distanceTo(y));
                        h.assertTrue(most > 4, "on guard, it does not look along its arc: " + looked);
                        h.assertTrue(none.gunner == null, "one stood guard on a weapon that is no post");
                    } finally {
                        Gunnery.setPostsForTests(was);
                        done[0].run();
                    }
                })
                .thenSucceed();
    }

    /**
     * A mortar fires at where they are known to be, each shell nearer while they keep to the place, the first within 12
     * blocks, then times 0.7, to 2; never with one of its own near where a shell would fall.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "fixed-mortar", timeoutTicks = 500)
    public static void aMortarClosesInOnThem(GameTestHelper h) {
        Runnable[] done = {null};
        StubWeapons stub = weapons(h, done);
        StubWeapons.Gun mortar = stub.add(h.absolutePos(new BlockPos(8, 0, 13)), FixedWeaponQuery.Kind.MORTAR, NORTH, 10, 80, 100);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 0.5));
        Bandit b = bandit(h, new Vec3(8.5, 0, 14.5), true);
        knows(b, p);
        int[] before = {0};
        double[] scatter = {0};
        Bandit[] mate = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(mortar.shots.size() >= 5, "it fired " + mortar.shots.size() + " shells, about " + b.brain().intent()))
                .thenExecute(() -> {
                    Vec3 at = p.position();
                    double bound = 12;
                    for (int i = 0; i < mortar.shots.size(); i++) {
                        Vec3 shot = mortar.shots.get(i);
                        double off = Math.hypot(shot.x - at.x, shot.z - at.z);
                        h.assertTrue(off <= bound + 1e-6, "shell " + (i + 1) + " fell " + off + " off, more than " + bound);
                        bound = Math.max(2, bound * 0.7);
                    }
                    // One of its own goes near them: no shell falls there, nor does it range closer for the shells it holds.
                    mate[0] = bandit(h, new Vec3(10.5, 0, 1.5), false);
                    before[0] = mortar.shots.size();
                    scatter[0] = b.gunnery().mortarScatter();
                })
                .thenIdle(100)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(mortar.shots.size() == before[0], "it fired " + (mortar.shots.size() - before[0]) + " with one of its own there");
                        h.assertTrue(b.gunnery().mortarScatter() == scatter[0], "unfired, it ranged closer: " + scatter[0] + " to " + b.gunnery().mortarScatter());
                    } finally {
                        done[0].run();
                        TestPlayers.leave(p);
                    }
                })
                .thenSucceed();
    }

    /** A grenade launcher is not fired at one too near for its grenades to go off; further off, it is. */
    @GameTest(template = MobsGameTests.ARENA, batch = "fixed-launcher", timeoutTicks = 400)
    public static void aLauncherHoldsFireAtOneTooNear(GameTestHelper h) {
        Runnable[] done = {null};
        StubWeapons stub = weapons(h, done);
        StubWeapons.Gun launcher = stub.add(h.absolutePos(new BlockPos(8, 0, 13)), FixedWeaponQuery.Kind.GRENADE_LAUNCHER, NORTH, 0, 60, 100);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 6.5));
        Bandit a = bandit(h, new Vec3(8.5, 0, 14.5), true);
        knows(a, p);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(launcher.gunner == a, "it has not manned the launcher"))
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertTrue(launcher.shots.isEmpty(), "it fired the launcher at one " + chest(p).distanceTo(launcher.sights) + " blocks off");
                    Vec3 back = h.absoluteVec(new Vec3(8.5, 0, 1.5));
                    p.teleportTo(back.x, back.y, back.z);
                    a.awareness().hear(p.position(), p);
                })
                .thenWaitUntil(() -> h.assertTrue(!launcher.shots.isEmpty(), "far enough off, it did not fire the launcher"))
                .thenExecute(() -> {
                    done[0].run();
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /** A recoilless rifle is not fired with one of its own in the blast behind it; once that one is out of it, it is. */
    @GameTest(template = MobsGameTests.ARENA, batch = "fixed-rifle", timeoutTicks = 400)
    public static void aRifleMindsItsBack(GameTestHelper h) {
        Runnable[] done = {null};
        StubWeapons stub = weapons(h, done);
        StubWeapons.Gun rifle = stub.add(h.absolutePos(new BlockPos(8, 0, 11)), FixedWeaponQuery.Kind.RECOILLESS_RIFLE, NORTH, 0, 60, 100);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 1.5));
        Bandit b = bandit(h, new Vec3(8.5, 0, 12.5), true), behind = bandit(h, new Vec3(8.5, 0, 14.5), false);
        knows(b, p);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(rifle.gunner == b, "it has not manned the rifle"))
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertTrue(rifle.shots.isEmpty(), "it fired the rifle with one of its own behind it");
                    Vec3 away = h.absoluteVec(new Vec3(14.5, 0, 15.5));
                    behind.teleportTo(away.x, away.y, away.z);
                })
                .thenWaitUntil(() -> h.assertTrue(!rifle.shots.isEmpty(), "with nobody behind, it did not fire the rifle"))
                .thenExecute(() -> {
                    done[0].run();
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /** Hurt below its retreat line, it leaves the gun, and does not go straight back to it. */
    @GameTest(template = MobsGameTests.ARENA, batch = "fixed-hurt", timeoutTicks = 300)
    public static void hurtItLeavesAndStaysOff(GameTestHelper h) {
        Runnable[] done = {null};
        StubWeapons stub = weapons(h, done);
        StubWeapons.Gun mg = stub.add(h.absolutePos(new BlockPos(8, 0, 9)), FixedWeaponQuery.Kind.MACHINE_GUN, NORTH, 0, 60, 1000);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 2.5));
        Bandit b = bandit(h, new Vec3(8.5, 0, 10.5), true);
        knows(b, p);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(mg.gunner == b, "it has not manned the gun"))
                .thenExecute(() -> b.setHealth(b.getMaxHealth() * 0.3F)) // the drill tier falls back below half
                .thenWaitUntil(() -> h.assertTrue(mg.gunner == null, "hurt, it stays on the gun"))
                .thenExecuteFor(120, () -> h.assertTrue(mg.gunner == null && b.gunnery().chosen() == null,
                        "hurt, it went back to the gun: about " + b.brain().intent()))
                .thenExecute(() -> {
                    done[0].run();
                    TestPlayers.leave(p);
                })
                .thenSucceed();
    }

    /** A mortar fires at whom its squad knows of, though its gunner does not: it needs no sight of them. */
    @GameTest(template = MobsGameTests.ARENA, batch = "fixed-squad-mortar", timeoutTicks = 400)
    public static void aMortarFiresAtWhomItsSquadKnows(GameTestHelper h) {
        Runnable[] done = {null};
        StubWeapons stub = weapons(h, done);
        StubWeapons.Gun mortar = stub.add(h.absolutePos(new BlockPos(8, 0, 13)), FixedWeaponQuery.Kind.MORTAR, NORTH, 10, 80, 100);
        // A wall between the mortar and them: its gunner cannot see them, only its spotter does.
        for (int x = 1; x <= 15; x++) for (int y = 0; y <= 3; y++) h.setBlock(new BlockPos(x, y, 10), net.minecraft.world.level.block.Blocks.STONE);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 0.5));
        Bandit gunner = bandit(h, new Vec3(8.5, 0, 14.5), true), spotter = bandit(h, new Vec3(3.5, 0, 6.5), false);
        UUID squad = UUID.randomUUID();
        gunner.setSquad(squad);
        spotter.setSquad(squad);
        Predicate<BlockPos> was = Gunnery.setPostsForTests(pos -> true); // it goes up to the mortar to stand guard
        gunner.restrictTo(gunner.blockPosition(), 16);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(mortar.gunner == gunner, "it has not manned the mortar"))
                .thenExecute(() -> knows(spotter, p))
                .thenWaitUntil(() -> h.assertTrue(!mortar.shots.isEmpty(), "it has not fired at whom its squad knows of: its own target " + gunner.getTarget()))
                .thenExecute(() -> {
                    try {
                        Vec3 shot = mortar.shots.getFirst();
                        h.assertTrue(Math.hypot(shot.x - p.getX(), shot.z - p.getZ()) <= 12 + 1e-6, "its first shell fell " + shot + " far off them");
                    } finally {
                        Gunnery.setPostsForTests(was);
                        done[0].run();
                        TestPlayers.leave(p);
                    }
                })
                .thenSucceed();
    }
}
