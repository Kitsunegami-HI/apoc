package dev.apoc.anomaly.field;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.lib.tag.ApocTags;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;

/**
 * The death zone (死亡区): whoever walks in sets it off, and it draws all in it to its middle and crushes them. Dead
 * outright, never downed ({@code #apoc:beyond_rescue}), and thrown out: they lie beside it, where they can be got at. A
 * bolt sets it off as well as anybody does, and it is harmless while it is spent.
 *
 * @param grip   how hard it draws them in as it goes off, in blocks a tick at a block's distance
 * @param damage dealt to all in it at the end
 */
@EventBusSubscriber(modid = ApocAnomaly.MODID)
public record Crusher(float grip, float damage) implements Behaviour {
    public static final MapCodec<Crusher> TYPE = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.floatRange(0, 2).optionalFieldOf("grip", 0.35f).forGetter(Crusher::grip),
            Codec.floatRange(0, 1.0e6f).optionalFieldOf("damage", 10_000f).forGetter(Crusher::damage)
    ).apply(i, Crusher::new));
    public static final ResourceKey<DamageType> CRUSHED = ResourceKey.create(Registries.DAMAGE_TYPE, ApocAnomaly.id("crushed"));
    /** Beyond its edge by this it still has whoever it drew in, at the end. */
    private static final double HOLD = 0.75;

    /** Nor does a totem save from what is beyond rescue. */
    @SubscribeEvent
    static void totem(LivingUseTotemEvent event) {
        if (event.getSource().is(ApocTags.DamageTypes.BEYOND_RESCUE)) event.setCanceled(true);
    }

    @Override
    public MapCodec<Crusher> codec() {
        return TYPE;
    }

    @Override
    public boolean within(AnomalyEntity self, ServerLevel level, List<Entity> inside) {
        return true;
    }

    @Override
    public void discharging(AnomalyEntity self, ServerLevel level, int tick) {
        Map<UUID, Vec3> from = self.memory(HashMap::new);
        for (Entity e : self.felt(HOLD)) {
            from.putIfAbsent(e.getUUID(), e.position());
            if (e instanceof Player p && p.getAbilities().flying) continue;
            e.stopRiding();
            Vec3 in = self.middle().subtract(e.getBoundingBox().getCenter());
            e.setDeltaMovement(in.length() > 1 ? in.normalize().scale(grip) : in.scale(grip));
            e.resetFallDistance();
            e.hurtMarked = true;
        }
    }

    @Override
    public void over(AnomalyEntity self, ServerLevel level) {
        Map<UUID, Vec3> from = self.memory(HashMap::new);
        for (Entity e : self.felt(HOLD)) {
            // What was thrown in to try it is crushed too.
            if (!(e instanceof LivingEntity)) e.discard();
            if (!(e instanceof LivingEntity living) || living.isInvulnerable() || living instanceof Player p && p.getAbilities().invulnerable) continue;
            Vec3 came = from.getOrDefault(e.getUUID(), e.position());
            living.setDeltaMovement(Vec3.ZERO);
            Edge.of(level, self, living, came).ifPresent(at -> living.teleportTo(at.x, at.y, at.z));
            living.hurt(new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(CRUSHED), self), damage);
        }
    }
}
