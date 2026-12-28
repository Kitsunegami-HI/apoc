package dev.apoc.guns.tacz;

import com.tacz.guns.api.GunProperties;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.EntityHurtByGunEvent;
import com.tacz.guns.api.event.common.GunDamageSourcePart;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.event.common.GunFirePostEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.item.IAmmoBox;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.resource.modifier.AttachmentCacheProperty;
import com.tacz.guns.resource.pojo.data.gun.GunData;
import com.tacz.guns.resource.pojo.data.gun.InaccuracyType;
import dev.apoc.guns.ApocGuns;
import dev.apoc.guns.calibre.Calibres;
import dev.apoc.guns.round.Round;
import dev.apoc.guns.round.RoundType;
import dev.apoc.guns.round.RoundTypes;
import dev.apoc.guns.skill.GunSkills;
import dev.apoc.guns.armour.Ballistics;
import dev.apoc.guns.wear.Wears;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.ItemStackedOnOtherEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** A special round from the trigger to the target. */
public final class GunEvents {
    /** On a bullet: which special round it is; and how much of its damage it does, for the wear of the gun it is out of. */
    private static final String ROUND = ApocGuns.id("round").toString(), WORN = ApocGuns.id("worn").toString();
    private static final ResourceKey<DamageType> CORE = ResourceKey.create(Registries.DAMAGE_TYPE, ApocGuns.id("core_breaker"));
    private static final ResourceKey<DamageType> CORE_THROUGH_ARMOR = ResourceKey.create(Registries.DAMAGE_TYPE, ApocGuns.id("core_breaker_ignore_armor"));
    /** How fast a gun shoots, among its values. */
    private static final String SPEED = GunProperties.AMMO_SPEED.name();
    /** How far other players hear a shot, among them: TaCZ asks for it once each time the trigger is pulled. */
    private static final String HEARD = GunProperties.RuntimeOnly.SOUND_DISTANCE;

    private GunEvents() {}

    static void listen() {
        // What is in the gun is settled before a shot and after it, and not between: till then the round fired is first in it.
        Tacz.listen(EventPriority.LOWEST, GunFireEvent.class, event -> {
            if (event.getLogicalSide().isServer()) Loads.settle(event.getGunItemStack());
        });
        Tacz.listen(EventPriority.HIGHEST, GunFirePostEvent.class, event -> {
            if (event.getLogicalSide().isServer()) Loads.settle(event.getGunItemStack());
        });
        Tacz.listen(EventPriority.NORMAL, GunReloadEvent.class, event -> {
            if (event.getLogicalSide().isServer()) Loads.begin(event.getGunItemStack());
        });
        Tacz.listen(EventPriority.NORMAL, PlayerTickEvent.Post.class, event -> {
            if (event.getEntity().level().isClientSide()) return;
            Calibres.open(event.getEntity());
            Loads.settle(event.getEntity().getMainHandItem());
        });
        Tacz.listen(EventPriority.NORMAL, EntityJoinLevelEvent.class, GunEvents::fired);
        Tacz.listen(EventPriority.NORMAL, EntityHurtByGunEvent.Pre.class, GunEvents::hits);
        Tacz.listen(EventPriority.NORMAL, ItemStackedOnOtherEvent.class, GunEvents::stacked);
        Wears.listen();
        Ballistics.listen();
        GunSkills.listen();
    }

    /**
     * What the round being fired, and the gun's wear, make of one of its values, which TaCZ asks for as it fires it ({@code function} is
     * what it would have a gun's script change it with).
     */
    public static <T> T change(T value, ItemStack gun, LivingEntity shooter, String function, String what) {
        // The damage is asked for as a bullet hits, when the gun has long had another round in it; the speed once for a whole
        // burst, and before a gun fed out of the inventory has taken the round it fires: each bullet gets its own as it comes into
        // the world (fired).
        if (!function.equals("modify_property") || what.equals("damage") || what.equals(SPEED)) return value;
        value = byRound(value, gun, shooter, what);
        if (!what.equals("inaccuracy") || !(value instanceof Float wide)) return value;
        @SuppressWarnings("unchecked")
        T wider = (T) Float.valueOf((float) (wide * Wears.spread(gun, shooter)));
        return wider;
    }

    private static <T> T byRound(T value, ItemStack gun, LivingEntity shooter, String what) {
        // How far the shot is heard is asked as the trigger is pulled, before a gun fed out of the inventory has taken the round it fires.
        Optional<ResourceLocation> next = what.equals(HEARD) ? Loads.nextShot(shooter, gun) : Loads.next(gun);
        RoundType round = next.flatMap(RoundTypes::get).orElse(null);
        GunData data = round == null ? null : Loads.data(gun);
        if (data == null) return value;
        if (what.equals("inaccuracy") && InaccuracyType.getInaccuracyType(shooter).isAim()) what = "aim_inaccuracy";
        return round.change(what, data.getAmmoId(), value);
    }

