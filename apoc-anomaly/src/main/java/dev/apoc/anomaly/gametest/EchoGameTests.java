package dev.apoc.anomaly.gametest;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.field.AnomalyEntity;
import dev.apoc.anomaly.field.AnomalyEntity.Phase;
import dev.apoc.anomaly.field.Echo;
import dev.apoc.anomaly.field.Placement;
import dev.apoc.lib.event.NoiseEvent;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** The echo: its half on the server, the noises. */
@GameTestHolder(ApocAnomaly.MODID)
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public final class EchoGameTests {
    private static final String ROOM = "gametest/field";
    private static final Vec3 MIDDLE = new Vec3(8.5, 3, 8.5), CORNER = new Vec3(1.5, 2, 1.5);
    private static final float RADIUS = 7;
    private static final ResourceLocation SHOT = ApocAnomaly.id("gametest_shot");

    /** Every noise there was, wherever: each test looks at those in its own room. */
    private static final List<NoiseEvent> NOISES = new CopyOnWriteArrayList<>();

    @SubscribeEvent
    static void noise(NoiseEvent event) {
        if (event.kind().equals(Echo.AGAIN)) NOISES.add(event);
    }

    private static AnomalyEntity echo(GameTestHelper h, Vec3 at) {
        AnomalyEntity one = AnomalyEntity.of(h.getLevel(), ApocAnomaly.id("echo"), h.absoluteVec(at), new Placement(RADIUS, 0, Optional.empty(), List.of(), Optional.empty()), null);
        h.getLevel().addFreshEntity(one);
        return one;
    }

    private static int delay(AnomalyEntity one) {
        return Echo.of(one).orElseThrow().delay();
    }

    private static List<NoiseEvent> again(GameTestHelper h) {
        AABB room = h.getBounds().inflate(1);
        return NOISES.stream().filter(n -> n.level() == h.getLevel() && room.contains(n.pos())).toList();
    }

    private static void shoot(GameTestHelper h, Vec3 at, float loudness, ServerPlayer by) {
        NoiseEvent.post(h.getLevel(), h.absoluteVec(at), loudness, SHOT, by);
    }

    /**
     * What is heard in it is heard again when it is due, across its middle, on the ground there, as loud, and nobody's; once:
     * neither it nor another echo about the same place takes up what is an echo already. What is heard outside of it is not.
     */
    @GameTest(template = ROOM, timeoutTicks = 560)
    public static void whatIsHeardIsHeardAgain(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, CORNER);
        AnomalyEntity one = echo(h, MIDDLE);
        Vec3 shoulder = new Vec3(4.5, 3.6, 8.5);
        h.startSequence()
                .thenExecuteAfter(12, () -> {
                    shoot(h, shoulder, 64, p);
                    shoot(h, CORNER, 64, p);
                })
                .thenExecuteAfter(delay(one) - 5, () -> h.assertTrue(again(h).isEmpty(), "too soon: " + again(h).size()))
                .thenExecuteAfter(8, () -> {
                    h.assertTrue(again(h).size() == 1, "heard again " + again(h).size() + " times");
                    NoiseEvent noise = again(h).getFirst();
                    Vec3 there = h.absoluteVec(new Vec3(12.5, 2.5, 8.5));
                    h.assertTrue(noise.pos().distanceTo(there) < 0.01 && noise.loudness() == 64 && noise.source() == null, "it is at " + noise.pos().subtract(there) + " from where it should be, " + noise.loudness() + " loud");
                    h.assertTrue(one.phase() == Phase.CALM && p.getHealth() == p.getMaxHealth() && !one.kind().behaviour().harms(), "it does more than that");
                    echo(h, MIDDLE.add(1, 0, 0)).addTag("second");
                })
                // Long enough for an echo of the echo, had it been kept: the second one is there to hear none.
                .thenExecuteAfter(delay(one) + 10, () -> {
                    h.assertTrue(again(h).size() == 1, "it echoes its own");
                    TestPlayers.leave(p);
                    h.getLevel().getEntitiesOfClass(AnomalyEntity.class, h.getBounds()).forEach(AnomalyEntity::discard);
                })
                .thenSucceed();
    }

    /** Two about the same place do not play one noise to each other for ever. */
    @GameTest(template = ROOM, timeoutTicks = 560)
    public static void twoDoNotEchoEachOther(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, CORNER);
        AnomalyEntity one = echo(h, MIDDLE), other = echo(h, MIDDLE.add(0.5, 0, 0));
        h.startSequence()
                .thenExecuteAfter(12, () -> shoot(h, new Vec3(5.5, 2, 8.5), 20, p))
                .thenExecuteAfter(2 * delay(one) + 10, () -> {
                    h.assertTrue(again(h).size() == 2, "of one noise two echoes make " + again(h).size());
                    TestPlayers.leave(p);
                    one.discard();
                    other.discard();
                })
                .thenSucceed();
    }

    /** Roused, it lets go of all it has kept, and keeps none of it. */
    @GameTest(template = ROOM, timeoutTicks = 320)
    public static void rousedItLetsGoOfAll(GameTestHelper h) {
        ServerPlayer p = TestPlayers.join(h, CORNER);
        AnomalyEntity one = echo(h, MIDDLE);
        h.startSequence()
                .thenExecuteAfter(12, () -> {
                    shoot(h, new Vec3(5.5, 2, 8.5), 20, p);
                    shoot(h, new Vec3(8.5, 2, 5.5), 30, p);
                    h.assertTrue(one.goOff() && one.phase() == Phase.CALM, "roused, it is " + one.phase());
                    h.assertTrue(again(h).size() == 2, "it lets go of " + again(h).size());
                })
                .thenExecuteAfter(delay(one) + 5, () -> {
                    h.assertTrue(again(h).size() == 2, "it has them still");
                    TestPlayers.leave(p);
                    one.discard();
                })
                .thenSucceed();
    }

    /** With no player about it keeps nothing. */
    @GameTest(template = ROOM, batch = "apoc_anomaly_echo_alone", timeoutTicks = 320)
    public static void unheardItKeepsNothing(GameTestHelper h) {
        TestPlayers.leaveAll(h.getLevel().getServer());
        AnomalyEntity one = echo(h, MIDDLE);
        h.startSequence()
                .thenExecuteAfter(12, () -> NoiseEvent.post(h.getLevel(), h.absoluteVec(new Vec3(5.5, 2, 8.5)), 20, SHOT, null))
                .thenExecuteAfter(5, () -> TestPlayers.join(h, CORNER))
                .thenExecuteAfter(delay(one) + 5, () -> {
                    h.assertTrue(again(h).isEmpty(), "with nobody there, it keeps what it hears");
                    TestPlayers.leaveAll(h.getLevel().getServer());
                    one.discard();
                })
                .thenSucceed();
    }

    /** Where something is heard again: never near where it was, in it, on the ground whether that is higher or lower, and nearer in where there is a wall. */
    @GameTest(template = ROOM)
    public static void acrossIsElsewhere(GameTestHelper h) {
        AnomalyEntity one = echo(h, MIDDLE);
        for (double x = 2.5; x <= 14.5; x++) for (double z = 2.5; z <= 14.5; z++) {
            Vec3 from = h.absoluteVec(new Vec3(x, 2, z));
            if (one.outside(from) > 0) continue;
            Vec3 to = Echo.across(one, from);
            h.assertTrue(to.distanceTo(from) >= RADIUS / 2 - 0.01, "from " + x + ", " + z + " it is only " + to.distanceTo(from) + " off");
            h.assertTrue(one.outside(to) < 0.5, "from " + x + ", " + z + " it is " + one.outside(to) + " outside");
        }
        Vec3 from = h.absoluteVec(new Vec3(4.5, 2, 8.5));
        h.setBlock(new BlockPos(12, 2, 8), Blocks.STONE);
        h.setBlock(new BlockPos(12, 3, 8), Blocks.STONE);
        h.assertTrue(Echo.across(one, from).distanceTo(h.absoluteVec(new Vec3(12.5, 4.5, 8.5))) < 0.01, "not on a step: " + Echo.across(one, from));
        for (int y = 1; y <= 8; y++) h.setBlock(new BlockPos(12, y, 8), Blocks.STONE);
        h.assertTrue(Echo.across(one, from).distanceTo(h.absoluteVec(new Vec3(11.5, 2.5, 8.5))) < 0.01, "not before the wall: " + Echo.across(one, from));
        one.discard();
        h.succeed();
    }
}
