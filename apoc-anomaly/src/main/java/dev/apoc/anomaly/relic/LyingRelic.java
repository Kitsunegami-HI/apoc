package dev.apoc.anomaly.relic;

import dev.apoc.anomaly.marker.RelicMarkerBlockEntity;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A relic where its building has it, before anybody takes it: an item that hangs in the air, does not go bad and cannot be
 * destroyed. Its marker's ({@link RelicMarkerBlockEntity}): not saved, it comes again with it. Taken, it is an item as any.
 */
public final class LyingRelic extends ItemEntity {
    private @Nullable RelicMarkerBlockEntity marker;

    public LyingRelic(EntityType<? extends LyingRelic> type, Level level) {
        super(type, level);
        setNoGravity(true);
        setUnlimitedLifetime();
    }

    public static LyingRelic of(ServerLevel level, Vec3 at, ItemStack stack, RelicMarkerBlockEntity marker) {
        LyingRelic one = new LyingRelic(RelicItems.LYING.get(), level);
        one.setPos(at);
        one.setItem(stack);
        one.marker = marker;
        return one;
    }

    /** It goes, not taken by anyone. */
    public void leave() {
        marker = null;
        discard();
    }

    @Override
    public void tick() {
        baseTick();
        Relics.here(this);
        if (!level().isClientSide && (getItem().isEmpty() || marker == null || marker.isRemoved())) leave();
    }

    /** Its age stands still, as it does not go bad, but a client turns it by this. */
    @Override
    public int getAge() {
        return level().isClientSide ? tickCount : super.getAge();
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide && reason.shouldDestroy() && marker != null && !marker.isRemoved()) marker.taken();
        super.remove(reason);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
