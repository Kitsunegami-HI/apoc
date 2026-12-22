package dev.apoc.raid.nest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** What is kept of a nest with the world. */
class NestTest {
    private static final ResourceLocation KIND = ResourceLocation.fromNamespaceAndPath("apoc_raid", "building");
    private static final BlockPos AT = new BlockPos(-20, 5, 33), HOME = new BlockPos(-300, 0, 40);

    private static Nest nest() {
        return new Nest(UUID.randomUUID(), AT, KIND, HOME, 7);
    }

    @Test
    void comesBackAsItWas() {
        Nest nest = nest();
        long one = new BlockPos(-17, 5, 33).asLong(), two = new BlockPos(-16, 5, 33).asLong(), three = new BlockPos(1, 9, -80).asLong(), door = new BlockPos(3, 5, 3).asLong();
        for (long vein : new long[] {one, two, three}) nest.add(vein);
        nest.doors.add(door);
        nest.sampled = true;
        nest.called = 1234;
        nest.state = Nest.State.FADING;
        Nest back = Nest.load(nest.save());
        assertNotNull(back);
        assertEquals(nest.core(), back.core());
        assertEquals(AT, back.at());
        assertEquals(KIND, back.kindId());
        assertEquals(HOME, back.home());
        assertEquals(7, back.epoch);
        assertEquals(Nest.State.FADING, back.state());
        assertEquals(Set.of(one, two, three), Set.copyOf(back.all()));
        assertTrue(back.has(BlockPos.of(three)));
        assertEquals(Set.of(door), Set.copyOf(back.doors()));
        assertTrue(back.sampled());
        assertEquals(1234, back.called);
        assertTrue(back.grown());
    }

    /** What it was still to put down it puts down after: nothing of it is lost with the world saved in between. */
    @Test
    void goesOnGrowing() {
        Nest nest = nest();
        nest.seeking = true;
        assertFalse(Nest.load(nest.save()).grown());
        nest.seeking = false;
        nest.growing.addAll(List.of(new Growth.Vein(5, 3), new Growth.Vein(9, 32)));
        nest.reaching.add(new Growth.Door(77, 12));
        Nest back = Nest.load(nest.save());
        assertFalse(back.grown());
        assertEquals(List.copyOf(nest.growing), List.copyOf(back.growing));
        assertEquals(List.of(77L), back.reaching.stream().map(Growth.Door::pos).toList());
    }

    @Test
    void losesAVeinAndItsEmptyChunk() {
        Nest nest = nest();
        long vein = new BlockPos(40, 5, 40).asLong();
        nest.add(vein);
        assertTrue(nest.drop(vein));
        assertFalse(nest.drop(vein));
        assertEquals(0, nest.size());
        assertTrue(nest.veins.isEmpty());
    }

    @Test
    void nothingComesOfWhatIsNoNest() {
        assertNull(Nest.load(new CompoundTag()));
    }
}
