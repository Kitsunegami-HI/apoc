package dev.apoc.guns.throwable;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** A grenade: used, it is thrown where the player looks; anyone else throws it as vanilla throws what it can (a dispenser, a bandit). */
public final class GrenadeItem extends Item implements ProjectileItem {
    private final Grenades.Kind kind;

    public GrenadeItem(Grenades.Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    public Grenades.Kind kind() {
        return kind;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), Grenades.THROW.get(), SoundSource.PLAYERS, 0.6F, 0.9F + level.random.nextFloat() * 0.2F);
        if (!level.isClientSide) {
            ThrownGrenade grenade = new ThrownGrenade(level, player, held.copyWithCount(1));
            grenade.shootFromRotation(player, player.getXRot(), player.getYRot(), 0, Grenades.THROW_SPEED, 1);
            level.addFreshEntity(grenade);
        }
        player.getCooldowns().addCooldown(this, Grenades.THROW_COOLDOWN);
        held.consume(1, player);
        return InteractionResultHolder.sidedSuccess(held, level.isClientSide);
    }

    @Override
    public Projectile asProjectile(Level level, Position at, ItemStack stack, Direction direction) {
        return new ThrownGrenade(level, at.x(), at.y(), at.z(), stack.copyWithCount(1));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
    }
}
