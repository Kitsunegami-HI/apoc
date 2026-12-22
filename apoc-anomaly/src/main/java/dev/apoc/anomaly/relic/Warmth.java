package dev.apoc.anomaly.relic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.lib.event.ClimateEvent;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** Keeps whom it works on warm: it is so many degrees warmer to them (lib's {@link ClimateEvent}), and they do not freeze in powder snow. */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public record Warmth(float celsius) implements RelicEffect {
    public static final MapCodec<Warmth> TYPE = Codec.floatRange(-100, 100).fieldOf("celsius").xmap(Warmth::new, Warmth::celsius);

    @Override
    public MapCodec<Warmth> codec() {
        return TYPE;
    }

    @Override
    public void second(LivingEntity who, Relics.Source source) {
        if (celsius > 0) who.setTicksFrozen(0);
    }

    @SubscribeEvent
    static void felt(ClimateEvent event) {
        Relics.on(event.entity(), Warmth.class).forEach(w -> event.add(ApocAnomaly.id("relic_warmth"), w.celsius()));
    }
}
