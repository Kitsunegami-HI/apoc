package dev.apoc.ark.client.ferry;

import dev.apoc.ark.ferry.Ferry;
import dev.apoc.ark.ferry.FerryFlight;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/** One of the sounds a ferry makes all the while: the harder its thrusters burn, the louder and the higher. */
final class FerrySound extends AbstractTickableSoundInstance {
    private final Ferry ferry;
    private final float idle, full;

    /** @param idle how loud it is with the thrusters idling, and {@code full}, at their hardest */
    FerrySound(Ferry ferry, SoundEvent sound, float idle, float full) {
        super(sound, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.ferry = ferry;
        this.idle = idle;
        this.full = full;
        looping = true;
        delay = 0;
        follow();
    }

    @Override
    public void tick() {
        if (ferry.isRemoved()) stop();
        else follow();
    }

    private void follow() {
        FerryFlight.Pose pose = ferry.flight().at(ferry.time(1));
        x = ferry.getX();
        y = ferry.getY();
        z = ferry.getZ();
        volume = idle + (full - idle) * pose.thrust();
        pitch = 0.5f + 0.3f * pose.thrust();
    }
}
