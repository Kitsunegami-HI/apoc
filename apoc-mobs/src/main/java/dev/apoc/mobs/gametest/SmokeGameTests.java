package dev.apoc.mobs.gametest;

import dev.apoc.fx.Smokes;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.bandit.Bandit;
import dev.apoc.mobs.bandit.Brain;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.npc.Marksmanship;
import dev.apoc.mobs.npc.Senses;
import dev.apoc.mobs.npc.Smoke;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Smoke (design doc, mobs: smoke): thick smoke between hides a player from bandits and the infected, as being blinded
 * does; a bandit fires into it as ready as its tactics' {@code smoke_fire} says, where it reckons they are. The drill
 * tier (gametest data) never fires into smoke; the smoky tier, the same otherwise, always does.
 */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class SmokeGameTests {
    private static final ResourceLocation DRILL = ApocMobs.id("gametest/drill"), SMOKY = ApocMobs.id("gametest/smoky");
    private static final long NOON = 6000;
    private static final Senses SHARP = new Senses(48, 360, new Senses.Notice(0.05F, 0), 1, 10, Senses.Modifiers.DEFAULT);
    /** Long enough for a smoke to have grown thick (it grows over 16 ticks). */
    private static final int GROWN = 24;

    private SmokeGameTests() {}

    private static int smoke(GameTestHelper h, Vec3 at, float radius) {
        return Smokes.dense(h.getLevel(), h.absoluteVec(at), radius, 4, 0xE4E8EC, 1.55F, 400);
    }

    private static Bandit bandit(GameTestHelper h, Vec3 at, ResourceLocation tier, boolean ai) {
        Bandit b = BanditGameTests.bandit(h, at, tier);
        b.setPersistenceRequired();
        SensesGameTests.Recorder.give(b);
        b.tick(); // takes up the gun in its hand
        b.setNoAi(!ai);
        b.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        return b;
    }

    private static boolean looks(Bandit b, ServerPlayer p) {
        b.awareness().update(SHARP, b::isFoe, 24);
        return b.awareness().inSight(p);
    }

    /** Smoke between hides them from a bandit and from the infected; gone, they are seen again; blinded, the infected see nothing. */
    @GameTest(template = MobsGameTests.ARENA, batch = "smoke-sight", timeoutTicks = 100)
    public static void smokeHidesThemAsBlindnessDoes(GameTestHelper h) {
        // They stand between the two, further from each than the bandit is from the infected (who would go for it first).
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 8.5));
        Bandit b = bandit(h, new Vec3(8.5, 0, 14.5), DRILL, false);
        Infected shambler = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(8.5, 0, 2.5));
        shambler.setPersistenceRequired();
        shambler.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        long time = h.getLevel().getDayTime();
        h.getLevel().setDayTime(NOON);
        int[] id = {0};
        Runnable done = () -> {
            Smokes.remove(id[0]);
            h.getLevel().setDayTime(time);
            TestPlayers.leave(p);
        };
        h.runAtTickTime(2, () -> {
            try {
                h.assertTrue(looks(b, p), "with no smoke the bandit does not see them");
                h.assertTrue(Targets.best(shambler) == p, "with no smoke the infected is not after them but " + Targets.best(shambler));
                id[0] = smoke(h, new Vec3(8.5, 1.5, 8.5), 3); // all round them
                h.assertTrue(id[0] > 0, "no smoke made");
            } catch (RuntimeException e) {
                done.run();
                throw e;
            }
        });
        h.runAtTickTime(2 + GROWN, () -> {
            try {
                h.assertTrue(!looks(b, p), "the bandit sees them through thick smoke");
                h.assertTrue(Targets.best(shambler) != p, "the infected sees them through thick smoke");
                Smokes.remove(id[0]);
                h.assertTrue(looks(b, p), "the smoke gone, the bandit does not see them again");
                shambler.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100));
            } catch (RuntimeException e) {
                done.run();
                throw e;
            }
        });
        h.runAtTickTime(4 + GROWN, () -> {
            try {
                h.assertTrue(Targets.best(shambler) != p, "blinded, the infected still sees them");
                shambler.removeEffect(MobEffects.BLINDNESS);
            } catch (RuntimeException e) {
                done.run();
                throw e;
            }
        });
        h.runAtTickTime(6 + GROWN, () -> {
            try {
                h.assertTrue(Targets.best(shambler) == p, "the smoke gone and not blind, the infected is not after them");
            } finally {
                done.run();
            }
            h.succeed();
        });
    }

    /** With {@code smoke_fire} 0, it holds its fire at one lost in smoke (where it would keep one lost behind a wall down). */
    @GameTest(template = MobsGameTests.ARENA, batch = "smoke-hold", timeoutTicks = 300)
    public static void unreadyItHoldsFireIntoSmoke(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 9.5));
        Bandit b = bandit(h, new Vec3(8.5, 0, 14.5), DRILL, true);
        SensesGameTests.Recorder gun = SensesGameTests.Recorder.give(b);
        b.setTarget(p);
        int[] id = {0}, before = {0};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(!gun.shots.isEmpty(), "it has not fired"))
                .thenExecute(() -> id[0] = smoke(h, new Vec3(8.5, 1.5, 10), 3))
                .thenWaitUntil(() -> h.assertTrue(b.brain().smoked(), "it has not lost them in the smoke: about " + b.brain().intent()))
                .thenExecute(() -> before[0] = gun.shots.size())
                .thenIdle(80)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(gun.shots.size() == before[0], "it fired " + (gun.shots.size() - before[0]) + " into the smoke");
                        h.assertTrue(b.brain().intent() != Brain.Intent.SUPPRESS, "it is keeping them down in the smoke");
                    } finally {
                        Smokes.remove(id[0]);
                        TestPlayers.leave(p);
                    }
                })
                .thenSucceed();
    }

    /**
     * With {@code smoke_fire} 1, it fires into the smoke, on the way it last saw them going: not after them as they are, for
     * once out of its sight they turn back.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "smoke-fire", timeoutTicks = 400)
    public static void readyItFiresWhereItReckonsTheyWent(GameTestHelper h) {
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(4.5, 0, 9.5));
        Bandit b = bandit(h, new Vec3(8.5, 0, 14.5), SMOKY, true);
        SensesGameTests.Recorder gun = SensesGameTests.Recorder.give(b);
        b.setTarget(p);
        // They walk east along the bandit's front, into where the smoke will be; lost in it, they go back west.
        // Back no further than the smoke's thick middle: at its thin edge it would be seen again.
        // Still going when it loses them (it would reckon nothing on from one standing still): east as far as x 11.
        double stop = h.absoluteVec(new Vec3(11, 0, 0)).x, west = h.absoluteVec(new Vec3(7.5, 0, 0)).x;
        boolean[] back = {false};
        h.onEachTick(() -> {
            if (!back[0] && p.getX() < stop) p.teleportTo(p.getX() + 0.08, p.getY(), p.getZ());
            if (back[0] && p.getX() > west) p.teleportTo(p.getX() - 0.08, p.getY(), p.getZ());
        });
        int[] id = {0}, before = {0};
        Vec3[] last = {null};
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(!gun.shots.isEmpty(), "it has not fired"))
                .thenExecute(() -> id[0] = smoke(h, new Vec3(8.5, 1.5, 9.5), 3.5F))
                .thenWaitUntil(() -> h.assertTrue(b.brain().smoked() && b.brain().intent() == Brain.Intent.SUPPRESS,
                        "it is not firing into the smoke: about " + b.brain().intent() + ", smoked " + b.brain().smoked()))
                .thenExecute(() -> {
                    last[0] = b.awareness().of(p).at();
                    before[0] = gun.shots.size();
                    back[0] = true;
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    Vec3 reckoned = b.brain().guess(p, b.awareness().of(p));
                    h.assertTrue(reckoned.x > last[0].x + 1, "it does not reckon them on east: last seen " + last[0] + ", reckoned " + reckoned);
                })
                .thenWaitUntil(() -> h.assertTrue(gun.shots.size() >= before[0] + 4, "it fired " + (gun.shots.size() - before[0]) + " into the smoke"))
                .thenExecute(() -> {
                    try {
                        Vec3 mean = Vec3.ZERO, from = null;
                        for (SensesGameTests.Recorder.Shot shot : gun.shots.subList(before[0], gun.shots.size())) {
                            mean = mean.add(shot.aim());
                            from = shot.from();
                        }
                        mean = mean.normalize();
                        Vec3 toLast = last[0].add(0, p.getBbHeight() * Marksmanship.Part.CHEST.height, 0).subtract(from).normalize();
                        h.assertTrue(mean.x > toLast.x, "its rounds do not lean the way they went: " + mean + " against " + toLast);
                        // Heard since (a shot at their eyes), it reckons them where the noise was, standing there.
                        Vec3 shot = p.getEyePosition();
                        b.awareness().hear(shot, p);
                        Vec3 heard = b.brain().guess(p, b.awareness().of(p));
                        h.assertTrue(heard.distanceTo(new Vec3(shot.x, p.getY(), shot.z)) < 1e-6, "heard at " + shot + ", it reckons them at " + heard);
                    } finally {
                        Smokes.remove(id[0]);
                        TestPlayers.leave(p);
                    }
                })
                .thenSucceed();
    }

    /**
     * Stepping behind a smoke already there, from where they stood clear in sight, they are lost to the smoke (as it looks
     * now), not to a wall (as where it last saw them is not in smoke): no blind fire.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "smoke-behind", timeoutTicks = 300)
    public static void steppingBehindSmokeIsLostToTheSmoke(GameTestHelper h) {
        int id = smoke(h, new Vec3(8.5, 1.5, 12), 2);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(5, 0, 10));
        Bandit b = bandit(h, new Vec3(8.5, 0, 14.5), DRILL, true);
        SensesGameTests.Recorder gun = SensesGameTests.Recorder.give(b);
        Vec3 behind = h.absoluteVec(new Vec3(8.5, 0, 10));
        int[] before = {0};
        h.startSequence()
                .thenIdle(GROWN)
                .thenExecute(() -> b.setTarget(p))
                .thenWaitUntil(() -> h.assertTrue(!gun.shots.isEmpty(), "it has not fired at them beside the smoke"))
                .thenExecute(() -> p.teleportTo(behind.x, behind.y, behind.z))
                .thenWaitUntil(() -> h.assertTrue(!b.awareness().inSight(p) && b.brain().smoked(),
                        "it has not lost them to the smoke: in sight " + b.awareness().inSight(p) + ", about " + b.brain().intent()))
                .thenExecute(() -> before[0] = gun.shots.size())
                .thenIdle(60)
                .thenExecute(() -> {
                    try {
                        h.assertTrue(gun.shots.size() == before[0], "it fired " + (gun.shots.size() - before[0]) + " blind into the smoke");
                    } finally {
                        Smokes.remove(id);
                        TestPlayers.leave(p);
                    }
                })
                .thenSucceed();
    }

    /** Only told of them, and told to keep them down, it still fires into smoke only as ready as its tactics say. */
    @GameTest(template = MobsGameTests.ARENA, batch = "smoke-told", timeoutTicks = 100)
    public static void toldToKeepThemDownItKeepsToItsSmokeFire(GameTestHelper h) {
        int id = smoke(h, new Vec3(8.5, 1.5, 11.5), 3);
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 9.5));
        Bandit unready = bandit(h, new Vec3(6.5, 0, 14.5), DRILL, false), ready = bandit(h, new Vec3(10.5, 0, 14.5), SMOKY, false);
        h.runAtTickTime(GROWN, () -> {
            try {
                for (Bandit b : new Bandit[] {unready, ready}) {
                    b.awareness().tell(p, p.position(), 0);
                    b.setTarget(p);
                    b.order(dev.apoc.mobs.bandit.Squad.Order.SUPPRESS, p, h.getLevel().getGameTime() + 200);
                    b.tickCount = Math.floorMod(10 - b.getId(), 20); // not its squad lead's moment to give orders
                    h.assertTrue(!looks(b, p), "it sees them through the smoke");
                    b.brain().think();
                }
                h.assertTrue(unready.brain().intent() != Brain.Intent.SUPPRESS, "never ready to, it was told into firing into the smoke");
                h.assertTrue(ready.brain().intent() == Brain.Intent.SUPPRESS, "ready to, it is about " + ready.brain().intent());
            } finally {
                Smokes.remove(id);
                TestPlayers.leave(p);
            }
            h.succeed();
        });
    }

    /** What sees through what: thick smoke hides, its thin edge does not; and the infected's sight is the same. */
    @GameTest(template = MobsGameTests.ARENA, batch = "smoke-through")
    public static void thickHidesThinDoesNot(GameTestHelper h) {
        int id = smoke(h, new Vec3(8.5, 2, 8.5), 3);
        h.runAtTickTime(GROWN, () -> {
            try {
                Vec3 west = h.absoluteVec(new Vec3(1.5, 2, 8.5)), east = h.absoluteVec(new Vec3(15.5, 2, 8.5));
                Vec3 edgeWest = h.absoluteVec(new Vec3(1.5, 2, 11.2)), edgeEast = h.absoluteVec(new Vec3(15.5, 2, 11.2));
                h.assertTrue(!Smoke.through(h.getLevel(), west, east), "seen through the middle of a thick smoke");
                h.assertTrue(Smoke.through(h.getLevel(), edgeWest, edgeEast), "not seen through its thin edge");
            } finally {
                Smokes.remove(id);
            }
            h.succeed();
        });
    }
}
