package dev.apoc.ark.client.boat;

import dev.apoc.ark.boat.BoatShape.Fixture;
import dev.apoc.ark.boat.CabinBoat;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/** A boat's engine, turning over or at work: the one goes over into the other as she gathers way, and rises with her speed. */
final class BoatSound extends AbstractTickableSoundInstance {
    /** Blocks a tick at full speed. */
    private static final float FULL = 0.4f;
    private final CabinBoat boat;
    private final boolean works;
    private float power, strain;

    BoatSound(CabinBoat boat, SoundEvent sound, boolean works) {
        super(sound, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.boat = boat;
        this.works = works;
        looping = true;
        delay = 0;
        follow();
        volume = 0.01f;
    }

    @Override
    public void tick() {
        if (boat.isRemoved() || !boat.on(Fixture.ENGINE)) stop();
        else follow();
    }

    private void follow() {
        x = boat.getX();
        y = boat.getY();
        z = boat.getZ();
        power = Mth.lerp(0.15f, power, Math.min(1, (float) boat.pose().minus(boat.drawn(0)).horizontalDistance() / FULL));
        // Held back, or on a chain, it works however slow she is: louder than her pace would have it, and lower.
        strain = Mth.lerp(0.1f, strain, boat.labours() ? 1 : 0);
        // From a fifth of her speed on she is no longer idling.
        float share = Math.max(strain, Mth.clamp(power / 0.2f, 0, 1));
        volume = works ? share * Mth.lerp(Math.max(strain, power), 0.45f, 0.8f) : 0.55f * (1 - share);
        pitch = works ? Mth.lerp(power, 0.62f, 1) * (1 - 0.14f * strain) : 1 + power;
    }

    /** It is there from the start, though nothing is to be heard of it yet. */
    @Override
    public boolean canStartSilent() {
        return true;
    }
}