    private static void fired(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof EntityKineticBullet bullet) || !(bullet.getOwner() instanceof LivingEntity shooter)) return;
        Optional<ResourceLocation> round = Loads.next(shooter.getMainHandItem());
        round.ifPresent(id -> bullet.getPersistentData().putString(ROUND, id.toString()));
        Optional<RoundType> type = round.flatMap(RoundTypes::get);
        type.ifPresent(it -> speed(bullet, shooter, it));
        Loudness.fired(shooter, type, bullet.getAmmoId());
        double damage = Wears.damage(shooter.getMainHandItem(), shooter);
        if (damage < 1) bullet.getPersistentData().putDouble(WORN, damage);
    }

    /**
     * {@code bullet}, just shot as fast as the gun shoots an ordinary one, flies as fast as its round makes that. What its
     * shooter's own movement gave it, as any projectile is given it (the fall or climb only in the air), it keeps as it was.
     * (A gun whose script works out its own spread, which none of TaCZ's does, gives it the shooter's movement as the server
     * has it: for a player a little off what is taken away here.)
     */
    private static void speed(EntityKineticBullet bullet, LivingEntity shooter, RoundType round) {
        AttachmentCacheProperty cache = IGunOperator.fromLivingEntity(shooter).getCacheProperty();
        Float speed = cache == null ? null : cache.getCache(GunProperties.AMMO_SPEED);
        float was = speed == null ? 1 : speed;
        double times = round.change(SPEED, bullet.getAmmoId(), was) / was;
        if (times == 1 || !Double.isFinite(times)) return;
        Vec3 moving = shooter.getKnownMovement();
        Vec3 carried = new Vec3(moving.x, shooter.onGround() ? 0 : moving.y, moving.z);
        bullet.setDeltaMovement(bullet.getDeltaMovement().subtract(carried).scale(times).add(carried));
    }

    /** The special round {@code bullet} is, if it is one. */
    public static Optional<RoundType> round(EntityKineticBullet bullet) {
        return Optional.ofNullable(ResourceLocation.tryParse(bullet.getPersistentData().getString(ROUND))).flatMap(RoundTypes::get);
    }

    private static void hits(EntityHurtByGunEvent.Pre event) {
        if (event.getLogicalSide().isClient() || !(event.getBullet() instanceof EntityKineticBullet bullet)) return;
        CompoundTag tag = bullet.getPersistentData();
        Optional<RoundType> type = Optional.ofNullable(ResourceLocation.tryParse(tag.getString(ROUND))).flatMap(RoundTypes::get);
        type.ifPresent(round -> event.setBaseAmount(round.change("damage", bullet.getAmmoId(), event.getBaseAmount())));
        if (tag.contains(WORN)) event.setBaseAmount((float) (event.getBaseAmount() * tag.getDouble(WORN)));
        if (type.isEmpty() || !type.get().strikesCore()) return;
        strike(event, GunDamageSourcePart.NON_ARMOR_PIERCING, CORE);
        strike(event, GunDamageSourcePart.ARMOR_PIERCING, CORE_THROUGH_ARMOR);
    }

    private static void strike(EntityHurtByGunEvent.Pre event, GunDamageSourcePart part, ResourceKey<DamageType> type) {
        DamageSource was = event.getDamageSource(part);
        event.setDamageSource(part, new DamageSource(event.getBullet().registryAccess().holderOrThrow(type), was.getDirectEntity(), was.getEntity()));
    }

    /**
     * An ammo box only counts what is in it: those that are anything but ordinary would be ordinary ones once in it, so they do
     * not go in. Nor does anything go into one that holds as many as it can, or more ({@link Boxes#full}).
     */
    private static void stacked(ItemStackedOnOtherEvent event) {
        if (event.getClickAction() != ClickAction.SECONDARY) return;
        ItemStack carried = event.getCarriedItem(), on = event.getStackedOnItem();
        if (isBox(carried) && !Round.of(on).equals(Round.ORDINARY) || isBox(on) && !Round.of(carried).equals(Round.ORDINARY) || Boxes.full(carried, on)) {
            event.setCanceled(true);
        }
    }

    private static boolean isBox(ItemStack stack) {
        return stack.getItem() instanceof IAmmoBox;
    }
}
