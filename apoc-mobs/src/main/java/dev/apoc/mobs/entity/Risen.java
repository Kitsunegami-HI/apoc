package dev.apoc.mobs.entity;

import dev.apoc.lib.attach.SpawnOrigin;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * What gets up of a player the infection killed (design decision 57): a shambler with their face, in their armour, with
 * what they held in its hands, and all the rest they had on it too. Killed, it leaves the lot. It never goes by itself.
 *
 * <p>Whoever dies of {@link #TURNS} gets up: a player so, anyone else as a common shambler.
 */
public class Risen extends Infected {
    /** Deaths that turn: apoc-medical's infection. */
    public static final TagKey<DamageType> TURNS = TagKey.create(Registries.DAMAGE_TYPE, ApocMobs.id("turns"));
    private static final EntityDataAccessor<Optional<UUID>> OWNER = SynchedEntityData.defineId(Risen.class, EntityDataSerializers.OPTIONAL_UUID);

    /** What it has on it besides what it wears and holds. */
    private final List<ItemStack> carried = new ArrayList<>();

    public Risen(EntityType<? extends Risen> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER, Optional.empty());
    }

    /** Whose body it was. */
    public Optional<UUID> owner() {
        return entityData.get(OWNER);
    }

    /** The body of {@code player}, where they fell, with nothing on it yet. */
    static Risen of(ServerPlayer player) {
        Risen risen = new Risen(InfectedTypes.RISEN.get(), player.level());
        risen.moveTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0);
        risen.setYBodyRot(player.yBodyRot);
        risen.setYHeadRot(player.yHeadRot);
        risen.entityData.set(OWNER, Optional.of(player.getUUID()));
        risen.setCustomName(Component.literal(player.getGameProfile().getName()));
        SpawnOrigin.mark(risen, SpawnOrigin.of(SpawnOrigin.Kind.CONVERTED, ApocMobs.id("risen"), player.getUUID()));
        return risen;
    }

    /** Takes all that {@code inventory} holds: wears what was worn, holds what was held. */
    void take(Inventory inventory) {
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.removeItemNoUpdate(i);
            if (stack.isEmpty() || EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) continue;
            EquipmentSlot slot = slot(inventory, i);
            if (slot == null) carried.add(stack);
            else setItemSlot(slot, stack);
        }
    }

    private static EquipmentSlot slot(Inventory inventory, int i) {
        if (i == inventory.selected) return EquipmentSlot.MAINHAND;
        if (i == Inventory.SLOT_OFFHAND) return EquipmentSlot.OFFHAND;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && i == slot.getIndex(Inventory.INVENTORY_SIZE)) return slot;
        }
        return null;
    }

    /** All its things, whole; vanilla's own chances to drop what a mob wears do not come into it. */
    @Override
    protected void dropEquipment() {
        super.dropEquipment();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            spawnAtLocation(getItemBySlot(slot));
            setItemSlot(slot, ItemStack.EMPTY);
        }
        carried.forEach(this::spawnAtLocation);
        carried.clear();
    }

    @Override
    protected float getEquipmentDropChance(EquipmentSlot slot) {
        return 0;
    }

    @Override
    protected boolean shouldDespawnInPeaceful() {
        return false;
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        swing(InteractionHand.MAIN_HAND);
        return super.doHurtTarget(target);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        owner().ifPresent(id -> tag.putUUID("Owner", id));
        ListTag list = new ListTag();
        for (ItemStack stack : carried) list.add(stack.save(registryAccess()));
        tag.put("Carried", list);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(OWNER, tag.hasUUID("Owner") ? Optional.of(tag.getUUID("Owner")) : Optional.empty());
        carried.clear();
        for (Tag t : tag.getList("Carried", Tag.TAG_COMPOUND)) ItemStack.parse(registryAccess(), t).ifPresent(carried::add);
    }

    /** Getting up, as the death happens. */
    @EventBusSubscriber(modid = ApocMobs.MODID)
    public static final class Rising {
        /** Players who got up in this tick, waiting for the same deaths' other drops. */
        private static final Map<UUID, Risen> NOW = new HashMap<>();

        private Rising() {}

        /** Before apoc-raid makes a corpse of what the dead have on them (lowest priority): it finds nothing. */
        @SubscribeEvent(priority = EventPriority.LOW)
        static void died(LivingDeathEvent event) {
            LivingEntity dead = event.getEntity();
            if (!(dead.level() instanceof ServerLevel level) || !event.getSource().is(TURNS) || dead.getType().is(ApocTags.Entities.INFECTED)) return;
            if (!(dead instanceof ServerPlayer player)) {
                InfectedTypes.SHAMBLER.get().spawn(level, e -> e.moveTo(dead.getX(), dead.getY(), dead.getZ(), dead.getYRot(), 0),
                        dead.blockPosition(), MobSpawnType.EVENT, false, false);
                return;
            }
            if (player.isSpectator()) return;
            Risen risen = of(player);
            if (!level.addFreshEntity(risen) || level.getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) return;
            risen.take(player.getInventory());
            NOW.put(player.getUUID(), risen);
        }

        /** What other mods have the dead drop, from slots of their own. */
        @SubscribeEvent(priority = EventPriority.LOW)
        static void drops(LivingDropsEvent event) {
            Risen risen = NOW.get(event.getEntity().getUUID());
            if (risen == null) return;
            for (Iterator<ItemEntity> it = event.getDrops().iterator(); it.hasNext(); ) {
                risen.carried.add(it.next().getItem().copy());
                it.remove();
            }
        }

        @SubscribeEvent
        static void tick(ServerTickEvent.Post event) {
            NOW.clear();
        }
    }
}
