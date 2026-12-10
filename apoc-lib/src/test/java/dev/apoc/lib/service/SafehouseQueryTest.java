package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.apoc.lib.service.SafehouseQuery.Safehouse;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.junit.jupiter.api.Test;

class SafehouseQueryTest {
    private record Two(List<Safehouse> active) implements SafehouseQuery {
        @Override
        public List<Safehouse> active(ServerLevel level) {
            return active;
        }

        @Override
        public boolean hit(ServerLevel level, BlockPos generator, float damage, @Nullable Entity by) {
            return false;
        }
    }

    @Test
    void withoutAProviderThereAreNone() {
        assertEquals(List.of(), SafehouseQuery.ABSENT.active(null));
        assertEquals(Optional.empty(), SafehouseQuery.ABSENT.at(null, BlockPos.ZERO));
        assertFalse(SafehouseQuery.ABSENT.hit(null, BlockPos.ZERO, 5, null));
    }

    @Test
    void itReachesItsRadiusRoundTheGeneratorAtAnyHeight() {
        Safehouse house = new Safehouse(new BlockPos(100, 64, -40), 32);
        SafehouseQuery query = new Two(List.of(house));
        for (int y : new int[] {-64, 64, 300}) {
            assertEquals(Optional.of(house), query.at(null, new BlockPos(132, y, -40)), "32 blocks east at y " + y);
            assertEquals(Optional.empty(), query.at(null, new BlockPos(133, y, -40)), "33 blocks east at y " + y);
            assertEquals(Optional.empty(), query.at(null, new BlockPos(123, y, -17)), "23 east and 23 south at y " + y);
        }
    }

    @Test
    void whereTwoOverlapItIsTheNearer() {
        Safehouse west = new Safehouse(new BlockPos(0, 64, 0), 32);
        Safehouse east = new Safehouse(new BlockPos(40, 64, 0), 32);
        for (SafehouseQuery query : List.of(new Two(List.of(west, east)), new Two(List.of(east, west)))) {
            assertEquals(Optional.of(west), query.at(null, new BlockPos(19, 64, 0)));
            assertEquals(Optional.of(east), query.at(null, new BlockPos(21, 64, 0)));
            assertEquals(Optional.of(west), query.at(null, new BlockPos(-20, 64, 0)));
        }
    }
}
