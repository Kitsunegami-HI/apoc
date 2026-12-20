package dev.apoc.gear.ground;

import dev.apoc.gear.ApocGear;
import dev.apoc.gear.Carrier;
import dev.apoc.gear.CarrierInventory;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearConfig;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.event.PlayerActionEvent;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.ItemHandlerHelper;

/**
 * A backpack resting on the ground as a full 3D model (whether full or empty).
 *
 * <p>Normal right-click opens its live {@link GroundBackpackMenu} for looting or organizing; Shift+right-click equips
 * it onto an empty {@link GearSlot#BACKPACK} slot, stows an empty pack into the player's inventory/worn backpack when
 * already wearing one, or refuses pickup if the player already wears a backpack and this pack still holds items.
 *
 * <p>It is gone, with whatever is in it, once it has lain {@link GearConfig#backpackTicks} (time counted as a dropped
 * item's is, only while it is loaded). Clients are sent the backpack without what is in it: that only goes to whoever
 * opens it, through the menu.
 */
public final class GroundBackpackEntity extends Entity {
    public static final ResourceLocation OPEN_ACTION = ApocGear.id("open_ground_backpack");
    public static final ResourceLocation PICKUP_ACTION = ApocGear.id("pickup_backpack");
    private static final String TAG_BACKPACK = "Backpack";
    private static final String TAG_AGE = "Age";

    /** The backpack as clients see it: without what is in it. */
    private static final EntityDataAccessor<ItemStack> DATA_STACK =
            SynchedEntityData.defineId(GroundBackpackEntity.class, EntityDataSerializers.ITEM_STACK);
    /** Whether anything is in it, for clients. */
    private static final EntityDataAccessor<Boolean> DATA_FULL =
            SynchedEntityData.defineId(GroundBackpackEntity.class, EntityDataSerializers.BOOLEAN);

    private ItemStack liveStack = ApocGear.DAYPACK.toStack();
    /** Ticks it has lain, loaded. */
    private int age;
    @Nullable
    private CarrierInventory inventory;
    /** The item entity it was made from, until it joins the level ({@link GroundBackpacks}); not saved. */
    @Nullable
    private ItemEntity from;

    public GroundBackpackEntity(EntityType<? extends GroundBackpackEntity> type, Level level) {
        super(type, level);
        blocksBuilding = false;
    }

    void madeFrom(ItemEntity item) {
        from = item;
    }

