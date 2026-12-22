package dev.apoc.anomaly.field;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.lib.service.ArkQuery;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/**
 * The black cloud that is torn (黑云，不稳定): it lets go of whoever touches it somewhere at random ({@link Adrift}), each
 * somewhere else, then falls apart, and gathers again. Companions keep out of it: they would be lost.
 *
 * @param adrift where to
 */
public record TornCloud(Adrift adrift) implements Behaviour {
    public static final MapCodec<TornCloud> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
            Adrift.CODEC.forGetter(TornCloud::adrift)
    ).apply(i, TornCloud::new));

    @Override
    public MapCodec<TornCloud> codec() {
        return TYPE;
    }

    /** Nobody is brought aboard the ark by one, nor off it. */
    @Override
    public boolean within(AnomalyEntity self, ServerLevel level, List<Entity> inside) {
        return !ArkQuery.get().aboard(level);
    }

    @Override
    public void discharging(AnomalyEntity self, ServerLevel level, int tick) {
        if (ArkQuery.get().aboard(level)) return;
        for (Entity e : self.felt(0)) if (!Passage.carried(e)) adrift.send(level, e);
    }
}
