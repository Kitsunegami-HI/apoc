package dev.apoc.mobs.bandit;

import dev.apoc.lib.service.GunWear;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.MobsSounds;
import dev.apoc.mobs.ai.Targets;
import dev.apoc.mobs.bandit.ai.AdvanceGoal;
import dev.apoc.mobs.bandit.ai.CoverGoal;
import dev.apoc.mobs.bandit.ai.FoeGoal;
import dev.apoc.mobs.entity.Infected;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * A bandit: someone with a gun, at odds with players and the infected alike. What tier it is of decides how good it is and
 * what it has ({@link BanditTier}, {@link BanditArms}): the {@code tier} it is spawned with, or {@link BanditTier#THUG}.
 *
 * <p>Whom it fights, {@link #isFoe} says; what its hands do, {@link Gunhand}; and where its legs take it, the goals of
 * {@code dev.apoc.mobs.bandit.ai}, which know nothing of each other.
 */
public class Bandit extends Monster {
    /** What bandits go for besides players. */
    public static final TagKey<EntityType<?>> FOES = TagKey.create(Registries.ENTITY_TYPE, ApocMobs.id("bandit_foes"));
    /** How many looks they come in: {@code textures/entity/bandit/<n>.png}, from 0. */
    public static final int SKINS = 3;
    /** How far from where it was put it wanders, in blocks. */
    private static final int HOME = 16;
    /** What wears guns. */
    private static Supplier<GunWear> wear = GunWear::get;

    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(Bandit.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> AIMING = SynchedEntityData.defineId(Bandit.class, EntityDataSerializers.BOOLEAN);

    private final Gunhand hands = new Gunhand(this);
    private ResourceLocation tier = BanditTier.THUG;
    /** Whether it has been given what its tier has. */
    private boolean geared;

    public Bandit(EntityType<? extends Bandit> type, Level level) {
        super(type, level);
        ((GroundPathNavigation) getNavigation()).setCanOpenDoors(true);
    }

    static AttributeSupplier.Builder createAttributes() {
        return createMonsterAttributes().add(Attributes.MOVEMENT_SPEED, 0.28).add(Attributes.FOLLOW_RANGE, 40).add(Attributes.ATTACK_DAMAGE, 2);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(2, new CoverGoal(this));
        goalSelector.addGoal(3, new AdvanceGoal(this));
        goalSelector.addGoal(4, new MeleeAttackGoal(this, 1.1, false) {
            @Override
            public boolean canUse() {
                return !hands.armed() && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return !hands.armed() && super.canContinueToUse();
            }
        });
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7) {
            @Override
            public boolean canUse() {
                return getTarget() == null && super.canUse();
            }

            @Override
            public boolean canContinueToUse() {
                return getTarget() == null && super.canContinueToUse();
            }
        });
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
        targetSelector.addGoal(2, new FoeGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, 0).define(AIMING, false);
    }

    /** Which of the {@link #SKINS} it looks like. */
    public int skin() {
        return entityData.get(SKIN);
    }

    /** Whether its gun is up, as clients and the server both see it. */
    public boolean isAiming() {
        return entityData.get(AIMING);
    }

    void setAiming(boolean aiming) {
        entityData.set(AIMING, aiming);
    }

    public Gunhand hands() {
        return hands;
    }

    public BanditTier tier() {
        return BanditTier.of(tier);
    }

    // --- gear

    /** However it was spawned, it has what its tier has as it comes into the world, and stays about there. */
    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (level().isClientSide() || geared) return;
        geared = true;
        BanditTier data = tier();
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(data.health());
        setHealth(getMaxHealth());
        entityData.set(SKIN, random.nextInt(SKINS));
        setLeftHanded(false); // guns are made for the right
        ItemStack weapon = BanditArms.pick(tier, random);
        wear.get().wearTo(weapon, data.gun().sample(random));
        give(EquipmentSlot.MAINHAND, weapon);
        hands.load();
        data.outfit(random).forEach((slot, armor) -> {
            ItemStack piece = armor.copy();
            wear.get().wearTo(piece, data.gun().sample(random)); // armour that wears as guns do (apoc-guns'), as worn as its gun
            give(slot, piece);
        });
        restrictTo(blockPosition(), HOME);
    }

    /** For tests: what wears guns, in place of its provider; null puts the provider back. */
    public static void setWearForTests(@Nullable GunWear other) {
        wear = other == null ? GunWear::get : () -> other;
    }

    /** It drops all it has, as it has it. */
    private void give(EquipmentSlot slot, ItemStack item) {
        setItemSlot(slot, item);
        setDropChance(slot, 2);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("tier", tier.toString());
        tag.putInt("skin", skin());
        tag.putBoolean("geared", geared);
        if (hasRestriction()) tag.put("home", NbtUtils.writeBlockPos(getRestrictCenter()));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        ResourceLocation id = tag.contains("tier") ? ResourceLocation.tryParse(tag.getString("tier")) : null;
        if (id != null) tier = id;
        entityData.set(SKIN, Math.floorMod(tag.getInt("skin"), SKINS));
        geared = tag.getBoolean("geared");
        NbtUtils.readBlockPos(tag, "home").ifPresent(home -> restrictTo(home, HOME));
    }

    // --- friend and foe

    /** Those it goes for when it sees them: players, and those in {@link #FOES}, unless they are lying dormant. */
    public boolean isFoe(LivingEntity e) {
        if (e == this || !e.isAlive() || !e.canBeSeenAsEnemy() || isAlliedTo(e)) return false;
        if (e instanceof Player player) return !player.isCreative() && !player.isSpectator();
        return e.getType().is(FOES) && !(e instanceof Infected infected && infected.isDormant());
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        return other instanceof Bandit || super.isAlliedTo(other);
    }

    /** They do not hurt each other, however much they get in each other's way. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        return !(source.getEntity() instanceof Bandit other && other != this) && super.hurt(source, amount);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        hands.tick();
        // As the infected do: a downed target is left for anyone else in reach.
        LivingEntity target = getTarget();
        if ((tickCount + getId()) % 10 == 0 && target != null && Targets.downed(target)) {
            LivingEntity other = FoeGoal.best(this);
            if (other != null && !Targets.downed(other)) setTarget(other);
        }
    }

    // --- sounds

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return MobsSounds.BANDIT_HURT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return MobsSounds.BANDIT_DEATH.get();
    }
}
