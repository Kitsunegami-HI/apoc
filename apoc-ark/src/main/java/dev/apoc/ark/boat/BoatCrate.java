package dev.apoc.ark.boat;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;

/** Both lockers come up together. Whoever takes the last thing can still put it back until everybody closes the lid. */
public final class BoatCrate extends Entity {
    private int looking;
    private double rise;
    private final SimpleContainer contents = new SimpleContainer(54) {
        @Override
        public boolean stillValid(Player player) {
            return !isRemoved() && player.level() == level() && player.distanceTo(BoatCrate.this) <= player.blockInteractionRange() + 1;
        }

        @Override
        public void startOpen(Player player) {
            looking++;
        }

        @Override
        public void stopOpen(Player player) {
            looking--;
        }
    };

    public BoatCrate(EntityType<?> type, Level level) {
        super(type, level);
        setInvulnerable(true);
    }

    static void release(CabinBoat boat, ServerLevel level) {
        if (boat.lockers.stream().allMatch(Fittings.Locker::isEmpty)) return;
        BoatCrate crate = new BoatCrate(Boats.CRATE.get(), level);
        int slot = 0;
        for (Fittings.Locker locker : boat.lockers) {
            for (int i = 0; i < locker.getContainerSize(); i++) crate.contents.setItem(slot++, locker.getItem(i).copy());
        }
        crate.setPos(boat.getX(), Waters.surface(level, boat.pose()).orElse(boat.getY()) - 0.35, boat.getZ());
        if (level.addFreshEntity(crate)) boat.lockers.forEach(Fittings.Locker::clearContent);
    }

    @Override
    public void tick() {
        if (level().isClientSide()) return;
        if (looking == 0 && contents.isEmpty()) {
            playSound(SoundEvents.WOOD_BREAK, 0.35f, 1.2f);
            discard();
            return;
        }
        BlockPos at = blockPosition();
        FluidState water = level().getFluidState(at);
        if (water.is(FluidTags.WATER)) {
            double surface = Waters.wet(level(), at.above()) ? at.getY() + 2 : at.getY() + water.getHeight(level(), at);
            double depth = surface - getY() - 0.35 + 0.035 * Math.sin(tickCount * 0.12);
            rise = Math.clamp(0.75 * rise + 0.1 * depth, -0.15, 0.15);
        } else rise = Math.max(-0.5, rise - 0.04);
        // Only the ground stops it, never the boat on her way down.
        rise = Entity.collideBoundingBox(this, new Vec3(0, rise, 0), getBoundingBox(), level(), List.of()).y;
        setPos(getX(), getY() + rise, getZ());
    }

    @Override
    public boolean isPickable() {
        return level().isClientSide();
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!level().isClientSide()) player.openMenu(new SimpleMenuProvider((id, inventory, who) -> ChestMenu.sixRows(id, inventory, contents), getDisplayName()));
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        ContainerHelper.loadAllItems(tag, contents.getItems(), registryAccess());
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        ContainerHelper.saveAllItems(tag, contents.getItems(), registryAccess());
    }
}
