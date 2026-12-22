package dev.apoc.anomaly.relic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Heals whom it works on, and feeds on them for it, hurt or not. Healed by the game's own means rather than an effect
 * kept on them: apoc-medical spreads that over the parts, and nothing of it outlasts being near.
 *
 * @param health     points of health a second
 * @param exhaustion a second, as the game counts it: 4 are a point of food
 */
public record Mend(float health, float exhaustion) implements RelicEffect {
    public static final MapCodec<Mend> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.floatRange(0, 100).fieldOf("health").forGetter(Mend::health),
            Codec.floatRange(0, 40).optionalFieldOf("exhaustion", 0f).forGetter(Mend::exhaustion)
    ).apply(i, Mend::new));

    @Override
    public MapCodec<Mend> codec() {
        return TYPE;
    }

    @Override
    public void second(LivingEntity who, Relics.Source source) {
        who.heal(health);
        if (who instanceof Player p) p.causeFoodExhaustion(exhaustion);
    }
}
