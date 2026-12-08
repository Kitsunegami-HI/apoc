package dev.apoc.raid.surge;

import dev.apoc.lib.region.SurgePhase;
import dev.apoc.raid.ApocRaid;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Where the surge clock stands, sent to players as they join and as each phase begins, so their client can fade the
 * surge's fog and sky in and out on its own (nothing is sent per tick). Optional: a client without apoc-raid still joins
 * and just sees no fog.
 *
 * @param phase      the phase
 * @param elapsed    ticks of it gone when this was sent
 * @param length     ticks it lasts in all
 * @param dimensions the dimensions the surge reaches (those cut into regions)
 */
public record SurgeSync(SurgePhase phase, long elapsed, long length, List<ResourceLocation> dimensions) implements CustomPacketPayload {
    public static final Type<SurgeSync> TYPE = new Type<>(ApocRaid.id("surge"));
    public static final StreamCodec<ByteBuf, SurgeSync> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.idMapper(i -> SurgePhase.values()[i], SurgePhase::ordinal), SurgeSync::phase,
            ByteBufCodecs.VAR_LONG, SurgeSync::elapsed,
            ByteBufCodecs.VAR_LONG, SurgeSync::length,
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), SurgeSync::dimensions,
            SurgeSync::new);

    /** The fog and sky take this long to clear as the aftermath begins (or all of it, if it is shorter). */
    public static final long CLEAR_TICKS = 3 * 1200;

    @Override
    public Type<SurgeSync> type() {
        return TYPE;
    }

    /**
     * How thick the surge's fog and sky are, 0-1, {@code ticks} after this was sent: they thicken over the whole warning,
     * stay through the waves and the ebb, and clear over the start of the aftermath. Slow on purpose: nothing flickers.
     */
    public float intensity(double ticks) {
        double at = elapsed + Math.max(0, ticks);
        return switch (phase) {
            case CALM -> 0;
            case WARNING -> (float) smooth(at / Math.max(1, length));
            case WAVE, EBB -> 1;
            case AFTERMATH -> (float) (1 - smooth(at / Math.max(1, Math.min(length, CLEAR_TICKS))));
        };
    }

    private static double smooth(double t) {
        double x = Mth.clamp(t, 0, 1);
        return x * x * (3 - 2 * x);
    }
}
