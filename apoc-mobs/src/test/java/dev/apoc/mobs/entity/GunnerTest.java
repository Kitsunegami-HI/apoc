package dev.apoc.mobs.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.IntSummaryStatistics;
import java.util.stream.IntStream;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

class GunnerTest {
    @Test
    void aFewRoundsWithinWhatItHolds() {
        RandomSource random = RandomSource.create(4);
        for (boolean shotgun : new boolean[] {false, true}) {
            for (int room : new int[] {1, 4, 8, 30}) {
                IntSummaryStatistics loads = IntStream.range(0, 500).map(i -> Gunner.rounds(shotgun, room, random)).summaryStatistics();
                assertEquals(Math.min(room, shotgun ? 2 : 6), loads.getMin());
                assertEquals(Math.min(room, shotgun ? 5 : 14), loads.getMax());
            }
        }
    }
}
