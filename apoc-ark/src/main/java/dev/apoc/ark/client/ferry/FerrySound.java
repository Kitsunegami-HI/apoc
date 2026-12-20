package dev.apoc.ark.client.ferry;

import dev.apoc.ark.ferry.Ferry;
import dev.apoc.ark.ferry.FerryFlight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/** One of the sounds a ferry makes all the while: the harder its thrusters burn, the louder and the higher. */
final class FerrySound extends AbstractTickableSoundInstance {
    private final Ferry ferry;
    private final float idle, full;
    private double lastDistance = Double.NaN;
    private float closingSpeed;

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
        FerryFlight flight = ferry.flight();
        double time = ferry.time(1);
        FerryFlight.Pose pose = flight.at(time);
        x = ferry.getX();
        y = ferry.getY() + 1.5;
        z = ferry.getZ();
        // Use the camera, as the passenger stays on the pad during the ascent shot.
        double distance = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(ferry.position());
        double change = lastDistance - distance;
        lastDistance = distance;
        // Ignore camera cuts and smooth the speed over a few ticks.
        float speed = !flight.stands(time) && Math.abs(change) < 3 ? (float) change : 0;
        closingSpeed = Mth.lerp(0.25f, closingSpeed, speed);
        float power = (pose.thrust() - FerryFlight.IDLE) / (1 - FerryFlight.IDLE);
        volume = Mth.lerp(power, idle, full);
        pitch = pitch(power, closingSpeed);
    }

    /** The engine loop has 13 pulses per second at native pitch. */
    static float pitch(float power, float closingSpeed) {
        return Mth.lerp(power, 0.84f, 1.07f) + power * Mth.clamp(0.25f * closingSpeed, -0.23f, 0.11f);
    }
}
