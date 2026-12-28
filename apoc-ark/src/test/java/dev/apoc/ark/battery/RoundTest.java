package dev.apoc.ark.battery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class RoundTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void launchAndConfirmedSplashRemainDistinctAtDistantCoordinates() {
        var origin = new BlockPos(-22, 201, 22);
        var target = new BlockPos(24_595_213, -3, -23_556_401);
        long clock = 5_863_427_198L;
        var launch = new ShipFeed.Round(994, Level.OVERWORLD, origin, target, clock, false, false);
        var splash = new ShipFeed.Round(994, Level.OVERWORLD, origin, target.above(), clock + MainBattery.FLIGHT, true, true);
        var b = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ShipFeed.Round.CODEC.encode(b, launch);
            ShipFeed.Round.CODEC.encode(b, splash);
            assertTrue(b.readableBytes() <= 112);
            assertEquals(launch, ShipFeed.Round.CODEC.decode(b));
            assertEquals(splash, ShipFeed.Round.CODEC.decode(b));
            assertEquals(0, b.readableBytes());
        } finally {
            b.release();
        }
    }
}
