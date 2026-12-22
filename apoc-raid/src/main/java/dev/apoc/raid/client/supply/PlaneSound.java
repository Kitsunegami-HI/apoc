package dev.apoc.raid.client.supply;

import dev.apoc.raid.supply.Flight;
import dev.apoc.raid.supply.Flyover;
import dev.apoc.raid.supply.Supplies;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** The plane that brings a crate, which is only heard: where it is, from out of earshot to out of earshot, its pitch falling as it passes. */
final class PlaneSound extends AbstractTickableSoundInstance {
    /** How much its pitch gives way to its speed: a little more than sound does, to be heard at this pace. */
    private static final float DOPPLER = 0.09f;

    private final Flyover flight;
    private int tick;
    private double lastDistance = Double.NaN;
    private float closing;

    private PlaneSound(Flyover flight) {
        super(Supplies.PLANE.get(), SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.flight = flight;
        looping = true;
        delay = 0;
        volume = 1;
        follow();
    }

    static void play(Flyover flight) {
        Minecraft.getInstance().getSoundManager().play(new PlaneSound(flight));
    }

    @Override
    public void tick() {
        if (++tick > flight.ticks() || Minecraft.getInstance().level == null) stop();
        else follow();
    }

    private void follow() {
        Vec3 at = new Flight(flight.from(), flight.to(), 0, flight.ticks()).at(tick);
        x = at.x;
        y = at.y;
        z = at.z;
        double distance = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(at);
        // Not a jump of the camera's.
        float speed = Double.isNaN(lastDistance) || Math.abs(lastDistance - distance) > 30 ? closing : (float) (lastDistance - distance);
        lastDistance = distance;
        closing = Mth.lerp(0.2f, closing, speed);
        pitch = Mth.clamp(1 + DOPPLER * closing / 3.5f, 0.8f, 1.2f);
    }
}
