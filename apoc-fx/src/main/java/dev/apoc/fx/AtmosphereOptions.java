package dev.apoc.fx;

import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.network.codec.StreamCodec;

/**
 * What one call to {@link Atmosphere} overrides in the profile, for this player and source: the wind's direction and
 * speed (so a storm can blow its own way without a profile per direction), and where the profile's directional haze
 * lies, as a point in the world (the client finds the bearing from the camera each frame) or a fixed bearing.
 * {@link #NONE} overrides nothing. Each {@code with…} returns a copy with one more override.
 *
 * @param windDirection which way the wind blows, as a vanilla yaw: 0 towards the south (+Z), 90 towards the west (−X)
 * @param windSpeed     blocks a second
 * @param towardX       with {@code towardZ}: the point the directional haze lies towards
 * @param hazeBearing   the bearing it lies in, as a vanilla yaw, if no point is given
 */
public record AtmosphereOptions(Optional<Float> windDirection, Optional<Float> windSpeed, Optional<Double> towardX, Optional<Double> towardZ,
                                Optional<Float> hazeBearing) {
    public static final AtmosphereOptions NONE = new AtmosphereOptions(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
            Optional.empty());

    private static final int WIND_DIRECTION = 1, WIND_SPEED = 2, TOWARD = 4, BEARING = 8;

    public static final StreamCodec<ByteBuf, AtmosphereOptions> STREAM_CODEC = StreamCodec.of(AtmosphereOptions::write, AtmosphereOptions::read);

    public AtmosphereOptions {
        if (towardX.isPresent() != towardZ.isPresent()) throw new IllegalArgumentException("a point needs both x and z");
        windSpeed = windSpeed.map(s -> Math.clamp(s, 0f, 30f));
    }

    /** Whether every value given is a finite number; {@link Atmosphere} sends nothing and the client ignores options that are not. */
    public boolean finite() {
        return windDirection.map(Float::isFinite).orElse(true) && windSpeed.map(Float::isFinite).orElse(true)
                && towardX.map(Double::isFinite).orElse(true) && towardZ.map(Double::isFinite).orElse(true)
                && hazeBearing.map(Float::isFinite).orElse(true);
    }

    /** The wind blows towards {@code yaw} (vanilla's: 0 south, 90 west). */
    public AtmosphereOptions withWindDirection(float yaw) {
        return new AtmosphereOptions(Optional.of(yaw), windSpeed, towardX, towardZ, hazeBearing);
    }

    /** At {@code blocksPerSecond} (0–30). */
    public AtmosphereOptions withWindSpeed(float blocksPerSecond) {
        return new AtmosphereOptions(windDirection, Optional.of(blocksPerSecond), towardX, towardZ, hazeBearing);
    }

    /** The directional haze lies towards this point (the eye of a storm, say), wherever the camera is. */
    public AtmosphereOptions withHazeToward(double x, double z) {
        return new AtmosphereOptions(windDirection, windSpeed, Optional.of(x), Optional.of(z), Optional.empty());
    }

    /** The directional haze lies in this bearing (a vanilla yaw), wherever the camera is. */
    public AtmosphereOptions withHazeBearing(float yaw) {
        return new AtmosphereOptions(windDirection, windSpeed, Optional.empty(), Optional.empty(), Optional.of(yaw));
    }

    private static void write(ByteBuf buf, AtmosphereOptions o) {
        int flags = (o.windDirection.isPresent() ? WIND_DIRECTION : 0) | (o.windSpeed.isPresent() ? WIND_SPEED : 0)
                | (o.towardX.isPresent() ? TOWARD : 0) | (o.hazeBearing.isPresent() ? BEARING : 0);
        buf.writeByte(flags);
        o.windDirection.ifPresent(buf::writeFloat);
        o.windSpeed.ifPresent(buf::writeFloat);
        if (o.towardX.isPresent()) {
            buf.writeDouble(o.towardX.get());
            buf.writeDouble(o.towardZ.orElseThrow());
        }
        o.hazeBearing.ifPresent(buf::writeFloat);
    }

    private static AtmosphereOptions read(ByteBuf buf) {
        int flags = buf.readByte();
        Optional<Float> direction = (flags & WIND_DIRECTION) != 0 ? Optional.of(buf.readFloat()) : Optional.empty();
        Optional<Float> speed = (flags & WIND_SPEED) != 0 ? Optional.of(buf.readFloat()) : Optional.empty();
        Optional<Double> x = Optional.empty(), z = Optional.empty();
        if ((flags & TOWARD) != 0) {
            x = Optional.of(buf.readDouble());
            z = Optional.of(buf.readDouble());
        }
        Optional<Float> bearing = (flags & BEARING) != 0 ? Optional.of(buf.readFloat()) : Optional.empty();
        return new AtmosphereOptions(direction, speed, x, z, bearing);
    }
}
