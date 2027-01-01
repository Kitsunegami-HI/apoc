package dev.apoc.mobs.gametest;

import dev.apoc.lib.service.HordeService;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsConfig;
import dev.apoc.mobs.horde.HordeSea;
import dev.apoc.mobs.horde.Hordes;
import dev.apoc.mobs.horde.Tide;
import dev.apoc.mobs.threat.Peril;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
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

    /** Four asked for at the far end are thousands; the next four join them; a shot and a blast fell some where they stand; called back, all go. */
    @GameTest(template = MobsGameTests.ARENA, batch = "horde-sea", timeoutTicks = 1700)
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
                    stage.check(sea.leaving() && !sea.isRemoved(), "they do not turn back");
                });
            }).thenExecuteAfter(HordeSea.LEAVES + 10, () -> {
                stage.check(sea.isRemoved(), "they are still there");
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
            if (far > from && far < to) return i;
        }
        stage.check(false, "none of them stands from " + from + " to " + to + " off");
        return -1;
    }

    /** Shoots straight down on one of them; who is there then that was not. */
    private static @Nullable Mob struck(HordeGameTests.Stage stage, ServerPlayer p, HordeSea sea, UUID id, double from, double to) {
        Tide.One one = new Tide.One();
        int there = among(stage, sea, from, to);
        sea.where(there, 0, sea.lost(), one);
        Vec3 at = new Vec3(sea.getX() + one.x, p.getY(), sea.getZ() + one.z);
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
