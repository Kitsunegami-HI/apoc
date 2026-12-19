package dev.apoc.trade.merchant;

import dev.apoc.trade.ApocTrade;
import dev.apoc.trade.net.TradePayloads;
import dev.apoc.trade.point.PointMenu;
import dev.apoc.trade.service.MerchantService;
import dev.apoc.trade.shelf.Seller;
import dev.apoc.trade.shelf.ShelfMenu;
import java.util.Optional;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * A merchant: stands where it was put, cannot be hurt or moved, looks at whoever comes near, and opens its shelf when
 * used. Who it is ({@link MerchantProfile}) is data, named by the {@code merchant} tag:
 * {@code /summon apoc_trade:merchant ~ ~ ~ {merchant:"apoc_trade:farm"}}. Structures may hold them.
 */
public class Merchant extends Mob {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, ApocTrade.MODID);
    public static final Supplier<EntityType<Merchant>> TYPE = TYPES.register("merchant", () ->
            EntityType.Builder.of(Merchant::new, MobCategory.MISC).sized(0.6F, 1.8F).eyeHeight(1.62F).fireImmune()
                    .build(ApocTrade.MODID + ":merchant"));
    private static final EntityDataAccessor<String> SKIN = SynchedEntityData.defineId(Merchant.class, EntityDataSerializers.STRING);

    @Nullable
    private ResourceLocation id;
    /** The profile its name and skin are from. */
    @Nullable
    private MerchantProfile shown;

    public Merchant(EntityType<? extends Merchant> type, Level level) {
        super(type, level);
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent event) -> event.put(TYPE.get(), createMobAttributes().build()));
    }

    /** Who it is: a {@link MerchantProfile}'s id. */
    @Nullable
    public ResourceLocation merchant() {
        return id;
    }

    public void setMerchant(@Nullable ResourceLocation id) {
        this.id = id;
    }

    public Optional<MerchantProfile> profile() {
        return Optional.ofNullable(id).flatMap(MerchantProfile.LOADER::get);
    }

    public ResourceLocation skin() {
        return ResourceLocation.parse(entityData.get(SKIN));
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer customer) profile().ifPresent(p -> serve(customer, p));
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    private void serve(ServerPlayer customer, MerchantProfile profile) {
        ShelfMenu.open(customer, profile.shelf(), Seller.of(profile.faction(), profile.buyback(),
                profile.services().stream().filter(MerchantService::available).toList(), this),
                p -> isAlive() && p.level() == level() && p.distanceToSqr(this) <= 64);
        if (customer.containerMenu instanceof PointMenu<?> menu) {
            Util.getRandomSafe(profile.greetings(), random).ifPresent(line -> TradePayloads.notice(customer, menu, true, line));
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        MerchantProfile now = profile().orElse(null);
        if (now == shown) return;
        shown = now;
        setCustomName(now == null ? null : now.name());
        entityData.set(SKIN, (now == null ? MerchantProfile.DEFAULT_SKIN : now.skin()).toString());
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new LookAtPlayerGoal(this, Player.class, 8, 1));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, MerchantProfile.DEFAULT_SKIN.toString());
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (id != null) tag.putString("merchant", id.toString());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        id = ResourceLocation.tryParse(tag.getString("merchant"));
    }

    // It cannot be hurt, short of /kill and the void.

    @Override
    public boolean isInvulnerable() {
        return true;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || super.isInvulnerableTo(source);
    }

    @Override
    public boolean requiresCustomPersistence() {
        return true;
    }

    // It does not move: not by itself, and not for gravity, a piston or a shulker.

    @Override
    public void move(MoverType mover, Vec3 by) {}

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        return false;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }
}
