package dev.apoc.mobs.entity;

import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** One clock and one set of curves for the server's hit boxes and the client's skin. */
public record TendrilPose(float progress, float open, float phase, float lift, float lash, float stride, float speed, int lost) {
    // Four supports on the left, four on the right, then three lashes on each side, front to back.
    public static final int SUPPORTS = 8, LASHES = 6, COUNT = SUPPORTS + LASHES;
    public static final int FEET = (1 << SUPPORTS) - 1, ALL = (1 << COUNT) - 1;

    public static TendrilPose of(WreckMimic car, float partial) {
        float progress = car.opening(partial);
        float open = progress * progress * (3 - 2 * progress);
        if (car.deathTime > 0) open *= Math.max(0, 1 - (car.deathTime + partial) / 14);
        // tickCount starts over on tracking. Game time and the entity id agree even for a late arrival.
        double time = car.level().getGameTime() + (double) partial;
        float phase = (float) ((time * 0.17 + car.getId()) % (Math.PI * 10));
        float lift = open * (0.76F + 0.06F * Mth.sin(phase * 2) + 0.32F * Mth.sin(progress * Mth.PI))
                * Mth.sqrt(car.supports() / (float) SUPPORTS);
        float lash = car.lashes() == 0 ? 0 : Mth.clamp(1 - Math.abs(car.lashAge(partial) - WreckMimic.WIND_UP) / 5, 0, 1);
        float speed = Math.min(1, (float) Math.hypot(car.getX() - car.xo, car.getZ() - car.zo) * 4);
        return new TendrilPose(progress, open, phase, lift, lash, (float) (time * 0.56 % Mth.TWO_PI), speed, car.lost());
    }

    public Curve curve(int index) {
        if (index < SUPPORTS) {
            int side = index < 4 ? -1 : 1, i = index % 4;
            float z = (i - 1.5F) * 0.78F;
            float step = stride + i * 2.6F + side * Mth.HALF_PI;
            float wave = phase + i * 1.7F + side;
            float out = side * (1.4F + 0.17F * Mth.sin(wave) + 0.18F * Math.abs(z));
            float foot = 0.06F + Math.max(0, Mth.sin(step)) * 0.42F * speed;
            float reach = z * 1.6F + 0.46F * Mth.cos(step) * speed + 0.14F * Mth.sin(wave);
            return new Curve(open, 0.205F, wave, new Vector3f(side * 0.34F, lift + 0.35F, z),
                    new Vector3f(out * 1.35F, lift + 1.25F + 0.35F * Mth.cos(wave), z * 1.2F),
                    new Vector3f(out * 0.7F, foot - 0.26F, reach),
                    new Vector3f(out * 1.3F, foot, reach + 0.24F * side));
        }
        int i = (index - SUPPORTS) % 3, side = index - i == SUPPORTS ? -1 : 1;
        float wave = phase * 1.2F + 2.3F * i + side;
        float z = (i - 1) * 1.16F;
        float high = 2.75F + 0.48F * Mth.sin(wave);
        float spread = side * (1.6F + 0.48F * Mth.cos(wave));
        // The first surviving lash on either side takes over if the front one is gone.
        int ahead = ((1 << i) - 1) << (index - i);
        float strike = (lost & ahead) == ahead ? lash : 0;
        return new Curve(open, i == 0 ? 0.18F : 0.13F, wave, new Vector3f(side * 0.52F, lift + 0.45F, z),
                new Vector3f(2.25F * side, 0.5F, z * 1.65F),
                new Vector3f(spread, high + 0.9F, z * 1.8F),
                new Vector3f(Mth.lerp(strike, spread * 0.66F, side * 0.15F),
                        Mth.lerp(strike, high - 0.45F, 1), Mth.lerp(strike, z * 1.25F + Mth.sin(wave), -3.3F)));
    }

    public record Curve(float open, float thickness, float phase, Vector3f base, Vector3f a, Vector3f b, Vector3f tip) {
        public void point(float t, Vector3f point) {
            float u = 1 - t;
            point.set(base).mul(u * u * u).fma(3 * u * u * t, a).fma(3 * u * t * t, b).fma(t * t * t, tip);
            float curl = 0.13F * Mth.sin(t * Mth.PI);
            point.add(curl * Mth.sin(phase * 2 - 10 * t), 0, curl * Mth.cos(phase - 12 * t));
            point.lerp(base, 1 - open);
        }

        public float radius(float t) {
            return thickness * open * (1 - t * t) * (1 + 0.1F * Mth.sin(phase * 2 - 16 * t));
        }
    }
}
