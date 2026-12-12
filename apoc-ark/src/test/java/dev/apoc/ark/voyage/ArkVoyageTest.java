package dev.apoc.ark.voyage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.apoc.ark.ArkConfig;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class ArkVoyageTest {
    private static ArkVoyage reread(ArkVoyage voyage) {
        return ArkVoyage.load(voyage.save(new CompoundTag(), null), null);
    }

    /** The tank, where and when it moored, the voyage and the fuel it is due, and the vote are all kept. */
    @Test
    void everythingIsKept() {
        ArkConfig.Ship ship = ArkConfig.Ship.DEFAULT;
        ArkVoyage voyage = new ArkVoyage();
        voyage.addFuel(12);
        VoyagePlan home = VoyagePlan.of(Level.OVERWORLD, 0, 0, 512, 0, 0, 0, 3.4, 0, 128);
        voyage.start(ship, home, 0);
        voyage.moor(home, 4000);
        VoyagePlan next = VoyagePlan.of(Level.OVERWORLD, 512, 0, 512, 1024, 5000, 3600, 3.4, 1800, 128);
        voyage.start(ship, next, 8);
        VoyageVote vote = VoyageVote.propose(7, UUID.randomUUID(), "a", 1, 2, 768, 1280, 8, 5100, 1200);
        voyage.vote(vote);
        assertEquals(1, voyage.nextVoteNumber());
        assertEquals(2, voyage.nextVoteNumber());
        ArkVoyage read = reread(voyage);
        assertEquals(3, read.nextVoteNumber(), "the votes' numbers start over after a restart");
        assertEquals(12, read.fuel());
        assertEquals(Optional.of(new ColumnPos(512, 0)), read.moored(ship));
        assertEquals(4000, read.mooredAt(ship));
        assertEquals(Optional.of(next), read.plan(ship));
        assertEquals(8, read.fuelDue());
        assertEquals(Optional.of(vote), read.vote());
    }

    /** Setting off burns what it is due, once; an empty tank pays what it has. Forgetting keeps the tank. */
    @Test
    void itBurnsWhatItIsDueOnceAndKeepsTheTank() {
        ArkConfig.Ship ship = ArkConfig.Ship.DEFAULT;
        ArkVoyage voyage = new ArkVoyage();
        voyage.addFuel(10);
        voyage.start(ship, VoyagePlan.of(Level.OVERWORLD, 0, 0, 1024, 0, 0, 0, 3.4, 0, 128), 8);
        assertEquals(8, voyage.payFuel());
        assertEquals(2, voyage.fuel());
        assertEquals(0, voyage.payFuel(), "paid twice");
        voyage.start(ship, VoyagePlan.of(Level.OVERWORLD, 0, 0, 2048, 0, 0, 0, 3.4, 0, 128), 16);
        assertEquals(2, voyage.payFuel(), "an empty tank pays what it has");
        voyage.forget();
        voyage.addFuel(5);
        assertEquals(5, voyage.fuel());
        assertTrue(reread(voyage).vote().isEmpty());
        assertEquals(-1, reread(voyage).mooredAt(ship));
    }

    /** A vote and the tank are kept before the ark has ever sailed. */
    @Test
    void aVoteIsKeptBeforeTheArkHasSailed() {
        ArkVoyage voyage = new ArkVoyage();
        voyage.addFuel(3);
        VoyageVote vote = VoyageVote.propose(7, UUID.randomUUID(), "a", 1, 0, 768, 256, 4, 10, 1200);
        voyage.vote(vote);
        ArkVoyage read = reread(voyage);
        assertEquals(Optional.of(vote), read.vote());
        assertEquals(3, read.fuel());
    }

    /** A world from before the stay was kept: where it moored counts, when not. */
    @Test
    void anOldWorldHasNoStay() {
        CompoundTag tag = new CompoundTag();
        CompoundTag base = new CompoundTag();
        base.putString("surface", "minecraft:overworld");
        tag.put("base", base);
        tag.putIntArray("moored", new int[] {512, 0});
        ArkVoyage read = ArkVoyage.load(tag, null);
        assertEquals(Optional.of(new ColumnPos(512, 0)), read.moored(ArkConfig.Ship.DEFAULT));
        assertEquals(-1, read.mooredAt(ArkConfig.Ship.DEFAULT));
        assertEquals(0, read.fuel());
    }
}
