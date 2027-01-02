package dev.apoc.instance.line;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** The loudspeaker of one stop or station. It says one thing after the other: what is to come next waits until it has finished. */
final class Voice {
    /** What it says: that a tram comes, and that it is about to leave. */
    enum Line {
        COMING(TramStops.COMING, 482), LEAVING(TramStops.LEAVING, 314);

        private final Supplier<SoundEvent> sound;
        /** How long that takes, in ticks: no less than the file does. */
        final int lasts;

        Line(Supplier<SoundEvent> sound, int lasts) {
            this.sound = sound;
            this.lasts = lasts;
        }
    }

    /** For how long it is silent between two, in ticks. */
    private static final int PAUSE = 20;
    /** When it may speak again, by the level's time. */
    private long free;

    /** Says it over {@code at}; false, and nothing is said, while it still speaks. */
    boolean says(ServerLevel level, BlockPos at, Line line) {
        if (level.getGameTime() < free) return false;
        free = level.getGameTime() + (line.lasts + PAUSE) / Stage.hurry;
        level.playSound(null, at.above(4), line.sound.get(), SoundSource.BLOCKS, 3, 1);
        return true;
    }
}
