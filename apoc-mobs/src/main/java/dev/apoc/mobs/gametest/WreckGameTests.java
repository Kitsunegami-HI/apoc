package dev.apoc.mobs.gametest;

import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.InfectedDamage;
import dev.apoc.mobs.entity.InfectedTypes;
import dev.apoc.mobs.entity.WreckMimic;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class WreckGameTests {
    private WreckGameTests() {}

    @GameTest(template = MobsGameTests.ARENA)
    public static void aWreckNeedsSpaceOnARoad(GameTestHelper h) {
        BlockPos at = new BlockPos(8, 1, 8);
        var type = InfectedTypes.WRECK_MIMIC.get();
        h.assertFalse(SpawnPlacements.isSpawnPositionOk(type, h.getLevel(), h.absolutePos(at)), "off the road");
        for (int x = 6; x <= 10; x++) h.setBlock(new BlockPos(x, 0, 8), Blocks.BLACK_CONCRETE);
        h.assertTrue(SpawnPlacements.isSpawnPositionOk(type, h.getLevel(), h.absolutePos(at)), "enough road");
        h.setBlock(at.east(), Blocks.STONE);
        h.assertFalse(SpawnPlacements.isSpawnPositionOk(type, h.getLevel(), h.absolutePos(at)), "would overlap a wall");
        h.succeed();
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "wreck-approach", timeoutTicks = 130)
    public static void parkedUntilApproachedThenChasesAndStrikes(GameTestHelper h) {
        WreckMimic car = h.spawn(InfectedTypes.WRECK_MIMIC.get(), new Vec3(8.5, 0, 12.5));
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 3.5));
        Vec3 start = car.position();
        h.runAtTickTime(12, () -> {
            h.assertTrue(car.parked() && car.position().distanceTo(start) < 0.1, "did not stay parked");
            p.moveTo(h.absoluteVec(new Vec3(8.5, 0, 8)), 0, 0);
        });
        h.runAtTickTime(20, () -> {
            h.assertTrue(!car.parked() && car.getTarget() == p && car.opening(0) < 1, "missed the ambush");
            h.assertTrue(p.getHealth() == p.getMaxHealth(), "hit before opening");
            p.moveTo(h.absoluteVec(new Vec3(8.5, 0, 3.5)), 0, 0);
        });
        h.succeedWhen(() -> {
            h.assertTrue(car.position().distanceTo(start) > 4, "the shell did not chase");
            h.assertTrue(p.getLastDamageSource() != null && p.getLastDamageSource().is(InfectedDamage.CLAW), "no lash");
            TestPlayers.leave(p);
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "wreck-cover")
    public static void aWallAndCreativePlayersDoNotSpringTheTrap(GameTestHelper h) {
        WreckMimic car = h.spawn(InfectedTypes.WRECK_MIMIC.get(), new Vec3(8.5, 0, 8.5));
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 4.5));
        car.setTarget(p);
        h.assertTrue(car.getTarget() == null, "a reinforcement order gave away the parked car");
        for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(8, y, 6), Blocks.STONE);
        h.runAtTickTime(10, () -> {
            h.assertTrue(car.parked(), "saw through a wall");
            p.setGameMode(GameType.CREATIVE);
            for (int y = 0; y < 3; y++) h.setBlock(new BlockPos(8, y, 6), Blocks.AIR);
        });
        h.runAtTickTime(20, () -> {
            h.assertTrue(car.parked(), "sprang on a creative player");
            TestPlayers.leave(p);
            h.succeed();
        });
    }

    @GameTest(template = MobsGameTests.ARENA, batch = "wreck-dodge", timeoutTicks = 90)
    public static void aLashCanBeDodged(GameTestHelper h) {
        WreckMimic car = h.spawn(InfectedTypes.WRECK_MIMIC.get(), new Vec3(8.5, 0, 8.5));
        ServerPlayer p = TestPlayers.fighter(h, new Vec3(8.5, 0, 6));
        boolean[] dodged = {false};
        h.succeedWhen(() -> {
            if (car.lashAge(0) < WreckMimic.WIND_UP && !dodged[0]) {
                p.moveTo(h.absoluteVec(new Vec3(8.5, 0, 11)), 0, 0);
                dodged[0] = true;
            }
            h.assertTrue(dodged[0] && car.lashAge(0) > WreckMimic.WIND_UP, "waiting for the lash");
            h.assertTrue(p.getHealth() == p.getMaxHealth(), "the lash followed its target behind the car");
            TestPlayers.leave(p);
        });
    }

    @GameTest(template = MobsGameTests.ARENA)
    public static void aShotSpringsTheTrapAndItStaysOpen(GameTestHelper h) {
        var type = InfectedTypes.WRECK_MIMIC.get();
        WreckMimic car = h.spawn(type, new Vec3(8.5, 0, 8.5));
        h.assertTrue(type.is(ApocTags.Entities.INFECTED) && car.parked(), "not a sleeping infected");
        h.assertTrue(type.is(ApocTags.Entities.LET_BE) && !car.canBeSeenAsEnemy(), "the car gives itself away");
        car.hurt(h.getLevel().damageSources().generic(), 1);
        h.assertTrue(!car.parked() && car.canBeSeenAsEnemy(), "did not wake on damage");
        WreckMimic loaded = type.create(h.getLevel());
        loaded.load(car.saveWithoutId(new CompoundTag()));
        h.assertFalse(loaded.parked(), "forgot the ambush on reload");
        h.succeed();
    }
}
