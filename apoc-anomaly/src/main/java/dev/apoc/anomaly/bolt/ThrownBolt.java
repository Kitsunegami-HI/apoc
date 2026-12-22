package dev.apoc.anomaly.bolt;

import dev.apoc.anomaly.ApocAnomaly;
import dev.apoc.anomaly.relic.RelicItems;
import dev.apoc.lib.event.NoiseEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/** A bolt in the air. It hurts nobody; where it comes down it lies, an item, and is heard a little way off. */
public class ThrownBolt extends ThrowableItemProjectile {
    private static final float HEARD = 8;

    public ThrownBolt(EntityType<? extends ThrownBolt> type, Level level) {
        super(type, level);
    }

    public ThrownBolt(Level level, LivingEntity thrower) {
        super(RelicItems.THROWN_BOLT.get(), thrower, level);
    }

    @Override
    protected Item getDefaultItem() {
        return RelicItems.BOLT.get();
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (!(level() instanceof ServerLevel server)) return;
        setPos(hit.getLocation().subtract(getDeltaMovement().normalize().scale(0.1)));
        server.playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.6f, 1.6f);
        NoiseEvent.post(server, position(), HEARD, ApocAnomaly.id("bolt"), getOwner());
        spawnAtLocation(getItem());
        discard();
    }
}
