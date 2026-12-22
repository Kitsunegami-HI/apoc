package dev.apoc.raid.supply;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.raid.supply.Drop.Due;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class DropTest {
    private static final SupplyRules R = SupplyRules.DEFAULT;
    private static final long MINUTE = SupplyRules.TICKS_PER_MINUTE;
    private static final ResourceKey<Level> OVERWORLD = ResourceKey.create(Registries.DIMENSION, ResourceLocation.withDefaultNamespace("overworld"));
    private static final BlockPos SITE = new BlockPos(100, 70, -40);
    private static final UUID LEADER = new UUID(1, 1), GUNMAN = new UUID(1, 2);

    private static Drop fresh() {
        return new Drop(3, SupplyCrate.Kind.SURVIVORS, OVERWORLD, 2, BlockPos.ZERO, 256, ResourceLocation.parse("apoc_raid:food"));
    }

    /** The ark's smoke is out five minutes after it landed, a survivors' crate's only once somebody has been in it. */
    @Test
    void theArksSmokeEnds() {
        Drop pod = new Drop(4, SupplyCrate.Kind.ARK, OVERWORLD, 2, BlockPos.ZERO, 12, ResourceLocation.parse("apoc_raid:green")), crate = fresh();
        for (Drop one : new Drop[]{pod, crate}) one.landed(UUID.randomUUID(), BlockPos.ZERO, 0, 1000);
        assertEquals(1000 + 5 * 60 * 20, pod.smokesUntil(PodRules.DEFAULT));
        assertEquals(Long.MAX_VALUE, crate.smokesUntil(PodRules.DEFAULT));
        assertTrue(pod.smokes() && crate.smokes());
        // Bandits want nothing of the ark's, and no wave comes for it.
        assertEquals(Due.NOTHING, pod.look(60 * MINUTE, false, true, R));
        assertFalse(pod.waveOwed());
        assertTrue(crate.waveOwed());
    }

    /** One that landed at active tick 0. */
    private static Drop landed() {
        Drop drop = fresh();
        drop.landed(new UUID(0, 9), SITE, 0, 5000);
        return drop;
    }

    @Test
    void leftAloneItIsGuardedThenEmptied() {
        Drop drop = landed();
        assertEquals(Due.NOTHING, drop.look(5 * MINUTE - 1, false, true, R));
        assertFalse(drop.guarded());
        assertTrue(drop.waveOwed(), "the infected it drew are gone before anyone came");
        assertEquals(Due.GUARDS, drop.look(5 * MINUTE, false, true, R));
        assertTrue(drop.guarded());
        assertFalse(drop.waveOwed(), "the infected are still to come with a squad there");
        assertTrue(drop.smokes(), "its smoke went out with the squad there");
        assertEquals(Due.NOTHING, drop.look(10 * MINUTE - 1, false, true, R));
        assertEquals(Due.EMPTIED, drop.look(10 * MINUTE, false, true, R));
        assertTrue(drop.emptied());
        assertFalse(drop.smokes(), "it is empty and still smokes");
        assertEquals(Due.NOTHING, drop.look(20 * MINUTE, false, true, R));
    }

    /** Not looked at for a long time (nobody was in the game to see it), both come one after the other at once. */
    @Test
    void timeNotLookedAtIsMadeUpFor() {
        Drop drop = landed();
        assertEquals(Due.GUARDS, drop.look(60 * MINUTE, false, true, R));
        assertEquals(Due.EMPTIED, drop.look(60 * MINUTE + 20, false, true, R));
    }

    @Test
    void somebodyNearStartsTheTimeOver() {
        Drop drop = landed();
        assertEquals(Due.NOTHING, drop.look(4 * MINUTE, true, true, R));
        assertEquals(Due.NOTHING, drop.look(9 * MINUTE - 1, false, true, R), "guarded less than its time after somebody was there");
        assertEquals(Due.NOTHING, drop.look(9 * MINUTE, true, true, R), "guarded with somebody there");
        assertEquals(Due.GUARDS, drop.look(14 * MINUTE, false, true, R));
        drop.guardsCame(List.of(LEADER, GUNMAN));
        assertEquals(Due.NOTHING, drop.look(18 * MINUTE, true, true, R));
        assertEquals(Due.NOTHING, drop.look(27 * MINUTE, false, true, R), "emptied less than its time after somebody was there");
        assertEquals(Due.EMPTIED, drop.look(28 * MINUTE, false, true, R));
    }

    @Test
    void whatIsOpenedIsLeftAlone() {
        Drop drop = landed();
        drop.open();
        assertFalse(drop.smokes(), "it is open and still smokes");
        assertEquals(Due.NOTHING, drop.look(60 * MINUTE, false, true, R));
        assertFalse(drop.guarded() || drop.emptied());
    }

    /** Opened before the squad that was due by then has emptied it, it is whoever opened it's: nothing goes from it any more. */
    @Test
    void whoeverOpensItFirstHasIt() {
        Drop drop = landed();
        drop.look(60 * MINUTE, false, true, R);
        drop.look(60 * MINUTE, false, true, R);
        assertTrue(drop.emptied() && !drop.stripped());
        drop.open();
        assertFalse(drop.emptied(), "it is still to be emptied");
        assertTrue(drop.opened() && !drop.smokes());

        Drop late = landed();
        late.look(60 * MINUTE, false, true, R);
        late.look(60 * MINUTE, false, true, R);
        late.strip(List.of());
        late.open();
        assertTrue(late.emptied(), "emptied long before, it is not any more");
    }

    @Test
    void withoutBanditsNobodyComes() {
        Drop drop = landed();
        assertEquals(Due.NOTHING, drop.look(60 * MINUTE, false, false, R));
        assertTrue(drop.waveOwed() && drop.smokes());
    }

    @Test
    void aDeadSquadEmptiesNothing() {
        Drop drop = landed();
        drop.look(5 * MINUTE, false, true, R);
        drop.guardsCame(List.of(LEADER, GUNMAN));
        assertTrue(drop.guardDied(LEADER));
        assertFalse(drop.guardDied(LEADER), "one died twice");
        assertTrue(drop.guardDied(GUNMAN));
        assertEquals(Due.NOTHING, drop.look(60 * MINUTE, false, true, R));
    }

    /** With no room for any of them, the crate they were to empty stays as it is. */
    @Test
    void aSquadThatCouldNotComeEmptiesNothing() {
        Drop drop = landed();
        drop.look(60 * MINUTE, false, true, R);
        drop.look(60 * MINUTE, false, true, R);
        assertTrue(drop.emptied());
        drop.guardsCame(List.of());
        assertFalse(drop.emptied());
        assertTrue(drop.smokes());
        assertEquals(Due.NOTHING, drop.look(90 * MINUTE, false, true, R));
    }

    /** Whoever dies drops what they took if they were the leader, or if the leader is dead. */
    @Test
    void theLeaderHasWhatTheyTook() {
        Drop drop = landed();
        drop.look(5 * MINUTE, false, true, R);
        drop.guardsCame(List.of(LEADER, GUNMAN));
        assertFalse(drop.leaderless());
        drop.guardDied(GUNMAN);
        assertFalse(drop.leaderless(), "a gunman's death drops the leader's things");
        drop.guardDied(LEADER);
        assertTrue(drop.leaderless());
    }

    @Test
    void onlyOnTheGroundDoesItSmoke() {
        Drop drop = fresh();
        assertFalse(drop.smokes());
        drop.inbound(SITE, 100);
        assertFalse(drop.smokes());
        drop.falling(new UUID(0, 9), 200);
        assertFalse(drop.smokes());
        assertEquals(Due.NOTHING, drop.look(60 * MINUTE, false, true, R), "guarded in the air");
        drop.landed(new UUID(0, 9), SITE, 200, 5000);
        assertTrue(drop.smokes());
    }

    @Test
    void itIsReadBackAsItWas() {
        Drop drop = landed();
        drop.look(5 * MINUTE, false, true, R);
        drop.guardsCame(List.of(LEADER, GUNMAN));
        drop.guardDied(GUNMAN);
        Drop back = Drop.load(drop.save(RegistryAccess.EMPTY), RegistryAccess.EMPTY).orElseThrow();
        assertEquals(3, back.id());
        assertEquals(2, back.round());
        assertEquals(SITE, back.pos());
        assertEquals(256, back.reach());
        assertEquals(OVERWORLD, back.dimension());
        assertEquals(drop.theme(), back.theme());
        assertEquals(Drop.Phase.LANDED, back.phase());
        assertEquals(5000, back.landedAt());
        assertEquals(drop.crate(), back.crate());
        assertEquals(Set.of(LEADER), back.guards());
        assertTrue(back.guarded() && back.guardsCame() && !back.waveOwed() && !back.emptied() && !back.opened());
        assertFalse(back.leaderless(), "who leads is forgotten");
        assertEquals(Due.NOTHING, back.look(10 * MINUTE - 1, false, true, R), "loading makes it older");
        assertEquals(Due.EMPTIED, back.look(10 * MINUTE, false, true, R), "loading starts its time over");
        assertTrue(Drop.load(back.save(RegistryAccess.EMPTY), RegistryAccess.EMPTY).orElseThrow().emptied());

        Drop inbound = fresh();
        inbound.call();
        inbound.inbound(SITE, 1234);
        back = Drop.load(inbound.save(RegistryAccess.EMPTY), RegistryAccess.EMPTY).orElseThrow();
        assertEquals(Drop.Phase.INBOUND, back.phase());
        assertEquals(1234, back.until());
        assertTrue(back.called() && !fresh().called(), "whether it was called for is forgotten");
    }
}
