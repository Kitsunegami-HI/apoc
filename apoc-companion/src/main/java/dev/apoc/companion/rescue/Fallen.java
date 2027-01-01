package dev.apoc.companion.rescue;

import dev.apoc.companion.ApocCompanion;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.CompanionMenu;
import dev.apoc.companion.recruit.Hires;
import dev.apoc.companion.reserve.Contract;
import dev.apoc.gear.Gear;
import dev.apoc.gear.GearSlot;
import dev.apoc.lib.event.PlayerActionEvent;
import dev.apoc.lib.service.CorpseQuery;
import dev.apoc.lib.service.MedicalApi;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;

/**
 * A distinct non-recruitable entity using the same rig. It has no owner in the squad system, medical body,
 * care plan or recall snapshot. The claim is only for access to the equipment and corpse.
 */
public final class Fallen extends CompanionEntity {
    private UUID claimant;
    private BlockPos region;
    private long epoch;
    private boolean settled;
    /** What she had been taken on as, and her last sortie; null for one with no contract. */
    private @Nullable Contract contract;

    public Fallen(EntityType<? extends CompanionEntity> type, Level level) {
        super(type, level);
        inert();
    }

    private void inert() {
        setNoAi(true);
        setSilent(true);
        setInvulnerable(true);
        setCanPickUpLoot(false);
        setOwnerUUID(null);
        setCandidate(false);
        setKeepsShop(false);
        if (!level().isClientSide()) forceFace(dev.apoc.companion.face.Face.OUT);
    }

    public static boolean leave(CompanionEntity her, UUID owner) {
        if (!(her.level() instanceof ServerLevel level) || her instanceof Fallen) return false;
        if (!(ApocCompanion.FALLEN.get().create(level) instanceof Fallen body)) return false;
        body.claimant = owner;
        body.contract = Hires.of(level.getServer()).contract(her.getUUID());
        body.moveTo(her.getX(), her.getY(), her.getZ(), her.getYRot(), 0);
        body.setYBodyRot(her.yBodyRot);
        body.setCharacter(her.character());
        body.setOutfit(her.outfit());
        body.setCustomName(Component.translatable("apoc_companion.reserve.fallen", her.getName()));
        body.mark();
        // Do not consume the original equipment if a spawn was denied.
        Gear source = Gear.of(her);
        source.flush();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack item = her.getItemBySlot(slot);
            if (!item.isEmpty() && !item.is(ApocCompanion.SHOP_LINING.get())
                    && !EnchantmentHelper.has(item, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP))
                body.setItemSlot(slot, item.copy());
        }
        for (GearSlot slot : GearSlot.values()) Gear.of(body).set(slot, source.get(slot).copy());
        if (!level.addFreshEntity(body)) return false;
        for (EquipmentSlot slot : EquipmentSlot.values()) her.setItemSlot(slot, ItemStack.EMPTY);
        for (GearSlot slot : GearSlot.values()) source.take(slot);
        return true;
    }

    private long epoch(BlockPos at) {
        return Rescues.epoch(getServer(), GlobalPos.of(level().dimension(), at));
    }

    private void mark() {
        region = blockPosition().immutable();
        epoch = epoch(region);
    }

    public @Nullable Contract contract() {
        return contract;
    }

    public boolean accessibleBy(Player player) {
        return !settled && (level().isClientSide() || player.getUUID().equals(claimant)) && (!isPassenger() || getVehicle() == player);
    }

    public boolean expired() {
        if (settled || isRemoved()) return true;
        if (region == null || level().isClientSide() || epoch(region) == epoch) return false;
        if (claimant == null) return false;
        settle();
        var items = Rescues.takeAll(this);
        if (!items.isEmpty() && CorpseQuery.get().leave(this, claimant, items).isEmpty()) {
            for (var item : items) spawnAtLocation(item);
        }
        discard();
        return true;
    }

    void settle() {
        settled = true;
        if (isPassenger()) stopRiding();
        if (getServer() != null) {
            for (var player : getServer().getPlayerList().getPlayers()) {
                if (player.containerMenu instanceof CompanionMenu menu && menu.companion() == this) player.closeContainer();
            }
        }
    }

    @Override public void tick() {
        super.tick();
        if (level().isClientSide() || isRemoved() || settled) return;
        if (tickCount == 1 || tickCount % 10 == 0) {
            if (expired()) return;
            if (!isPassenger() && !blockPosition().equals(region)) mark();
        }
        if (getVehicle() instanceof ServerPlayer carrier) {
            if (!accessibleBy(carrier) || !carrier.isAlive() || carrier.isSpectator() || MedicalApi.get().isDowned(carrier)) stopRiding();
            else if (dev.apoc.lib.service.ArkQuery.get().aboard(level())) Recovery.deliver(carrier, this);
        }
    }

    public boolean lift(ServerPlayer player) {
        if (expired() || !accessibleBy(player) || !player.isAlive() || player.isSpectator() || isPassenger()
                || player.level() != level() || player.distanceToSqr(this) > 16 || !player.hasLineOfSight(this)
                || player.isVehicle() || player.isPassenger() || !player.getMainHandItem().isEmpty()
                || MedicalApi.get().isDowned(player) || MedicalApi.get().isOut(player)
                || !PlayerActionEvent.allowed(player, ApocCompanion.id("recover_body"))) return false;
        if (player.containerMenu instanceof CompanionMenu menu && menu.companion() == this) player.closeContainer();
        if (!startRiding(player, true)) return false;
        player.displayClientMessage(Component.translatable("apoc_companion.reserve.lift"), true);
        return true;
    }

    public void lower(ServerPlayer player) {
        if (getVehicle() != player) return;
        stopRiding();
        setPos(player.getX(), player.getY(), player.getZ());
        if (!expired()) mark();
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !accessibleBy(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer p && !expired()) {
            if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) lift(p);
            else Recovery.open(p, this);
        }
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    @Override public boolean limp() { return true; }
    @Override public boolean canBeSeenAsEnemy() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean hurt(DamageSource source, float amount) { return false; }
    @Override public boolean canBeLeashed() { return false; }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (claimant != null) tag.putUUID("claim", claimant);
        if (region != null) tag.putLong("ground", region.asLong());
        tag.putLong("epoch", epoch);
        if (contract != null) tag.put("contract", contract.save());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        claimant = tag.hasUUID("claim") ? tag.getUUID("claim") : null;
        region = tag.contains("ground") ? BlockPos.of(tag.getLong("ground")) : null;
        epoch = tag.getLong("epoch");
        contract = tag.contains("contract") ? Contract.load(tag.getCompound("contract")).orElse(null) : null;
        inert();
    }
}
