package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.NoiseEvent;
import dev.apoc.lib.service.MedicalApi;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Block entity for {@link BearTrapBlock}: snaps onto legs, deals leg fracture/bleed, and pins victim for 3 seconds. */
public class BearTrapBlockEntity extends BlockEntity {
    public static final int PIN_DURATION_TICKS = 60;
    private static final ResourceLocation FRACTURE = ResourceLocation.fromNamespaceAndPath("apoc_medical", "fracture");
    private static final ResourceLocation HEAVY_BLEED = ResourceLocation.fromNamespaceAndPath("apoc_medical", "heavy_bleed");

    private @Nullable UUID trappedEntity;
    private int pinTicks;

    public BearTrapBlockEntity(BlockPos pos, BlockState state) {
        super(Ordnance.BEAR_TRAP_BE.get(), pos, state);
    }

    public int pinTicks() {
        return pinTicks;
    }

    public void release() {
        trappedEntity = null;
        pinTicks = 0;
        setChanged();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BearTrapBlockEntity be) {
        if (!(level instanceof ServerLevel serverLevel)) return;

        if (!state.getValue(BearTrapBlock.ARMED)) {
            if (be.pinTicks > 0 && be.trappedEntity != null) {
                be.pinTicks--;
                Entity victim = serverLevel.getEntity(be.trappedEntity);
                if (victim instanceof LivingEntity living && living.isAlive() && !living.isSpectator()) {
                    double cx = pos.getX() + 0.5;
                    double cz = pos.getZ() + 0.5;
                    // Taken elsewhere meanwhile: let go of, not pulled back.
                    if (Math.hypot(living.getX() - cx, living.getZ() - cz) > 3.0) {
                        be.release();
                        return;
                    }
                    living.setDeltaMovement(0.0, Math.min(0.0, living.getDeltaMovement().y), 0.0);
                    if (Math.hypot(living.getX() - cx, living.getZ() - cz) > 0.15) {
                        living.teleportTo(cx, living.getY(), cz);
                    }
                    living.hurtMarked = true;
                } else {
                    be.release();
                }
                if (be.pinTicks <= 0) be.release();
                be.setChanged();
            }
            return;
        }

        AABB jaw = new AABB(
                pos.getX() + 0.2, pos.getY(), pos.getZ() + 0.2,
                pos.getX() + 0.8, pos.getY() + 0.35, pos.getZ() + 0.8);
        for (LivingEntity victim : serverLevel.getEntitiesOfClass(LivingEntity.class, jaw,
                e -> e.isAlive() && !e.isSpectator())) {
            serverLevel.setBlock(pos, state.setValue(BearTrapBlock.ARMED, false), Block.UPDATE_ALL);
            serverLevel.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.9F, 1.65F);
            serverLevel.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.85F);
            NoiseEvent.post(serverLevel, Vec3.atCenterOf(pos), 28.0F, ApocGear.id("bear_trap"), victim);

            victim.hurt(OrdnanceDamage.hazard(serverLevel, OrdnanceDamage.BEAR_TRAP, null), 14.0F);
            MedicalApi.get().injure(victim, FRACTURE, 0.9F,
                    new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 4));
            MedicalApi.get().injure(victim, HEAVY_BLEED, 0.75F, null);

            be.trappedEntity = victim.getUUID();
            be.pinTicks = PIN_DURATION_TICKS;
            be.setChanged();
            return;
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (trappedEntity != null) tag.putUUID("TrappedEntity", trappedEntity);
        tag.putInt("PinTicks", pinTicks);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        trappedEntity = tag.hasUUID("TrappedEntity") ? tag.getUUID("TrappedEntity") : null;
        pinTicks = Math.max(0, tag.getInt("PinTicks"));
    }
}
