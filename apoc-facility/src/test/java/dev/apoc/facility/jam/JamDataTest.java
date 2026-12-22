package dev.apoc.facility.jam;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.facility.ApocFacility;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class JamDataTest {
    private static final ResourceLocation VEINS = ApocFacility.id("veins"), WEDGE = ApocFacility.id("wedge");
    private static final BlockPos A = new BlockPos(3, 64, -5), B = new BlockPos(-20, 10, 4);

    @Test
    void outlastsARestart() {
        JamData data = new JamData();
        data.jam(A, VEINS, 0);
        data.jam(A, WEDGE, 500);
        data.jam(B, WEDGE, 900);
        JamData back = JamData.load(data.save(new CompoundTag(), null), null);
        assertEquals(Map.of(A, VEINS), back.in(new ChunkPos(A)));
        assertEquals(Map.of(B, WEDGE), back.in(new ChunkPos(B)));
        assertEquals(List.of(new JamData.Held(A, WEDGE)), back.over(500));
        assertTrue(back.free(A, VEINS));
        assertEquals(Optional.of(WEDGE), back.by(A));
    }

    @Test
    void itsTimeIsUpOnceItIsLetGoOfUnseen() {
        JamData data = new JamData();
        assertFalse(data.expire(A, VEINS));
        assertTrue(data.isEmpty());
        data.jam(A, VEINS, 0);
        data.jam(A, WEDGE, 0);
        assertTrue(data.expire(A, VEINS));
        assertEquals(List.of(new JamData.Held(A, VEINS)), data.over(1));
        data.forget(A);
        assertTrue(data.isEmpty());
    }

    @Test
    void keepsNothingOfAFreedDoor() {
        JamData data = new JamData();
        assertFalse(data.free(A, VEINS));
        data.jam(A, VEINS, 0);
        assertFalse(data.free(A, WEDGE));
        assertTrue(data.free(A, VEINS));
        assertTrue(data.isEmpty());
        assertEquals(List.of(), data.over(Long.MAX_VALUE));
    }
}
