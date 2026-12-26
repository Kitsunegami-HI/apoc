package dev.apoc.guns.armour;

import dev.apoc.guns.wear.Repairs;
import dev.apoc.guns.wear.Wears;
import dev.apoc.lib.service.GunWear;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

/**
 * The armour repair kit: held in use, it mends the armour worn, the most worn piece first, a hundredth of a new piece
 * every {@link #EVERY} ticks, each for a point of its own durability ({@link #POINTS} in all). It mends as a player's own
 * repairs do ({@link Repairs#loss}): what a piece can have again comes down a little. Only armour that wears as guns do
 * ({@link Armours#wears}). One not a player (a companion) uses it on one piece at a time, all it takes at once (lib 1.34.0
 * {@code GunWear#planRepair}: {@link #plan}, {@link #spend}).
 */
public final class ArmourKitItem extends Item {
    public static final int POINTS = 100, EVERY = 2;
    /** What each point of the kit gives back, as a share of a new piece. */
    public static final double BIT = 0.01;

    public ArmourKitItem(Properties properties) {
        super(properties.durability(POINTS));
    }

    /** The piece {@code wearer} wears that has the most to be given back; empty for none. */
    public static ItemStack mostWorn(LivingEntity wearer, double loss) {
        ItemStack worst = ItemStack.EMPTY;
        double most = 1e-9;
        for (ItemStack piece : wearer.getArmorSlots()) {
            if (!Armours.wears(piece)) continue;
            double toGive = Wears.of(piece).toGive(loss);
            if (toGive > most) {
                most = toGive;
                worst = piece;
            }
        }
        return worst;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (mostWorn(player, Repairs.loss(player)).isEmpty()) return InteractionResultHolder.fail(held);
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(held);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return 72000;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack kit, int remaining) {
        if (level.isClientSide || !(user instanceof Player player) || (getUseDuration(kit, user) - remaining) % EVERY != EVERY - 1) return;
        mend(player, kit);
    }

    /** One bit of mending by {@code player} with {@code kit}: true if anything was mended. Public for GameTests. */
    public static boolean mend(Player player, ItemStack kit) {
        double loss = Repairs.loss(player);
        ItemStack piece = mostWorn(player, loss);
        double given = piece.isEmpty() ? 0 : GunWear.get().repair(piece, BIT, loss);
        if (given <= 0) return false;
        Repairs.did(player, given);
        kit.hurtAndBreak(1, player, LivingEntity.getSlotForHand(player.getUsedItemHand()));
        if (player.tickCount % 10 == 0) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SMITHING_TABLE_USE, SoundSource.PLAYERS, 0.4F, 1.4F);
        }
        return true;
    }

    /**
     * What {@code kit} would give back a piece with {@code room} to give, held on it as a player holds it in use, by one not
     * a player (lib 1.34.0 {@code GunWear#planRepair}): a bit for each point it has left, until the piece has all it can
     * have, for {@link #EVERY} ticks a bit. It spends only what it mends: nothing goes to waste. Null with nothing to give.
     */
    public static @Nullable GunWear.Repair plan(ItemStack kit, double room) {
        int bits = Math.min(kit.getMaxDamage() - kit.getDamageValue(), bits(room));
        if (bits <= 0) return null;
        double gives = Math.min(room, bits * BIT);
        return new GunWear.Repair(gives, gives, bits * EVERY);
    }

    /** Spends of {@code kit} the points a player's use spends to give back {@code given}, by {@code by}; the last gone, so is the kit. */
    public static void spend(LivingEntity by, ItemStack kit, double given) {
        if (by.level() instanceof ServerLevel level) kit.hurtAndBreak(bits(given), level, null, item -> {});
    }

    /** How many bits it takes to give back {@code share}: the last a part of one. */
    private static int bits(double share) {
        return (int) Math.ceil(share / BIT - 1e-6);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
    }
}
