package dev.apoc.trade.place;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

/** Where a spot is in a drawing that is another with east and west changed over; the rest is in the GameTests. */
class SiteTest {
    private static final ResourceLocation PLAIN = ResourceLocation.parse("a:house/0"), OTHER = ResourceLocation.parse("a:house/1");
    private static final Place HOUSE = new Place(Component.empty(), List.of(), List.of(), List.of(), new BlockPos(0, -4, 0),
            Map.of("room", new Place.Spot(Component.empty(), new BlockPos(2, 1, 3), new BlockPos(5, 3, 8), Optional.of(new BlockPos(2, 1, 4)))), Map.of(OTHER, 47));

    private static Site site(ResourceLocation template, Rotation turn) {
        return new Site(Level.OVERWORLD, Site.Kind.STRUCTURE, ResourceLocation.parse("a:house"), List.of(new BoundingBox(0, 0, 0, 1, 1, 1)), new BlockPos(100, 60, 200), turn, Optional.of(template));
    }

    @Test
    void aMirroredDrawingHasItOnTheOtherSide() {
        BlockPos point = HOUSE.spots().get("room").middle();
        assertEquals(new BlockPos(102, 65, 204), site(PLAIN, Rotation.NONE).at(HOUSE, point));
        assertEquals(new BlockPos(145, 65, 204), site(OTHER, Rotation.NONE).at(HOUSE, point));
        assertEquals(new BlockPos(96, 65, 245), site(OTHER, Rotation.CLOCKWISE_90).at(HOUSE, point));
        assertEquals(new BoundingBox(142, 65, 203, 145, 67, 208), site(OTHER, Rotation.NONE).box(HOUSE, HOUSE.spots().get("room")));
    }
}
