package dev.apoc.lib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import org.junit.jupiter.api.Test;

class CompanionQueryTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID();

    @Test
    void withoutAProviderNobodyHasCompanionsOnDuty() {
        assertTrue(CompanionQuery.ABSENT.onDutyOf(UUID.randomUUID()).isEmpty());
        assertTrue(CompanionQuery.ABSENT.onDuty(UUID.randomUUID()));
    }

    /** lib 1.33.0: without apoc-companion, or with a query from before, nobody counts as dead. */
    @Test
    void withoutAProviderNobodyCountsAsDead() {
        assertFalse(CompanionQuery.ABSENT.countedDead(UUID.randomUUID()));
        assertFalse(query(Set.of()).countedDead(A));
    }

    @Test
    void aQueryThatKeepsNoOrdersHasThemAllFollowing() {
        assertTrue(CompanionQuery.ABSENT.follows(UUID.randomUUID()));
        assertTrue(query(Set.of()).follows(A));
    }

    @Test
    void aQueryThatKeepsNoDutyHasThemAllOnDuty() {
        CompanionQuery all = new CompanionQuery() {
            @Override
            public List<UUID> companionsOf(UUID player) {
                return List.of(A, B, C);
            }

            @Override
            public @Nullable UUID ownerOf(Entity entity) {
                return null;
            }
        };
        assertTrue(all.onDuty(B));
        assertEquals(List.of(A, B, C), all.onDutyOf(UUID.randomUUID()));
    }

    @Test
    void thoseOffDutyAreLeftOut() {
        assertEquals(List.of(A, C), query(Set.of(B)).onDutyOf(UUID.randomUUID()));
    }

    /** Everyone owns A, B and C; {@code off} are off duty. */
    private static CompanionQuery query(Set<UUID> off) {
        return new CompanionQuery() {
            @Override
            public List<UUID> companionsOf(UUID player) {
                return List.of(A, B, C);
            }

            @Override
            public @Nullable UUID ownerOf(Entity entity) {
                return null;
            }

            @Override
            public boolean onDuty(UUID companion) {
                return !off.contains(companion);
            }
        };
    }
}
