package dev.apoc.mystery;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** A figure in the play. One appearance is chosen by the server for all observers. */
public final class Actor extends Entity {
    private static final EntityDataAccessor<Integer> ROLE = SynchedEntityData.defineId(Actor.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FACE = SynchedEntityData.defineId(Actor.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<UUID>> MODEL = SynchedEntityData.defineId(Actor.class, EntityDataSerializers.OPTIONAL_UUID);

    public Actor(EntityType<? extends Actor> type, Level level) {
        super(type, level);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(ROLE, 0).define(FACE, 0).define(MODEL, Optional.empty());
    }

    public int role() { return entityData.get(ROLE); }
    public int face() { return entityData.get(FACE); }
    public Optional<UUID> model() { return entityData.get(MODEL); }

    public void mask(int face, UUID model) {
        entityData.set(MODEL, face == 2 ? Optional.of(model) : Optional.empty());
        entityData.set(FACE, face);
    }

    @Override public boolean isPickable() { return true; }

    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer p && hand == InteractionHand.MAIN_HAND) {
            if (role() == 2 && Night.report(p, this)) return InteractionResult.SUCCESS;
            if (face() == 0) Guide.talk(p, role());
            p.sendSystemMessage(Component.translatable("apoc_mystery.talk." + (face() == 0 ? role() : 3)));
            if (role() == 2) p.sendSystemMessage(Component.translatable("apoc_mystery.prompt"));
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(ROLE, Math.clamp(tag.getInt("Role"), 0, 2));
        entityData.set(FACE, Math.clamp(tag.getInt("Face"), 0, 2));
        entityData.set(MODEL, face() == 2 && tag.hasUUID("Model") ? Optional.of(tag.getUUID("Model")) : Optional.empty());
    }

    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Role", role());
        tag.putInt("Face", face());
        model().ifPresent(uuid -> tag.putUUID("Model", uuid));
    }
}
