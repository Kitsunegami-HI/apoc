package dev.apoc.land.place;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class FrameTest {
    /** A column of the frame lies where the game puts that column of a template turned so, within the box; and a point where its column is. */
    @Test
    void itTurnsAsTheGameTurnsATemplate() {
        for (Rotation turn : Rotation.values()) {
            Frame frame = new Frame(100, -50, 7, 4, turn);
            BoundingBox box = frame.box();
            assertEquals(turn == Rotation.NONE || turn == Rotation.CLOCKWISE_180 ? 7 : 4, box.getXSpan(), "how wide it is turned " + turn);
            BlockPos zero = StructureTemplate.getZeroPositionWithTransform(new BlockPos(100, 0, -50), Mirror.NONE, turn, 7, 4);
            Set<BlockPos> seen = new HashSet<>();
            for (int x = 0; x < 7; x++) for (int z = 0; z < 4; z++) {
                BlockPos at = new BlockPos(frame.x(x, z), 0, frame.z(x, z));
                assertEquals(StructureTemplate.transform(new BlockPos(x, 0, z), Mirror.NONE, turn, BlockPos.ZERO).offset(zero), at, x + ", " + z + " turned " + turn);
                assertTrue(box.isInside(at) && seen.add(at), at + " is out of " + box + " or there twice");
                Vec3 middle = frame.at(new Vec3(x + 0.5, 2, z + 0.5), 64);
                assertEquals(new Vec3(at.getX() + 0.5, 66, at.getZ() + 0.5), middle, "the middle of it turned " + turn);
            }
        }
    }

    /** One looks along the wedge, not beside it and not behind the eye; and the line climbs from the eye to the aim and on. */
    @Test
    void oneLooksThroughAFan() {
        Fan fan = new Fan(new Vec3(0.5, 66, 0.5), new Vec3(0.5, 76, 40.5), 16);
        assertEquals(66, fan.line(0, 0, 64), 0.01);
        assertEquals(71, fan.line(4, 20, 64), 0.01);
        assertEquals(76, fan.line(8, 40, 64), 0.01);
        assertEquals(86, fan.line(16, 80, 64), 0.01);
        assertTrue(Double.isNaN(fan.line(6, 20, 64)) && Double.isNaN(fan.line(0, -2, 64)) && Double.isNaN(fan.line(0, 120, 64)), "it is wider or longer than it is");
        assertTrue(fan.meets(new BoundingBox(-30, 60, 60, 0, 70, 70), 64));
        assertTrue(!fan.meets(new BoundingBox(20, 60, 0, 40, 70, 30), 64) && !fan.meets(new BoundingBox(-5, 60, 110, 5, 70, 120), 64));
    }
}