    /**
     * Whether the item entity it was made from was made a fake one after that ({@link ItemEntity#makeFakeItem}, gone the
     * next tick): {@code /give} drops a copy of what it gave only to be seen, the given one is in the inventory. Asked once.
     */
    boolean onlyShown() {
        ItemEntity item = from;
        from = null;
        return item != null && item.getAge() >= item.lifespan - 1;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_STACK, ApocGear.DAYPACK.toStack());
        builder.define(DATA_FULL, false);
    }

    /** The backpack item stack represented by this ground entity; on clients without what is in it. */
    public ItemStack getBackpack() {
        return level().isClientSide ? entityData.get(DATA_STACK) : liveStack;
    }

    /** Whether anything is in it (clients are told). */
    public boolean holdsThings() {
        return level().isClientSide ? entityData.get(DATA_FULL) : Carrier.full(liveStack);
    }

    /** Sets the backpack stack on the server and syncs it to tracking clients. */
    public void setBackpack(ItemStack stack) {
        ItemStack copy = Carrier.is(stack, Carrier.Kind.BACKPACK) ? stack.copyWithCount(1) : ApocGear.DAYPACK.toStack();
        liveStack = copy;
        inventory = null;
        ItemStack shown = liveStack.copy();
        shown.remove(DataComponents.CONTAINER);
        entityData.set(DATA_STACK, shown);
        entityData.set(DATA_FULL, Carrier.full(liveStack));
    }

    /** Ticks it has lain on the ground, loaded. */
    public int age() {
        return age;
    }

    /** For GameTests, which do not wait half an hour. */
    public void setAge(int ticks) {
        age = ticks;
    }

    /** How many storage slots this backpack has. */
    public int slots() {
        Carrier carrier = Carrier.of(getBackpack());
        return carrier == null ? 9 : carrier.slots();
    }

    /** Live server-side inventory backed by {@link #liveStack}; clients are told only whether anything is in it. */
    public CarrierInventory inventory() {
        if (inventory == null || inventory.carrier() != liveStack) {
            inventory = new CarrierInventory(liveStack, this::syncStack);
        }
        return inventory;
    }

    public void flush() {
        if (inventory != null && inventory.carrier() == liveStack) inventory.flush();
    }

    private void syncStack() {
        if (!level().isClientSide) entityData.set(DATA_FULL, Carrier.full(liveStack));
    }

    @Override
    public Component getDisplayName() {
        return getBackpack().getHoverName();
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (!level().isClientSide) discard();
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && ++age >= GearConfig.backpackTicks()) {
            discard();
            return;
        }
        // As a dropped item lies: once still on the ground, looked at again only every fourth tick, so it falls once its
        // ground goes.
        boolean still = onGround() && !isInWater() && getDeltaMovement().horizontalDistanceSqr() <= 1.0E-5;
        if (!still || (tickCount + getId()) % 4 == 0) {
            if (!isNoGravity()) {
                Vec3 vel = getDeltaMovement();
                if (isInWater()) {
                    setDeltaMovement(vel.x * 0.85, Math.min(vel.y + 0.015, 0.04), vel.z * 0.85);
                } else {
                    setDeltaMovement(vel.add(0.0, -0.04, 0.0));
                }
            }
            move(MoverType.SELF, getDeltaMovement());
            Vec3 after = getDeltaMovement();
            if (onGround()) {
                double damp = 0.55;
                double vx = Math.abs(after.x * damp) < 0.002 ? 0.0 : after.x * damp;
                double vz = Math.abs(after.z * damp) < 0.002 ? 0.0 : after.z * damp;
                setDeltaMovement(vx, 0.0, vz);
            } else {
                setDeltaMovement(after.scale(0.98));
            }
        }
        checkBelowWorld();
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (isRemoved() || !player.isAlive() || player.isSpectator()) return InteractionResult.PASS;
        if (player.isShiftKeyDown()) {
            return tryPickUp(player);
        }
        if (!PlayerActionEvent.allowed(player, OPEN_ACTION)) return InteractionResult.FAIL;
        if (player instanceof ServerPlayer serverPlayer) {
            flush();
            GroundBackpackMenu.open(serverPlayer, this);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    private InteractionResult tryPickUp(Player player) {
        if (!PlayerActionEvent.allowed(player, PICKUP_ACTION)) return InteractionResult.FAIL;
        Gear gear = Gear.of(player);
        boolean wearingPack = !gear.get(GearSlot.BACKPACK).isEmpty();
        if (wearingPack && holdsThings()) {
            if (player instanceof ServerPlayer serverPlayer) {
                serverPlayer.displayClientMessage(Component.translatable("apoc_gear.backpack.slot_occupied"), true);
            }
            return InteractionResult.FAIL;
        }
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer serverPlayer)) return InteractionResult.FAIL;

        // Refuse pickup while any player currently has this ground backpack open to prevent item duplication.
        for (Player viewer : level().players()) {
            if (viewer.containerMenu instanceof GroundBackpackMenu gm && gm.target() == this) {
                return InteractionResult.FAIL;
            }
        }

        flush();
        if (!wearingPack) {
            serverPlayer.take(this, 1);
            gear.set(GearSlot.BACKPACK, liveStack.copy());
            level().playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                    SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1.0F, 1.0F);
            discard();
            return InteractionResult.CONSUME;
        }

        // Already wearing a backpack and this ground pack is empty: stow into inventory or worn backpack without dropping.
        ItemStack toStow = liveStack.copy();
        boolean stowed = serverPlayer.getInventory().add(toStow);
        if (!stowed) {
            CarrierInventory wornPack = gear.carrier(Carrier.Kind.BACKPACK);
            if (wornPack != null && ItemHandlerHelper.insertItemStacked(wornPack, toStow.copy(), true).isEmpty()) {
                ItemHandlerHelper.insertItemStacked(wornPack, toStow, false);
                stowed = true;
            }
        }
        if (!stowed) {
            serverPlayer.displayClientMessage(Component.translatable("apoc_gear.backpack.no_space"), true);
            return InteractionResult.FAIL;
        }
        serverPlayer.take(this, 1);
        level().playSound(null, serverPlayer.getX(), serverPlayer.getY(), serverPlayer.getZ(),
                SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 1.2F);
        discard();
        return InteractionResult.CONSUME;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        age = tag.getInt(TAG_AGE);
        if (tag.contains(TAG_BACKPACK)) {
            ItemStack loaded = ItemStack.parseOptional(registryAccess(), tag.getCompound(TAG_BACKPACK));
            if (Carrier.is(loaded, Carrier.Kind.BACKPACK)) {
                setBackpack(loaded);
                return;
            }
        }
        setBackpack(ApocGear.DAYPACK.toStack());
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        flush();
        tag.putInt(TAG_AGE, age);
        if (!liveStack.isEmpty()) {
            tag.put(TAG_BACKPACK, liveStack.save(registryAccess()));
        }
    }
}
