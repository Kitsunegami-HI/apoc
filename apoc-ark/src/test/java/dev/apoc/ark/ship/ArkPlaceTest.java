package dev.apoc.ark.ship;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class ArkPlaceTest {
    /** The default hull, 81 blocks a side, over an anchor at 1000, -2000. */
    private static final ArkPlace PLACE = new ArkPlace(ArkDimension.ARK, Level.OVERWORLD, new BlockPos(0, 200, 0), new BlockPos(1000, 400, -2000),
            new BlockPos(-40, 200, -40));

    @Test
    void theGroundUnderTheAnchorIsStraightBelowTheHull() {
        Vec3 ground = new Vec3(1000, 64, -2000);
        assertEquals(new Vec3(0, -136, 0), ground.add(PLACE.surfaceToAboard()));
    }

    @Test
    void theHullHangsOverTheAnchor() {
        assertEquals(new Vec3(960, 400, -2040), PLACE.cornerOverSurface());
    }

    @Test
    void travelsToClients() {
        assertEquals(new ArkPlaces.ArkPlacePayload(Optional.of(PLACE)), copy(new ArkPlaces.ArkPlacePayload(Optional.of(PLACE))));
        assertEquals(new ArkPlaces.ArkPlacePayload(Optional.empty()), copy(new ArkPlaces.ArkPlacePayload(Optional.empty())));
    }

    private static ArkPlaces.ArkPlacePayload copy(ArkPlaces.ArkPlacePayload payload) {
        StreamCodec<ByteBuf, ArkPlaces.ArkPlacePayload> codec = ArkPlaces.ArkPlacePayload.STREAM_CODEC;
        ByteBuf buffer = Unpooled.buffer();
        codec.encode(buffer, payload);
        return codec.decode(buffer);
    }
}
