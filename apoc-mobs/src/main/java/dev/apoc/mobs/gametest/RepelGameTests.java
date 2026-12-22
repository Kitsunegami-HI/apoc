package dev.apoc.mobs.gametest;

import dev.apoc.lib.event.RepelEvent;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.entity.Archetype;
import dev.apoc.mobs.entity.Infected;
import dev.apoc.mobs.entity.InfectedTypes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** What drives the infected off ({@link RepelEvent}): a safehouse's repeller, for one. */
@GameTestHolder(ApocMobs.MODID)
@PrefixGameTestTemplate(false)
public final class RepelGameTests {
    private static final int TICKS = 80;

    private RepelGameTests() {}

    /**
     * Driven off, it leaves off biting and runs, and comes back for the same player when that is over. An elite does not, nor
     * does one asleep, nor one further off than it reaches.
     */
    @GameTest(template = MobsGameTests.ARENA, batch = "repel", timeoutTicks = 500)
    public static void theyRunAndComeBack(GameTestHelper h) {
        ServerPlayer player = TestPlayers.fighter(h, new Vec3(3.5, 0, 3.5));
        Infected s = h.spawn(InfectedTypes.SHAMBLER.get(), new Vec3(5.5, 0, 5.5));
        Infected elite = h.spawnWithNoFreeWill(InfectedTypes.of(Archetype.SHAMBLER, true), new Vec3(1.5, 0, 5.5));
        Infected asleep = h.spawnWithNoFreeWill(InfectedTypes.SHAMBLER.get(), new Vec3(12.5, 0, 3.5));
        Infected far = h.spawnWithNoFreeWill(InfectedTypes.SHAMBLER.get(), new Vec3(14.5, 0, 14.5));
        asleep.fallDormant();
        Vec3 from = player.position();
        long[] since = new long[1];
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(player.getLastHurtByMob() == s, "it has not struck the player"))
                .thenExecute(() -> {
                    RepelEvent.post(h.getLevel(), from, 10, TICKS);
                    since[0] = h.getLevel().getGameTime();
                    h.assertTrue(from.equals(s.repelledFrom()), "it is not driven off");
                    h.assertTrue(elite.repelledFrom() == null, "an elite is driven off");
                    h.assertTrue(asleep.repelledFrom() == null && asleep.isDormant(), "one asleep is driven off");
                    h.assertTrue(far.repelledFrom() == null, "one out of its reach is driven off");
                    player.setLastHurtByMob(null);
                })
                .thenIdle(TICKS - 5)
                .thenExecute(() -> {
                    h.assertTrue(player.getLastHurtByMob() == null, "driven off, it struck the player");
                    h.assertTrue(s.position().distanceTo(from) > 5, "driven off, it is " + s.position().distanceTo(from) + " away");
                    h.assertTrue(s.getTarget() == player, "it has forgotten the player");
                })
                .thenWaitUntil(() -> h.assertTrue(player.getLastHurtByMob() == s, "it has not come back"))
                .thenExecute(() -> {
                    h.assertTrue(h.getLevel().getGameTime() - since[0] >= TICKS, "it was back before its time");
                    TestPlayers.leave(player);
                })
                .thenSucceed();
    }
}
