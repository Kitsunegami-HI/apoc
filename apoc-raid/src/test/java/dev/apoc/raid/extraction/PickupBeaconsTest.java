package dev.apoc.raid.extraction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class PickupBeaconsTest {
    private static final BlockPos CAMP = new BlockPos(100, 64, -40), ROOF = new BlockPos(511, 80, 0);

    @Test
    void theyAreSavedEachAsItIs() {
        PickupBeacons data = new PickupBeacons();
        data.put(CAMP, false);
        data.put(ROOF, true);
        CompoundTag saved = data.save(new CompoundTag(), null);
        assertEquals(List.of(CAMP, ROOF), PickupBeacons.load(saved, null).all());
        assertEquals(saved, PickupBeacons.load(saved, null).save(new CompoundTag(), null));
        data.put(CAMP, true);
        data.remove(ROOF);
        assertEquals(List.of(CAMP), data.all());
        assertEquals(1, data.save(new CompoundTag(), null).getLongArray("safehouse_beacons").length);
    }

    @Test
    void oneNearIsFoundAcrossARegionEdge() {
        PickupBeacons data = new PickupBeacons();
        data.put(ROOF, true);
        assertTrue(data.anyNear(new BlockPos(519, 0, -8), 8));
        assertFalse(data.anyNear(new BlockPos(520, 0, 0), 8));
        assertFalse(data.anyNear(new BlockPos(511, 80, 9), 8));
        data.remove(ROOF);
        assertFalse(data.anyNear(ROOF, 8));
    }
}
