package dev.apoc.companion.body;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.Jams;
import dev.apoc.lib.service.GunWear;
import dev.apoc.mobs.ai.boat.Place;
import javax.annotation.Nullable;
import net.minecraft.world.item.ItemStack;

/**
 * A companion clearing her jammed gun where she has stopped (design doc: companions, squad AI, 卡壳; lib 1.35.0): in a fight
 * in cover ({@link Fight}), out of one where she stands ({@link Body}, at {@link dev.apoc.companion.brain.Job.Kind#CLEAR}).
 * She works at it ({@link Jams#CLIP}; till that clip comes, her reload clip plays under it) as long as a player takes
 * ({@link Jams#ticks}), then it is cleared as a player's is (lib {@code GunWear#clearJam}): it fires again, and the round
 * that was in the way goes into what she carries ({@link Carried}), or at her feet. Cut short, it begins again: moved
 * more than {@link #MOVED} off where she began, hit hard ({@link Jams#HIT_HARD}), another gun in her hand, or stopped
 * (her job changed).
 */
final class Unjamming {
    /** Moved this far off where she began (blocks, flat), she begins again. */
    static final double MOVED = 1.0;

    private final CompanionEntity her;
    private long doneAt = -1;
    private @Nullable Place at;
    private @Nullable ItemStack gun;
    private int hits;

    Unjamming(CompanionEntity her) {
        this.her = her;
    }

    /** A tick of hers clearing it where she is, stopped. Whether it is cleared now. */
    boolean tick(long now) {
        ItemStack held = her.getMainHandItem();
        if (doneAt >= 0 && (held != gun || her.position().subtract(at.now()).horizontalDistance() > MOVED || her.hardHits() != hits)) cancel();
        if (doneAt < 0) {
            int ticks = Jams.ticks();
            doneAt = now + ticks;
            at = Place.on(her.aboard(), her.position());
            gun = held;
            hits = her.hardHits();
            her.act(Jams.CLIP, ticks);
            her.reloading(ticks, false);
            return false;
        }
        if (now < doneAt) return false;
        cancel();
        boolean cleared = GunWear.get().clearJam(her, held, Carried.of(her));
        Carried.flush(her);
        return cleared;
    }

    /** Stops: next time she begins again. */
    void cancel() {
        doneAt = -1;
        at = null;
        gun = null;
    }

    /** Whether she is at it now. */
    boolean clearing() {
        return doneAt >= 0;
    }
}
