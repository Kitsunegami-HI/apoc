package dev.apoc.anomaly.relic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import dev.apoc.anomaly.ApocAnomaly;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.level.ExplosionKnockbackEvent;

/**
 * Whatever pushes whom it works on (a blow, a blast) pushes them so many times as hard: whoever weighs little is
 * thrown far.
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public record Tossed(float by) implements RelicEffect {
    public static final MapCodec<Tossed> TYPE = Codec.floatRange(0, 10).fieldOf("by").xmap(Tossed::new, Tossed::by);

    @Override
    public MapCodec<Tossed> codec() {
        return TYPE;
    }

    @SubscribeEvent
    static void struck(LivingKnockBackEvent event) {
        for (Tossed t : Relics.on(event.getEntity(), Tossed.class)) event.setStrength(event.getStrength() * t.by());
    }

    @SubscribeEvent
    static void blast(ExplosionKnockbackEvent event) {
        if (!(event.getAffectedEntity() instanceof LivingEntity who)) return;
        for (Tossed t : Relics.on(who, Tossed.class)) event.setKnockbackVelocity(event.getKnockbackVelocity().scale(t.by()));
    }
}
