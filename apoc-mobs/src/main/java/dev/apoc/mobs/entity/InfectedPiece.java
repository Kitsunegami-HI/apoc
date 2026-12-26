package dev.apoc.mobs.entity;

import dev.apoc.mobs.mixin.ClientLevelParts;
import dev.apoc.mobs.mixin.ServerLevelParts;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.entity.PartEntity;

/** A temporary hit box. Equipment, effects and explosion damage belong to its parent. */
abstract class InfectedPiece<T extends Monster> extends PartEntity<T> {
    InfectedPiece(T parent) {
        super(parent);
        refreshDimensions();
    }

    /** No eyes in it, but well over it: TaCZ takes a round that strikes anything within a quarter block of its eyes for one in the head. */
    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return EntityDimensions.fixed(0, 0).withEyeHeight(3);
    }

    /** Whether {@code level} finds {@code parts} among its entities from now on. Either side. */
    static void find(Level level, PartEntity<?>[] parts, boolean found) {
        Int2ObjectMap<PartEntity<?>> all = level instanceof ServerLevelParts server ? server.apoc_mobs$parts() : level instanceof ClientLevelParts client ? client.apoc_mobs$parts() : null;
        if (all == null) return;
        for (PartEntity<?> part : parts) {
            if (found) all.put(part.getId(), part);
            else all.remove(part.getId(), part);
        }
    }

    /** A blast finds the body once, not once for each piece of it. */
    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return true;
    }

    /** Looked for by what kind it is (a selector, a data pack's search), the infected is found, not the pieces of it. */
    @Override
    public EntityType<?> getType() {
        return EntityType.MARKER;
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }

    @Override
    public boolean is(Entity entity) {
        return this == entity || getParent() == entity;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
