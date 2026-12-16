package dev.apoc.companion;

import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.service.ApocServices;
import dev.apoc.lib.service.MedicalApi;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;

/**
 * The companion, for now standing where she was put: she looks at players near her and about her, and nothing else.
 * A player using her (not sneaking) opens her equipment screen, and she waves. She wears what a player wears in the same
 * slots: vanilla's armour and hands, and apoc-gear's eyes, face, rig and backpack (its attachment, on her as on a
 * player). Which clothes she has on under it all, her outfit, is a setting of hers.
 */
public class CompanionEntity extends PathfinderMob {
    /** What her client side plays when she greets someone. */
    public static final byte GREET = 101;

    private static final EntityDataAccessor<Integer> OUTFIT = SynchedEntityData.defineId(CompanionEntity.class, EntityDataSerializers.INT);

    public CompanionEntity(EntityType<? extends CompanionEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        for (EquipmentSlot slot : EquipmentSlot.values()) setDropChance(slot, 0);
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.FOLLOW_RANGE, 16);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OUTFIT, Outfit.FIELD.ordinal());
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(2, new RandomLookAroundGoal(this));
    }

    public Outfit outfit() {
        return Outfit.byOrdinal(entityData.get(OUTFIT));
    }

    public void setOutfit(Outfit outfit) {
        entityData.set(OUTFIT, outfit.ordinal());
    }

    /** Whether apoc-medical has her down (never, without it). */
    public boolean downed() {
        return ApocServices.get(MedicalApi.KEY).isDowned(this);
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (player.isSecondaryUseActive() || downed()) return super.mobInteract(player, hand);
        if (player instanceof ServerPlayer server) {
            server.openMenu(new SimpleMenuProvider((id, inventory, p) -> new CompanionMenu(id, inventory, this), getDisplayName()),
                    buf -> buf.writeVarInt(getId()));
            level().broadcastEntityEvent(this, GREET);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    /**
     * Everything she wears and holds drops with her, apoc-gear's slots too: what players gave her, so whatever the mob
     * loot rule (as an allay's held item, which drops here too). Mob's own drop of equipment by chance is set to never,
     * so nothing drops twice; what may not drop (curse of vanishing) goes.
     */
    @Override
    protected void dropEquipment() {
        super.dropEquipment();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            setItemSlot(slot, ItemStack.EMPTY);
            if (!EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) spawnAtLocation(stack);
        }
        Gear gear = Gear.of(this);
        gear.flush();
        for (GearSlot slot : GearSlot.values()) {
            ItemStack stack = gear.take(slot);
            if (!stack.isEmpty()) spawnAtLocation(stack);
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("outfit", outfit().serialName());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setOutfit(Outfit.byName(tag.getString("outfit")));
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == GREET) greeted = tickCount;
        else super.handleEntityEvent(id);
    }

    /** When she last greeted someone (her client side's tick count), or a long time ago. */
    public int greeted = Integer.MIN_VALUE / 2;
}
