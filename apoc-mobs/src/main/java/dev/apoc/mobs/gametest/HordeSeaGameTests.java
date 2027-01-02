package dev.apoc.mobs.gametest;

import dev.apoc.lib.service.HordeService;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.horde.HordeSea;
import dev.apoc.mobs.horde.Hordes;
import dev.apoc.mobs.horde.Leaver;
import dev.apoc.mobs.horde.Tide;
import dev.apoc.mobs.threat.Peril;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

/** Thousands at once ({@link HordeSea}): there is one entity of them, and as many real ones as there is room for. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class HordeSeaGameTests {
    private HordeSeaGameTests() {}

    private static UUID ask(HordeGameTests.Stage stage, ServerPlayer p, int size) {
        Peril.everywhere(5);
        stage.after.add(() -> Peril.everywhere(1));
        HordeService.Request request = new HordeService.Request(p.blockPosition(), size, 5, Optional.empty(), ApocMobs.id("gametest"));
        return Hordes.SERVICE.request(stage.h.getLevel(), request, List.of(p.getUUID())).orElseThrow();
    }

    /** One whose mix does not grow is as many as were asked for, at the far end too. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-few")
    public static void asManyAsWereAskedFor(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            Peril.everywhere(5);
            stage.after.add(() -> Peril.everywhere(1));
            UUID id = Hordes.SERVICE.request(h.getLevel(), new HordeService.Request(p.blockPosition(), 4, 5, Optional.of(ApocMobs.id("gametest/few")), ApocMobs.id("gametest")), List.of(p.getUUID())).orElseThrow();
            int all = Hordes.left(id) + Hordes.of(id).size();
            stage.check(Hordes.sea(id) == null && all == 4, "of four there are " + all);
            stage.over();
            h.succeed();
        });
    }

    /**
     * Four asked for at the far end are thousands; the next four join them; a shot and a blast fell some where they stand;
     * called back, all go, one after the other, and each walks off.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-sea", timeoutTicks = 4800)
    public static void fourAskedForAreThousands(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            UUID id = ask(stage, p, 4);
            HordeSea sea = Hordes.sea(id);
            int asked = MobsConfig.hordeSize(4, 1);
            stage.check(sea != null && asked > 2000 && sea.count() == asked && Hordes.left(id) == asked, "no sea of " + asked);
            int both = Math.min(2 * asked, HordeSea.MOST);
            stage.check(ask(stage, p, 4).equals(id) && sea.count() == both && Hordes.left(id) == both, "the second wave is " + sea.count() + " strong");
            stage.check(Hordes.of(id).isEmpty(), "some are here at once");
            long[] spent = {0, 0};
            h.onEachTick(() -> {
                if (Hordes.sea(id) == null) return;
                spent[0] = Math.max(spent[0], Hordes.of(id).size());
            });
            h.startSequence().thenExecuteAfter(1200, () -> {
                int real = Hordes.of(id).size();
                ApocMobs.LOG.info("A sea of {}: {} are real after a minute, {} at most; a tick takes {} ms", sea.count(), real, spent[0],
                        h.getLevel().getServer().getAverageTickTimeNanos() / 1e6);
                stage.check(real > 30 && spent[0] <= MobsConfig.hordeHere(1) + 32, real + " are real after a minute, " + spent[0] + " at most");
                stage.check(Hordes.left(id) == sea.left(), "the horde counts " + Hordes.left(id) + ", the sea " + sea.left());
                // One some way back is hurt by what hits it, as it is real then; one too far off for that just falls.
                Mob struck = struck(stage, p, sea, id, 16, 40);
                stage.check(struck != null && struck.getHealth() < struck.getMaxHealth(), "near them the arrow hurt nobody: " + struck);
                int there = among(stage, sea, 52, 75);
                Tide.One one = new Tide.One();
                sea.where(there, 0, sea.lost(), one);
                int left = sea.left();
                Vec3 at = new Vec3(sea.getX() + one.x, p.getY() + 1, sea.getZ() + one.z);
                Arrow shot = new Arrow(EntityType.ARROW, h.getLevel());
                shot.setPos(at.add(0, 6, 0));
                shot.setDeltaMovement(0, -8, 0);
                h.getLevel().addFreshEntity(shot);
                h.runAfterDelay(2, () -> {
                    stage.check(shot.isRemoved() && sea.left() < left, "the shot fell nobody");
                    int before = sea.left();
                    h.getLevel().explode(null, at.x, at.y, at.z, 4, Level.ExplosionInteraction.NONE);
                    stage.check(before - sea.left() >= 4, "the blast fell " + (before - sea.left()));
                    stage.check(Hordes.left(id) == sea.left(), "the horde counts " + Hordes.left(id) + ", the sea " + sea.left());
                    Hordes.SERVICE.dismiss(h.getLevel(), id);
                    stage.check(!sea.isRemoved() && Hordes.left(id) == sea.left() && sea.left() > before - 400, "they are gone at once");
                });
            }).thenExecuteAfter(420, () -> {
                int all = Hordes.left(id) + Hordes.of(id).size();
                stage.check(all > asked / 2 && all < both * 0.7, "after twenty seconds " + all + " are left");
                stage.check(sea.leavers().size() > 500, "only " + sea.leavers().size() + " are on their way");
            }).thenExecuteAfter(620, () -> {
                stage.check(Hordes.left(id) == null && Hordes.of(id).isEmpty(), Hordes.left(id) + " and " + Hordes.of(id).size() + " are still there");
                stage.check(!sea.leavers().isEmpty(), "the last of them are not on their way");
            }).thenWaitUntil(() -> h.assertTrue(sea.isRemoved(), "they are still there: " + sea.leavers().size() + " on their way"))
                    .thenExecute(() -> {
                        List<Infected> still = h.getLevel().getEntitiesOfClass(Infected.class, p.getBoundingBox().inflate(80));
                        stage.check(still.isEmpty(), "some stayed behind: " + still);
                        stage.over();
                    }).thenSucceed();
        });
    }

    /**
     * The number can be changed at any time: as many come, or go, evenly over the time given, and those that go are seen going.
     * Who falls is made up for.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-number", timeoutTicks = 3200)
    public static void asManyAsIsSaid(GameTestHelper h) {
        HordeGameTests.stage(h, 6, (stage, p) -> {
            Peril.everywhere(5);
            stage.after.add(() -> Peril.everywhere(1));
            ServerLevel level = h.getLevel();
            stage.check(Hordes.number(level, p, 0, 10).isEmpty() && Hordes.number(level, p) == 0, "there is one already");
            UUID id = Hordes.number(level, p, 3000, 10).orElseThrow();
            HordeSea sea = Hordes.sea(id);
            stage.check(sea != null, "no sea");
            int[] last = {0, 0, 0};
            boolean[] down = {false};
            h.onEachTick(() -> {
                int now = Hordes.number(level, p);
                last[1] = Math.max(last[1], last[0] - now);
                // As many as go are on their way, or under the horizon.
                if (down[0]) last[2] = Math.max(last[2], sea.leavers().size());
                last[0] = now;
            });
            h.startSequence().thenExecuteAfter(110, () -> stage.check(last[0] > 1000 && last[0] < 2000, "after half the time there are " + last[0]))
                    .thenExecuteAfter(150, () -> {
                        stage.check(last[0] == 3000, "there are " + last[0] + ", not 3000");
                        // From very many to few, all at once.
                        stage.check(Hordes.number(level, p, 300, 30).orElseThrow().equals(id), "another horde");
                        last[1] = 0;
                        down[0] = true;
                    })
                    .thenExecuteAfter(300, () -> {
                        stage.check(last[0] > 1500 && last[0] < 1800, "after half the time there are " + last[0]);
                        // One on its way is not out of reach.
                        Leaver near = sea.leavers().stream().filter(l -> Math.hypot(l.x - p.getX(), l.z - p.getZ()) > 16 && Math.hypot(l.x - p.getX(), l.z - p.getZ()) < 40).findFirst().orElseThrow();
                        Mob struck = struck(stage, id, new Vec3(near.x, p.getY(), near.z));
                        stage.check(struck != null && struck.getHealth() < struck.getMaxHealth() && sea.leaver(near.id) == null, "the arrow hurt nobody: " + struck);
                    })
                    .thenExecuteAfter(320, () -> {
                        stage.check(last[0] <= 300 && last[0] > 280, "there are " + last[0] + ", not 300");
                        stage.check(last[1] <= 60, last[1] + " went at once");
                        stage.check(last[2] > 1500, "only " + last[2] + " were seen going");
                        down[0] = false;
                        // All over the place: as thin behind as in front.
                        Tide.One one = new Tide.One();
                        int near = 0, far = 0;
                        for (int i = sea.first(); i < sea.count(); i = sea.next(i)) {
                            sea.where(i, 0, sea.lost(), one);
                            if (Math.hypot(one.x, one.z) < 50) near++;
                            else far++;
                        }
                        stage.check(near > 30 && far > 30, near + " stand near and " + far + " far off");
                        h.getLevel().explode(null, sea.getX() + 30, p.getY(), sea.getZ(), 12, Level.ExplosionInteraction.NONE);
                        stage.check(Hordes.number(level, p) < 298, "nobody fell");
                    })
                    .thenExecuteAfter(300, () -> {
                        stage.check(last[0] >= 295 && last[0] <= 300, "nobody came for those who fell: " + last[0]);
                        Hordes.number(level, p, 0, 5);
                    })
                    .thenExecuteAfter(120, () -> {
                        stage.check(last[0] == 0 && Hordes.left(id) == null && !Hordes.active(id), "there are " + last[0]);
                        stage.check(!sea.isRemoved() && !sea.leavers().isEmpty(), "they are gone at once");
                        // A blast among them brings some back; they go again.
                        Leaver near = sea.leavers().stream().filter(l -> Math.hypot(l.x - p.getX(), l.z - p.getZ()) < 40).findFirst().orElseThrow();
                        h.getLevel().explode(null, near.x, p.getY(), near.z, 1, Level.ExplosionInteraction.NONE);
                        stage.check(!Hordes.of(id).isEmpty(), "the blast brought nobody back");
                    })
                    .thenExecuteAfter(40, () -> {
                        stage.check(Hordes.of(id).isEmpty(), "they stay: " + Hordes.of(id));
                        stage.over();
                    }).thenSucceed();
        });
    }

    /** One of them that stands so far from the middle. */
    private static int among(HordeGameTests.Stage stage, HordeSea sea, double from, double to) {
        Tide.One one = new Tide.One();
        for (int i = 0; i < sea.count(); i++) {
            if (!sea.has(i)) continue;
            sea.where(i, 0, sea.lost(), one);
            double far = Math.hypot(one.x, one.z);
            // One that is shoved about may be half a block off by the time a shot is there.
            if (far > from && far < to && one.gait == Tide.Gait.STAND) return i;
        }
        stage.check(false, "none of them stands from " + from + " to " + to + " off");
        return -1;
    }

    /** Shoots straight down on one of them; who is there then that was not. */
    private static @Nullable Mob struck(HordeGameTests.Stage stage, ServerPlayer p, HordeSea sea, UUID id, double from, double to) {
        Tide.One one = new Tide.One();
        int there = among(stage, sea, from, to);
        sea.where(there, 0, sea.lost(), one);
        return struck(stage, id, new Vec3(sea.getX() + one.x, p.getY(), sea.getZ() + one.z));
    }

    private static @Nullable Mob struck(HordeGameTests.Stage stage, UUID id, Vec3 at) {
        List<Mob> before = Hordes.of(id);
        Arrow shot = new Arrow(EntityType.ARROW, stage.h.getLevel());
        shot.setPos(at.add(0, 5, 0));
        shot.setDeltaMovement(0, -4, 0);
        // What the level does in a tick, by hand: first the horde looks where shots go, then they go there.
        Hordes.shoot(stage.h.getLevel());
        stage.h.getLevel().addFreshEntity(shot);
        Hordes.shoot(stage.h.getLevel());
        shot.tick();
        return Hordes.of(id).stream().filter(m -> !before.contains(m)).findFirst().orElse(null);
    }
}
