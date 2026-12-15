package dev.apoc.gear.ordnance;

import dev.apoc.gear.ApocGear;
import dev.apoc.lib.event.PlayerActionEvent;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Hand-thrown tactical ordnance: pull pin on press and hold to charge throw force, then release to throw (sneak for
 * a gentle underhand roll; fuse begins at release). Implements {@link ProjectileItem} for dispensers and Bandit AI,
 * and mountable {@link #THROWABLES} items can be rigged on {@link TripwireTrapBlock}.
 */
public final class ThrowableOrdnanceItem extends Item implements ProjectileItem {
    public static final TagKey<Item> THROWABLES = TagKey.create(Registries.ITEM, ApocGear.id("throwables"));
    public static final ResourceLocation ACTION_USE_ORDNANCE = ApocGear.id("use_ordnance");
    private static final int MAX_HOLD_TICKS = 72000;

    private final OrdnanceSpec spec;

    public ThrowableOrdnanceItem(OrdnanceSpec spec, Properties properties) {
        super(properties);
        this.spec = spec;
    }

    public OrdnanceSpec spec() {
        return spec;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && !PlayerActionEvent.allowed(player, ACTION_USE_ORDNANCE)) {
            return InteractionResultHolder.fail(stack);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.7F, 1.6F);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return MAX_HOLD_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.SPEAR;
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int timeLeft) {
        if (!(user instanceof Player player)) return;
        if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
            if (!PlayerActionEvent.allowed(player, ACTION_USE_ORDNANCE)) return;
            int heldTicks = Math.max(0, getUseDuration(stack, user) - timeLeft);
            float charge = Mth.clamp(heldTicks / 16.0F, 0.0F, 1.0F);
            float speedScale = player.isShiftKeyDown()
                    ? 0.35F + 0.25F * charge
                    : 0.65F + 0.55F * charge;
            throwFrom(serverLevel, player, stack, speedScale);
            player.getCooldowns().addCooldown(this, 10);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
    }

    /** Throws one ordnance projectile from {@code thrower}'s eye line with velocity scaled by {@code speedScale}. */
    public static ThrownOrdnanceEntity throwFrom(
            ServerLevel level, LivingEntity thrower, ItemStack stack, float speedScale) {
        OrdnanceSpec spec = OrdnanceSpec.fromStack(stack);
        ThrownOrdnanceEntity entity = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), level);
        entity.setOwner(thrower);
        entity.setItem(stack.copyWithCount(1));
        entity.setFuse(spec.fuseTicks);
        Vec3 dir = thrower.getLookAngle().normalize();
        Vec3 spawn = thrower.getEyePosition().add(dir.scale(0.35));
        entity.setPos(spawn.x, spawn.y, spawn.z);
        float pitchUp = speedScale < 0.6F ? 0.03F : 0.08F;
        entity.setDeltaMovement(dir.scale(spec.throwSpeed * speedScale).add(0.0, pitchUp, 0.0));
        level.addFreshEntity(entity);
        level.playSound(null, spawn.x, spawn.y, spawn.z,
                SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.PLAYERS, 0.6F, 1.85F);
        return entity;
    }

    /** Returns whether {@code stack} can be mounted onto a {@link TripwireTrapBlock} and activated on trigger. */
    public static boolean canMountOnTripwire(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(THROWABLES)) return false;
        return stack.getItem() instanceof ThrowableOrdnanceItem || stack.getItem() instanceof ProjectileItem;
    }

    /** Activates any mountable {@code #apoc_gear:throwables} item in place (e.g. when a tripwire snaps). */
    public static boolean activateInPlace(
            ServerLevel level, Vec3 pos, OrdnanceBlast.OrdnanceOwner owner, ItemStack stack) {
        if (stack.isEmpty() || !stack.is(THROWABLES)) return false;
        if (stack.getItem() instanceof ThrowableOrdnanceItem item) {
            OrdnanceSpec spec = item.spec();
            if (spec.isIncendiaryPool()) {
                return shatterMolotov(level, owner, pos);
            }
            ThrownOrdnanceEntity entity = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), level);
            entity.setOwnerInfo(owner);
            entity.setItem(stack.copyWithCount(1));
            entity.setFuse(spec.trapFuseTicks);
            entity.setFromTrap(true);
            entity.setPos(pos.x, pos.y, pos.z);
            entity.setDeltaMovement(Vec3.ZERO);
            return level.addFreshEntity(entity);
        }
        if (stack.getItem() instanceof ProjectileItem projItem) {
            Projectile projectile = projItem.asProjectile(level, pos, stack.copyWithCount(1), Direction.UP);
            projectile.setOwner(owner.resolve(level));
            projectile.setPos(pos.x, pos.y, pos.z);
            projectile.setDeltaMovement(0.0, 0.05, 0.0);
            return level.addFreshEntity(projectile);
        }
        return false;
    }

    static boolean shatterMolotov(ServerLevel level, OrdnanceBlast.OrdnanceOwner owner, Vec3 center) {
        HazardZoneEntity zone = HazardZoneEntity.molotov(level, center, owner, OrdnanceSpec.MOLOTOV.radius, 200);
        if (!level.addFreshEntity(zone)) {
            return false;
        }
        OrdnanceBlast.shatterGlass(level, owner, center, OrdnanceSpec.MOLOTOV.glassRadius);
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1.4F, 0.9F + level.random.nextFloat() * 0.2F);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.FLAME,
                center.x, center.y + 0.2, center.z, 24, 1.0, 0.3, 1.0, 0.08);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA,
                center.x, center.y + 0.2, center.z, 8, 0.8, 0.2, 0.8, 0.05);
        dev.apoc.lib.event.NoiseEvent.post(level, center, OrdnanceSpec.MOLOTOV.noiseLoudness,
                OrdnanceSpec.MOLOTOV.noiseKind, owner.resolve(level));
        return true;
    }

    @Override
    public Projectile asProjectile(Level level, Position at, ItemStack stack, Direction direction) {
        ThrownOrdnanceEntity entity = new ThrownOrdnanceEntity(Ordnance.THROWN_ORDNANCE.get(), level);
        entity.setPos(at.x(), at.y(), at.z());
        entity.setItem(stack.copyWithCount(1));
        entity.setFuse(spec.fuseTicks);
        return entity;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = getDescriptionId() + ".desc";
        if (Language.getInstance().has(key)) {
            tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        }
    }
}
