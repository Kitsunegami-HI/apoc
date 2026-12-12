package dev.apoc.ark.ship;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.apoc.ark.voyage.VoyagePlan;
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

    /** Moored (or under way over another surface) it is over the anchor; under way, where the plan has got to, as high. */
    @Test
    void underWayItIsWhereThePlanHasGotTo() {
        assertEquals(new Vec3(1000, 400, -2000), PLACE.overAt(null, 5000));
        VoyagePlan plan = VoyagePlan.of(Level.OVERWORLD, 1000, -2000, 4000, -2000, 1000, 200, 3.4, 90 * 20, 128);
        VoyagePlan.Point at = plan.at(3000.5);
        assertEquals(new Vec3(at.x(), 400, at.z()), PLACE.overAt(plan, 3000.5));
        assertEquals(new Vec3(1000, 400, -2000), PLACE.overAt(plan, 1100), "it moved before setting off");
        VoyagePlan elsewhere = VoyagePlan.of(Level.NETHER, 1000, -2000, 4000, -2000, 1000, 200, 3.4, 90 * 20, 128);
        assertEquals(new Vec3(1000, 400, -2000), PLACE.overAt(elsewhere, 3000.5), "a voyage over another surface moved it");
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
