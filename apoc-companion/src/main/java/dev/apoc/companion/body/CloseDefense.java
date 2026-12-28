package dev.apoc.companion.body;

import dev.apoc.companion.Carried;
import dev.apoc.companion.CompanionEntity;
import dev.apoc.companion.brain.FireControl;
import dev.apoc.companion.brain.Guns;
import dev.apoc.companion.brain.Jams;
import dev.apoc.companion.brain.Sidearms;
import dev.apoc.companion.brain.SquadBrains;
import dev.apoc.companion.brain.TacticalDirective;
import dev.apoc.companion.squad.Squads;
import dev.apoc.lib.service.Skills;
import dev.apoc.mobs.kind.Blast;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Local defence, never a pursuit. The real weapon occupies her hand through the entire wind-up. */
final class CloseDefense {
    /** How long she draws back before she strikes, unpractised (ticks). */
    private static final int WIND_UP = 5;
    private final CompanionEntity her;
    private int slot = Sidearms.NONE;
    private ItemStack blade = ItemStack.EMPTY, stowed = ItemStack.EMPTY;
    private long strikeAt, next;
    private boolean swung;
    private Object order;

    CloseDefense(CompanionEntity her) { this.her = her; }

    static boolean weapon(ItemStack item) {
        return !item.isEmpty() && (item.is(ItemTags.SWORDS) || item.is(ItemTags.AXES)
                || item.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                        dev.apoc.companion.ApocCompanion.id("defensive_melee"))));
    }

    static boolean dangerous(LivingEntity who) {
        return Blast.ALL.of(who.getType()) != null;
    }

    private int find() {
        int size = Carried.of(her).getSlots();
        for (int i = Sidearms.OFF_HAND; i < size; i++) {
            if (weapon(Sidearms.at(her, i)) && (i == Sidearms.OFF_HAND
                    || her.getMainHandItem().isEmpty() || Carried.of(her).isItemValid(i, her.getMainHandItem()))) return i;
        }
        return Sidearms.NONE;
    }

    boolean available() {
        if (her.body().holster().switching() || her.body().tending() || her.isUsingItem()
                || her.body().fight().reloadingNow() || her.body().fight().clearing()) return false;
        if (weapon(her.getMainHandItem())) return true;
        if (!FireControl.silent(her)) {
            if (her.firearm() != null && !Guns.wornOut(her.getMainHandItem()) && !Jams.jammed(her)
                    && (her.firearm().loaded(her) || Guns.hasRounds(her, her.getMainHandItem()))) return false;
            if (Sidearms.find(her) != Sidearms.NONE) return false;
        }
        return find() != Sidearms.NONE;
    }

    boolean cooling(long now) { return now < next; }

    /** What her skill multiplies the time from one blow to the next by, as it does a player's. */
    private double quicker() {
        return Skills.get().times(her, Skills.MELEE, Skills.CHARGE_TIME);
    }

    void start(LivingEntity target, long now) {
        slot = weapon(her.getMainHandItem()) ? Sidearms.NONE : find();
        her.body().holster().defending(true);
        if (slot != Sidearms.NONE) her.body().holster().swap(slot);
        stowed = slot == Sidearms.NONE ? ItemStack.EMPTY : Sidearms.at(her, slot);
        blade = her.getMainHandItem();
        order = Squads.orders(her.getOwnerUUID()).standing(her.getUUID());
        swung = false;
        strikeAt = now + (slot == Sidearms.NONE ? 0 : 5) + Math.max(1, Math.round(WIND_UP * quicker()));
        her.getNavigation().stop();
        her.getLookControl().setLookAt(target, 60, 60);
        TacticalDirective.clear(her.getUUID());
    }

    boolean active(LivingEntity target) {
        return !swung && her.getOwnerUUID() != null && target != null && target.isAlive() && target.level() == her.level()
                && weapon(blade) && her.getMainHandItem() == blade && her.distanceToSqr(target) < 3.25 * 3.25
                && order == Squads.orders(her.getOwnerUUID()).standing(her.getUUID());
    }

    private boolean clear(LivingEntity target) {
        Vec3 eye = her.getEyePosition(), end = target.getBoundingBox().getCenter();
        if (!her.hasLineOfSight(target)) return false;
        for (LivingEntity e : her.level().getEntitiesOfClass(LivingEntity.class, new AABB(eye,end).inflate(.3))) {
            if (e == her || e == target || !e.isAlive()) continue;
            var body = e.getBoundingBox().inflate(.18);
            if (body.contains(eye) || body.clip(eye, end).isPresent()) return false;
        }
        return true;
    }

    void tick(LivingEntity target, long now) {
        if (!active(target)) return;
        her.getLookControl().setLookAt(target, 60, 60);
        if (now < strikeAt) return;
        swung = true;
        next = now + 5;
        if (!her.enemy(target, SquadBrains.of(her), now) || dangerous(target) || !clear(target)
                || !her.isWithinMeleeAttackRange(target)) return;
        int ticks = (int) Math.ceil(20 * quicker() / Math.max(.25, her.getAttributeValue(Attributes.ATTACK_SPEED)));
        next = now + Math.max(6, ticks - WIND_UP);
        her.swing(InteractionHand.MAIN_HAND);
        her.act("apoc:melee:unarmed", Math.min(ticks, 12));
        float health = target.getHealth();
        if (her.doHurtTarget(target)) {
            blade.hurtAndBreak(1, her, EquipmentSlot.MAINHAND);
            // As a player's blows are: by the damage done.
            float done = health - target.getHealth();
            if (done > 0) Skills.get().did(her, Skills.MELEE, done);
        }
    }

    void stop() {
        her.body().holster().defending(false);
        if (slot != Sidearms.NONE && Sidearms.at(her, slot) == stowed && (her.getMainHandItem() == blade
                || blade.isEmpty() && her.getMainHandItem().isEmpty())) her.body().holster().swap(slot);
        slot = Sidearms.NONE;
        blade = stowed = ItemStack.EMPTY;
        order = null;
    }
}
