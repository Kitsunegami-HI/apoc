package dev.apoc.trade.commission;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.point.TradeIcon;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * What floats at a spot where somebody has something to do ({@link FieldWork}): a picture of it, seen and used only by those
 * whose commission it is, and to everyone and everything else not there. It comes as one of them comes near, is never saved,
 * and goes once nobody near wants it.
 */
public final class CommissionPoint extends Entity implements ItemSupplier {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocTrade.MODID);
    public static final Supplier<EntityType<CommissionPoint>> TYPE = TYPES.register("commission_point", () ->
            EntityType.Builder.<CommissionPoint>of(CommissionPoint::new, MobCategory.MISC).sized(0.7F, 0.7F).fireImmune().noSave().noSummon()
                    .clientTrackingRange(4).updateInterval(20).build(ApocTrade.MODID + ":commission_point"));
    private static final EntityDataAccessor<ItemStack> LOOK = SynchedEntityData.defineId(CommissionPoint.class, EntityDataSerializers.ITEM_STACK);

    /** Whose it is, and until when (this entity's age) unless they are seen near it again. */
    private final Map<UUID, Integer> whose = new HashMap<>();

    public CommissionPoint(EntityType<? extends CommissionPoint> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvulnerable(true);
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }

    static CommissionPoint of(Level level, ItemStack look) {
        CommissionPoint point = new CommissionPoint(TYPE.get(), level);
        point.entityData.set(LOOK, look);
        return point;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(LOOK, new ItemStack(TradeIcon.INSPECT));
    }

    @Override
    public ItemStack getItem() {
        return entityData.get(LOOK);
    }

    /** It is {@code player}'s for as long as they are near and have something to do here. */
    void keepFor(ServerPlayer player) {
        whose.put(player.getUUID(), tickCount + 2 * FieldWork.EVERY);
    }

    void notFor(ServerPlayer player) {
        whose.remove(player.getUUID());
    }

    public boolean isFor(Player player) {
        return whose.containsKey(player.getUUID());
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        whose.values().removeIf(until -> until < tickCount);
        if (whose.isEmpty()) discard();
    }

    @Override
    public boolean broadcastToPlayer(ServerPlayer player) {
        return isFor(player);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer p && isFor(p)) FieldWork.use(p, this);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    /** On the client, for the crosshair of whoever sees it; on the server nothing hits it, a bullet for someone behind it least of all. */
    @Override
    public boolean isPickable() {
        return level().isClientSide;
    }

    @Override
    public boolean canBeHitByProjectile() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return true;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
