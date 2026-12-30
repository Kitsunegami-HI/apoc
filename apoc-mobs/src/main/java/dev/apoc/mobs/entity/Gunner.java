package dev.apoc.mobs.entity;

import dev.apoc.lib.service.GunWear;
import dev.apoc.lib.tag.ApocTags;
import dev.apoc.mobs.ApocMobs;
import dev.apoc.mobs.ai.ShootGoal;
import dev.apoc.mobs.anatomy.Anatomy;
import dev.apoc.mobs.anatomy.AnatomyState;
import dev.apoc.mobs.anatomy.Hit;
import dev.apoc.mobs.anatomy.Limb;
import dev.apoc.mobs.bandit.BanditArms;
import dev.apoc.mobs.bandit.gun.Firearm;
import dev.apoc.mobs.bandit.gun.Firearms;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/** The gun stays in the hand, even empty. Only the bolts that do not fit in a crossbow are counted beside it. */
public class Gunner extends Infected {
    public static final ResourceLocation ID = ApocMobs.id("gunner");
    private int spareBolts;

    public Gunner(EntityType<? extends Infected> type, Level level) {
        super(type, level);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        goalSelector.addGoal(1, new ShootGoal(this));
    }

    @Override
    public void draw(float threat, boolean heal) {
        super.draw(threat, heal);
        arm();
    }

    /** One added without spawn rules has its weapon even before its first tick. */
    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (isAlive()) arm();
    }

    private void arm() {
        if (level().isClientSide() || limb(Limb.RIGHT_ARM).gone()) return;
        setLeftHanded(false);
        if (!getMainHandItem().isEmpty()) return;
        try {
            ItemStack weapon = BanditArms.pick(ID, random);
            Firearm gun = Firearms.of(weapon);
            if (gun == null) return;
            GunWear.get().wearTo(weapon, 0.1 + 0.25 * random.nextDouble());
            setItemSlot(EquipmentSlot.MAINHAND, weapon);
            setDropChance(EquipmentSlot.MAINHAND, 2);
            if (weapon.getItem() instanceof CrossbowItem) {
                spareBolts = 2;
                gun.load(this, 1);
            } else {
                gun.load(this, rounds(gun.shotgun(this), gun.magazineRounds(this), random));
            }
        } catch (LinkageError e) {
            Firearms.unlinked(e);
        }
    }

    static int rounds(boolean shotgun, int capacity, RandomSource random) {
        return Math.min(capacity, shotgun ? random.nextIntBetweenInclusive(2, 5) : random.nextIntBetweenInclusive(6, 14));
    }

    /** A crossbow carries just one of its three bolts at a time. */
    public void spentBolt(Firearm gun) {
        if (spareBolts > 0 && getMainHandItem().getItem() instanceof CrossbowItem) {
            spareBolts--;
            gun.load(this, 1);
        }
    }

    @Override
    public void anatomyChanged(Anatomy anatomy, AnatomyState state, @Nullable Hit hit) {
        super.anatomyChanged(anatomy, state, hit);
        if (level().isClientSide() || !limb(Limb.RIGHT_ARM).gone() || getMainHandItem().isEmpty()) return;
        setAct(0);
        ItemStack weapon = getMainHandItem();
        setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        spawnAtLocation(weapon);
        dropBolts();
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {
        super.dropCustomDeathLoot(level, source, recentlyHit);
        dropBolts();
    }

    private void dropBolts() {
        if (spareBolts > 0) spawnAtLocation(new ItemStack(Items.ARROW, spareBolts));
        spareBolts = 0;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (spareBolts > 0) tag.putInt("SpareBolts", spareBolts);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        spareBolts = tag.getInt("SpareBolts");
    }

    /** A separate hit box belongs to the same side as its parent. */
    public static boolean friendly(Entity target) {
        if (target instanceof PartEntity<?> part) target = part.getParent();
        return target.getType().is(ApocTags.Entities.INFECTED);
    }

    /** Retaliation would otherwise put the unseen attacker straight back as the target. */
    public void investigate(Vec3 last) {
        for (WrappedGoal goal : targetSelector.getAvailableGoals()) {
            if (goal.getGoal() instanceof HurtByTargetGoal) goal.stop();
        }
        setTarget(null);
        follow(last);
    }
}
